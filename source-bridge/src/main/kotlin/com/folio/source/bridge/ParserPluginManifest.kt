package com.folio.source.bridge

import android.content.Context
import com.folio.core.domain.model.ExtensionRepoType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ParserPluginEndpoint(
    val name: String,
    val repository: String,
    val releaseApi: String,
    val mirrors: List<String> = emptyList(),
)

@Serializable
private data class DefaultRepoDocument(
    val repositories: List<DefaultRepoRow>,
    val parserPlugins: List<ParserPluginEndpoint> = emptyList(),
)

@Serializable
private data class DefaultRepoRow(
    val name: String,
    val url: String,
    val type: String,
    val signingKeyFingerprint: String? = null,
)

data class DefaultRepoManifest(val repositories: List<DefaultRepoRowView>, val parserPlugins: List<ParserPluginEndpoint>)
data class DefaultRepoRowView(val name: String, val url: String, val type: String, val signingKeyFingerprint: String?)

object ParserPluginManifestReader {
    private val json = Json { ignoreUnknownKeys = true }

    fun read(context: Context): DefaultRepoManifest = context.assets.open("default_repos.json").bufferedReader().use { parse(it.readText()) }

    fun parse(text: String): DefaultRepoManifest {
        val document = json.decodeFromString<DefaultRepoDocument>(text)
        require(document.repositories.all {
            it.url.startsWith("https://") &&
                runCatching { ExtensionRepoType.valueOf(it.type) }.isSuccess &&
                (it.signingKeyFingerprint == null || it.signingKeyFingerprint.matches(Regex("[a-fA-F0-9]{64}")))
        })
        require(document.parserPlugins.all {
            it.repository.isNotBlank() && it.releaseApi.startsWith("https://") && it.mirrors.all { mirror -> mirror.startsWith("https://") }
        })
        return DefaultRepoManifest(
            document.repositories.map { DefaultRepoRowView(it.name, it.url, it.type, it.signingKeyFingerprint) },
            document.parserPlugins,
        )
    }
}
