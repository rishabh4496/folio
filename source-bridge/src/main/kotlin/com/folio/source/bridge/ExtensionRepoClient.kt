@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.folio.source.bridge

import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.protobuf.ProtoNumber
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import com.folio.core.domain.model.ExtensionRepo

data class ExtensionSourceInfo(val id: Long, val name: String, val language: String, val homeUrl: String)

data class ExtensionCandidate(
    val packageName: String,
    val name: String,
    val apkUrl: String,
    val versionCode: Long,
    val versionName: String,
    val contentRating: ContentRating,
    val language: String,
    val sources: List<ExtensionSourceInfo>,
    val signingKeyFingerprint: String?,
    val repositoryUrl: String,
)

enum class ContentRating { SAFE, MIXED, ADULT }

data class ExtensionCatalog(val repository: ExtensionRepo, val signingKeyFingerprint: String?, val extensions: List<ExtensionCandidate>)

@Singleton
class ExtensionRepoClient @Inject constructor(private val client: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }
    private val strictHttpsClient = client.newBuilder().followSslRedirects(false).build()

    suspend fun fetch(repository: ExtensionRepo): ExtensionCatalog {
        val repositoryUrl = repository.url.toHttpUrl()
        require(repositoryUrl.isHttps) { "Extension repository must use HTTPS" }
        val metadataUrl = repository.url.substringBeforeLast('/') + "/repo.json"
        val metadata = try {
            parseRepoJson(fetchBytes(metadataUrl).decodeToString())
        } catch (_: IOException) {
            null
        }
        val remoteFingerprint = metadata?.signingKeyFingerprint
        verifyFingerprint(repository.signingKeyFingerprint, remoteFingerprint)
        val v2Url = metadata?.indexV2?.takeIf(String::isNotBlank)?.let { resolveUrl(metadataUrl, it) }
        val (indexUrl, bytes) = if (v2Url != null && v2Url != repository.url) {
            try {
                v2Url to fetchBytes(v2Url)
            } catch (_: IOException) {
                // Fall back to the configured index URL when a repo's index_v2 mirror is stale (e.g., 404).
                repository.url to fetchBytes(repository.url)
            }
        } else {
            val target = v2Url ?: repository.url
            target to fetchBytes(target)
        }
        val trustedFingerprint = remoteFingerprint ?: repository.signingKeyFingerprint
        val extensions = if (indexUrl.endsWith(".pb", true)) {
            parseProtobuf(bytes, indexUrl, repository.url, trustedFingerprint)
        } else {
            parseLegacyJson(bytes.decodeToString(), indexUrl, repository.url, trustedFingerprint)
        }
        return ExtensionCatalog(repository, trustedFingerprint, extensions)
    }

    fun parseRepoJson(text: String): RepoMetadata {
        val repo = json.decodeFromString<RepoJson>(text)
        val fingerprint = repo.meta?.signingKeyFingerprint ?: repo.signingKeyFingerprint
        require(fingerprint == null || fingerprint.matches(Regex("[a-fA-F0-9]{64}"))) {
            "Repository signingKeyFingerprint must be SHA-256 hex"
        }
        return RepoMetadata(repo.name ?: repo.meta?.name, repo.indexV2.orEmpty(), fingerprint?.lowercase())
    }

    fun parseLegacyJson(text: String, indexUrl: String, repositoryUrl: String, fingerprint: String? = null): List<ExtensionCandidate> {
        val entries = json.decodeFromString<List<LegacyExtension>>(text)
        return entries.map { extension ->
            require(extension.packageName.isNotBlank() && extension.apk.isNotBlank()) { "Invalid legacy extension record" }
            ExtensionCandidate(
                packageName = extension.packageName,
                name = extension.name,
                apkUrl = resolveUrl(indexUrl, extension.apk),
                versionCode = extension.code,
                versionName = extension.version,
                contentRating = when (extension.nsfw) {
                    0 -> ContentRating.SAFE
                    1 -> ContentRating.ADULT
                    else -> ContentRating.MIXED
                },
                language = extension.lang,
                sources = extension.sources.map { ExtensionSourceInfo(it.id, it.name, it.lang, it.baseUrl) },
                signingKeyFingerprint = fingerprint,
                repositoryUrl = repositoryUrl,
            )
        }
    }

    fun parseProtobuf(bytes: ByteArray, indexUrl: String, repositoryUrl: String, fingerprint: String? = null): List<ExtensionCandidate> {
        val encoded = runCatching { ProtoBuf.decodeFromByteArray<MihonNetworkStore>(bytes).extensionList?.extensions }
            .getOrNull()
            ?: ProtoBuf.decodeFromByteArray<MihonExtensionList>(bytes).extensions
        return encoded.map { extension ->
            require(extension.packageName.isNotBlank() && extension.resources.apkUrl.isNotBlank()) {
                "Invalid protobuf extension record"
            }
            ExtensionCandidate(
                packageName = extension.packageName,
                name = extension.name,
                apkUrl = resolveUrl(indexUrl, extension.resources.apkUrl),
                versionCode = extension.versionCode,
                versionName = extension.versionName,
                contentRating = when (extension.contentWarning) {
                    MihonWarning.SAFE, MihonWarning.UNSPECIFIED -> ContentRating.SAFE
                    MihonWarning.MIXED -> ContentRating.MIXED
                    MihonWarning.NSFW -> ContentRating.ADULT
                },
                language = extension.sources.map { it.language }.distinct().singleOrNull() ?: "mul",
                sources = extension.sources.map { ExtensionSourceInfo(it.id, it.name, it.language, it.homeUrl) },
                signingKeyFingerprint = fingerprint,
                repositoryUrl = repositoryUrl,
            )
        }
    }

    fun verifyFingerprint(expected: String?, advertised: String?) {
        if (expected == null) return
        require(expected.matches(Regex("[a-fA-F0-9]{64}"))) { "Saved repository signing fingerprint must be SHA-256 hex" }
        require(advertised != null && MessageDigest.isEqual(expected.lowercase().toByteArray(), advertised.lowercase().toByteArray())) {
            "Repository signing fingerprint does not match the saved store key"
        }
    }

    fun allowedByRating(candidate: ExtensionCandidate, allowMixed: Boolean, allowAdult: Boolean): Boolean = when (candidate.contentRating) {
        ContentRating.SAFE -> true
        ContentRating.MIXED -> allowMixed || allowAdult
        ContentRating.ADULT -> allowAdult
    }

    private suspend fun fetchBytes(url: String): ByteArray = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        strictHttpsClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Extension store returned HTTP ${response.code}")
            requireNotNull(response.body) { "Extension store returned an empty response" }.bytes()
        }
    }

    private fun resolveUrl(indexUrl: String, value: String): String {
        val resolved = requireNotNull(indexUrl.toHttpUrl().resolve(value)) { "Invalid extension APK URL" }
        require(resolved.isHttps) { "Extension downloads must use HTTPS" }
        return resolved.toString()
    }
}

data class RepoMetadata(val name: String?, val indexV2: String, val signingKeyFingerprint: String?)

@Serializable
private data class RepoJson(
    val name: String? = null,
    @SerialName("index_v2") val indexV2: String? = null,
    val signingKeyFingerprint: String? = null,
    val meta: RepoMeta? = null,
)

@Serializable
private data class RepoMeta(val name: String? = null, val signingKeyFingerprint: String? = null)

@Serializable
private data class LegacyExtension(
    val name: String = "",
    @SerialName("pkg") val packageName: String = "",
    val apk: String = "",
    val version: String = "",
    @SerialName("code") val code: Long = 0,
    val lang: String = "und",
    val nsfw: Int = 0,
    val sources: List<LegacySource> = emptyList(),
)

@Serializable
private data class LegacySource(val id: Long = 0, val name: String = "", val lang: String = "und", val baseUrl: String = "")

@Serializable
private data class MihonNetworkStore(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val badgeLabel: String = "",
    @ProtoNumber(3) val signingKey: String = "",
    @ProtoNumber(4) val contact: MihonContact = MihonContact(),
    @ProtoNumber(5) val iconUrl: String? = null,
    @ProtoNumber(101) val extensionList: MihonExtensionList? = null,
    @ProtoNumber(102) val extensionListUrl: String? = null,
)

@Serializable
private data class MihonContact(@ProtoNumber(1) val website: String = "", @ProtoNumber(2) val discord: String? = null)

@Serializable
private data class MihonExtensionList(@ProtoNumber(1) val extensions: List<MihonExtension> = emptyList())

@Serializable
private data class MihonExtension(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val packageName: String = "",
    @ProtoNumber(3) val resources: MihonResources = MihonResources(),
    @ProtoNumber(4) val extensionLib: String = "",
    @ProtoNumber(5) val versionCode: Long = 0,
    @ProtoNumber(6) val versionName: String = "",
    @ProtoNumber(7) val contentWarning: MihonWarning = MihonWarning.UNSPECIFIED,
    @ProtoNumber(8) val sources: List<MihonSource> = emptyList(),
)

@Serializable
private data class MihonResources(@ProtoNumber(1) val apkUrl: String = "", @ProtoNumber(2) val iconUrl: String = "")

@Serializable
private data class MihonSource(
    @ProtoNumber(1) val id: Long = 0,
    @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val language: String = "und",
    @ProtoNumber(4) val homeUrl: String = "",
    @ProtoNumber(5) val mirrorUrls: List<String> = emptyList(),
    @ProtoNumber(7) val message: String? = null,
)

@Serializable
private enum class MihonWarning { UNSPECIFIED, SAFE, MIXED, NSFW }
