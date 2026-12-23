package com.folio.core.backup

import com.folio.core.domain.model.MangaItem
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDavBackupSyncTest {
    @Test
    fun downloadsMergesUploadsAndReportsStateTransitions() {
        val transport = ScriptedTransport(
            PlannedResponse(200, emptyBackupBytes()),
            PlannedResponse(405),
            PlannedResponse(201),
        )
        val sync = WebDavBackupSyncImpl(OkHttpClient.Builder().addInterceptor(transport).build())
        val local = sampleBackup()
        val states = mutableListOf<WebDavSyncState>()

        val result = kotlinx.coroutines.runBlocking {
            sync.sync(
                endpointUrl = "https://dav.example/user",
                credentials = WebDavCredentialProvider { WebDavCredentials("folio", "secret-value") },
                localSnapshot = local,
                onState = states::add,
            )
        }

        assertEquals(
            listOf(
                WebDavSyncState.Validating,
                WebDavSyncState.Connecting,
                WebDavSyncState.Downloading,
                WebDavSyncState.Merging,
                WebDavSyncState.Uploading,
                WebDavSyncState.Completed,
            ),
            states,
        )
        assertEquals("/Folio/backup.tachibk", result.remotePath)
        assertTrue(result.hadRemoteSnapshot)
        assertEquals(local, result.mergedSnapshot)
        assertEquals(listOf("GET", "MKCOL", "PUT"), transport.requests.map { it.method })
        assertEquals("/user/Folio/backup.tachibk", transport.requests[2].url.encodedPath)
        assertEquals("/user/Folio", transport.requests[1].url.encodedPath)
        assertTrue(transport.requests.all { it.header("Authorization") != null })
        val uploaded = Buffer().also { requireNotNull(transport.requests[2].body).writeTo(it) }.readByteArray()
        val decodedUpload = BackupProtoMapperImpl().read(ByteArrayInputStream(uploaded))
        assertEquals("One", decodedUpload.media.single().item.title)
        assertEquals(2L, decodedUpload.media.single().item.sourceId)
        assertEquals("series/one", decodedUpload.media.single().item.url)
        assertFalse(WebDavCredentials("folio", "secret-value").toString().contains("secret-value"))
    }

    @Test
    fun rejectsHttpBeforeReadingCredentials() {
        val transport = ScriptedTransport()
        val states = mutableListOf<WebDavSyncState>()
        var loaded = false

        val failure = kotlinx.coroutines.runBlocking {
            runCatching {
                WebDavBackupSyncImpl(OkHttpClient.Builder().addInterceptor(transport).build()).sync(
                    endpointUrl = "http://dav.example/user",
                    credentials = WebDavCredentialProvider {
                        loaded = true
                        WebDavCredentials("folio", "secret-value")
                    },
                    localSnapshot = FolioBackup(),
                    onState = states::add,
                )
            }.exceptionOrNull()
        }

        assertEquals(WebDavSyncFailure.INVALID_ENDPOINT, (failure as WebDavSyncException).failure)
        assertEquals(listOf(WebDavSyncState.Validating, WebDavSyncState.Failed(WebDavSyncFailure.INVALID_ENDPOINT)), states)
        assertFalse(loaded)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun invalidRemoteBackupEndsInFailureWithoutExposingCredentials() {
        val transport = ScriptedTransport(PlannedResponse(200, "not a backup".encodeToByteArray()))
        val states = mutableListOf<WebDavSyncState>()
        val failure = kotlinx.coroutines.runBlocking {
            runCatching {
                WebDavBackupSyncImpl(OkHttpClient.Builder().addInterceptor(transport).build()).sync(
                    endpointUrl = "https://dav.example/user",
                    credentials = WebDavCredentialProvider { WebDavCredentials("folio", "secret-value") },
                    localSnapshot = FolioBackup(),
                    onState = states::add,
                )
            }.exceptionOrNull()
        }

        assertEquals(WebDavSyncFailure.INVALID_REMOTE_BACKUP, (failure as WebDavSyncException).failure)
        assertEquals(WebDavSyncState.Failed(WebDavSyncFailure.INVALID_REMOTE_BACKUP), states.last())
        assertFalse(failure.message.orEmpty().contains("secret-value"))
        assertEquals(1, transport.requests.size)
    }

    private fun sampleBackup() = FolioBackup(
        media = listOf(BackupMedia(MangaItem(id = 1, sourceId = 2, url = "series/one", title = "One"))),
    )

    private fun emptyBackupBytes(): ByteArray = ByteArrayOutputStream().also { output ->
        GZIPOutputStream(output).use { }
    }.toByteArray()

    private data class PlannedResponse(val code: Int, val body: ByteArray = byteArrayOf())

    private class ScriptedTransport(vararg plannedResponses: PlannedResponse) : Interceptor {
        private val responses = plannedResponses.toMutableList()
        val requests = mutableListOf<Request>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            requests += request
            val planned = responses.removeAt(0)
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(planned.code)
                .message("test")
                .body(planned.body.toResponseBody("application/octet-stream".toMediaType()))
                .build()
        }
    }
}
