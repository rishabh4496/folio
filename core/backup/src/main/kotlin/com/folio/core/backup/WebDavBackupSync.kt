package com.folio.core.backup

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

interface WebDavBackupSync {
    suspend fun sync(
        endpointUrl: String,
        credentials: WebDavCredentialProvider,
        localSnapshot: FolioBackup,
        onState: (WebDavSyncState) -> Unit = {},
    ): WebDavSyncResult
}

fun interface WebDavCredentialProvider {
    suspend fun load(endpointUrl: String): WebDavCredentials
}

class WebDavCredentials(val username: String, val password: String) {
    override fun toString(): String = "WebDavCredentials([REDACTED])"
}

sealed interface WebDavSyncState {
    data object Validating : WebDavSyncState
    data object Connecting : WebDavSyncState
    data object Downloading : WebDavSyncState
    data object Merging : WebDavSyncState
    data object Uploading : WebDavSyncState
    data object Completed : WebDavSyncState
    data class Failed(val failure: WebDavSyncFailure) : WebDavSyncState
}

enum class WebDavSyncFailure {
    INVALID_ENDPOINT,
    CREDENTIALS_UNAVAILABLE,
    AUTHENTICATION_REJECTED,
    REMOTE_REJECTED,
    INVALID_REMOTE_BACKUP,
    UPLOAD_REJECTED,
}

class WebDavSyncException(val failure: WebDavSyncFailure) : IOException(failure.userMessage)

data class WebDavSyncResult(
    val mergedSnapshot: FolioBackup,
    val remotePath: String = WebDavBackupSyncImpl.REMOTE_BACKUP_PATH,
    val hadRemoteSnapshot: Boolean,
)

@Singleton
class WebDavBackupSyncImpl @Inject constructor(private val client: OkHttpClient) : WebDavBackupSync {
    private val mapper = BackupProtoMapperImpl()
    private val merger = BackupMerger()

    override suspend fun sync(
        endpointUrl: String,
        credentials: WebDavCredentialProvider,
        localSnapshot: FolioBackup,
        onState: (WebDavSyncState) -> Unit,
    ): WebDavSyncResult = withContext(Dispatchers.IO) {
        onState(WebDavSyncState.Validating)
        val endpoint = endpointUrl.toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
        } ?: fail(onState, WebDavSyncFailure.INVALID_ENDPOINT)
        onState(WebDavSyncState.Connecting)
        val access = try {
            credentials.load(endpointUrl)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            fail(onState, WebDavSyncFailure.CREDENTIALS_UNAVAILABLE)
        }
        if (access.username.isBlank() || access.password.isBlank()) {
            fail(onState, WebDavSyncFailure.CREDENTIALS_UNAVAILABLE)
        }
        val authHeader = Credentials.basic(access.username, access.password)
        val safeClient = client.newBuilder().followSslRedirects(false).build()
        onState(WebDavSyncState.Downloading)
        val remote = try {
            download(safeClient, endpoint, authHeader)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: WebDavSyncException) {
            fail(onState, failure.failure)
        } catch (_: Exception) {
            fail(onState, WebDavSyncFailure.REMOTE_REJECTED)
        }
        onState(WebDavSyncState.Merging)
        val merged = if (remote == null) localSnapshot else merger.merge(localSnapshot, remote)
        val payload = encode(merged)
        onState(WebDavSyncState.Uploading)
        try {
            upload(safeClient, endpoint, authHeader, payload)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: WebDavSyncException) {
            fail(onState, failure.failure)
        } catch (_: Exception) {
            fail(onState, WebDavSyncFailure.UPLOAD_REJECTED)
        }
        onState(WebDavSyncState.Completed)
        WebDavSyncResult(mergedSnapshot = merged, hadRemoteSnapshot = remote != null)
    }

    private fun download(client: OkHttpClient, endpoint: HttpUrl, authHeader: String): FolioBackup? {
        val response = client.newCall(
            Request.Builder()
                .url(backupUrl(endpoint))
                .header("Authorization", authHeader)
                .get()
                .build(),
        ).execute()
        response.use {
            if (it.code == 404) return null
            if (it.code == 401 || it.code == 403) throw WebDavSyncException(WebDavSyncFailure.AUTHENTICATION_REJECTED)
            if (!it.isSuccessful) throw WebDavSyncException(WebDavSyncFailure.REMOTE_REJECTED)
            return try {
                requireNotNull(it.body) { "Empty WebDAV backup" }.byteStream().use { input -> mapper.read(input) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw WebDavSyncException(WebDavSyncFailure.INVALID_REMOTE_BACKUP)
            }
        }
    }

    private fun upload(client: OkHttpClient, endpoint: HttpUrl, authHeader: String, payload: ByteArray) {
        val collection = collectionUrl(endpoint)
        val collectionResponse = client.newCall(
            Request.Builder().url(collection).header("Authorization", authHeader).method("MKCOL", null).build(),
        ).execute()
        collectionResponse.use {
            if (!it.isSuccessful && it.code != 405) {
                val failure = if (it.code == 401 || it.code == 403) {
                    WebDavSyncFailure.AUTHENTICATION_REJECTED
                } else {
                    WebDavSyncFailure.REMOTE_REJECTED
                }
                throw WebDavSyncException(failure)
            }
        }
        val response = client.newCall(
            Request.Builder()
                .url(backupUrl(endpoint))
                .header("Authorization", authHeader)
                .put(payload.toRequestBody(TACHIBK_MEDIA_TYPE))
                .build(),
        ).execute()
        response.use {
            if (it.code == 401 || it.code == 403) throw WebDavSyncException(WebDavSyncFailure.AUTHENTICATION_REJECTED)
            if (!it.isSuccessful) throw WebDavSyncException(WebDavSyncFailure.UPLOAD_REJECTED)
        }
    }

    private fun encode(snapshot: FolioBackup): ByteArray {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { gzip ->
            mapper.messages(snapshot, ExportTargetProfile.FOLIO_UNIVERSAL).forEach { message ->
                gzip.writeVarint((message.rootFieldNumber.toLong() shl 3) or message.wireType.toLong())
                when (message.wireType) {
                    WIRE_VARINT -> gzip.write(message.payload)
                    WIRE_FIXED64 -> {
                        require(message.payload.size == java.lang.Long.BYTES)
                        gzip.write(message.payload)
                    }
                    WIRE_LENGTH_DELIMITED -> {
                        gzip.writeVarint(message.payload.size.toLong())
                        gzip.write(message.payload)
                    }
                    WIRE_FIXED32 -> {
                        require(message.payload.size == java.lang.Integer.BYTES)
                        gzip.write(message.payload)
                    }
                    else -> error("Unsupported backup wire type")
                }
            }
        }
        return output.toByteArray()
    }

    private fun collectionUrl(endpoint: HttpUrl): HttpUrl =
        endpoint.newBuilder().addPathSegment("Folio").build()

    private fun backupUrl(endpoint: HttpUrl): HttpUrl =
        collectionUrl(endpoint).newBuilder().addPathSegment("backup.tachibk").build()

    private fun fail(onState: (WebDavSyncState) -> Unit, reason: WebDavSyncFailure): Nothing {
        onState(WebDavSyncState.Failed(reason))
        throw WebDavSyncException(reason)
    }

    companion object {
        const val REMOTE_BACKUP_PATH = "/Folio/backup.tachibk"
        private val TACHIBK_MEDIA_TYPE = "application/octet-stream".toMediaType()
        private const val WIRE_VARINT = 0
        private const val WIRE_FIXED64 = 1
        private const val WIRE_LENGTH_DELIMITED = 2
        private const val WIRE_FIXED32 = 5
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class WebDavBackupModule {
    @Binds abstract fun bindWebDavBackupSync(implementation: WebDavBackupSyncImpl): WebDavBackupSync
}

private fun java.io.OutputStream.writeVarint(value: Long) {
    require(value >= 0)
    var remaining = value
    while (remaining >= 0x80) {
        write(((remaining and 0x7f) or 0x80).toInt())
        remaining = remaining ushr 7
    }
    write(remaining.toInt())
}

private val WebDavSyncFailure.userMessage: String
    get() = when (this) {
        WebDavSyncFailure.INVALID_ENDPOINT -> "Use an HTTPS WebDAV endpoint without credentials in the URL."
        WebDavSyncFailure.CREDENTIALS_UNAVAILABLE -> "WebDAV credentials are unavailable."
        WebDavSyncFailure.AUTHENTICATION_REJECTED -> "The WebDAV server rejected authentication."
        WebDavSyncFailure.REMOTE_REJECTED -> "The WebDAV server could not read the backup."
        WebDavSyncFailure.INVALID_REMOTE_BACKUP -> "The remote backup is invalid or unreadable."
        WebDavSyncFailure.UPLOAD_REJECTED -> "The WebDAV server rejected the backup upload."
    }
