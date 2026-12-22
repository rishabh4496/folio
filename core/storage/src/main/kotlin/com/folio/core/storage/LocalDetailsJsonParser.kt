package com.folio.core.storage

import com.hippo.unifile.UniFile
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class LocalDetails(
    val title: String,
    val artist: String? = null,
    val author: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val status: Int = 0,
    val thumbnailUrl: String? = null,
)

object LocalDetailsJsonParser {
    fun parse(directory: UniFile): LocalDetails {
        val json = directory.findFile("details.json")
            ?.takeIf(UniFile::isFile)
            ?.let { runCatching { it.openInputStream().bufferedReader().use { reader -> reader.readText() } }.getOrNull() }
        val details = json?.let(::parseText)
        val cover = listOf("cover.jpg", "cover.jpeg", "cover.png", "cover.webp")
            .firstNotNullOfOrNull { name -> directory.findFile(name)?.takeIf(UniFile::isFile) }
        return details?.copy(thumbnailUrl = details.thumbnailUrl ?: cover?.uri?.toString())
            ?: LocalDetails(title = directory.name.orEmpty(), thumbnailUrl = cover?.uri?.toString())
    }

    fun parseText(json: String): LocalDetails? = runCatching {
        val fields = kotlinx.serialization.json.Json.parseToJsonElement(json).jsonObject
        LocalDetails(
            title = fields.string("title") ?: fields.string("series") ?: "",
            artist = fields.string("artist"),
            author = fields.string("author"),
            description = fields.string("description") ?: fields.string("summary"),
            genres = fields.strings("genres") ?: fields.string("genre")?.split(',')?.map(String::trim).orEmpty(),
            status = fields.int("status") ?: 0,
            thumbnailUrl = fields.string("cover") ?: fields.string("coverUrl"),
        )
    }.getOrNull()

    private fun JsonObject.string(key: String): String? = get(key)?.contentString()

    private fun JsonObject.int(key: String): Int? = get(key)?.contentString()?.toIntOrNull()

    private fun JsonObject.strings(key: String): List<String>? = (get(key) as? JsonArray)?.mapNotNull { it.contentString() }

    private fun JsonElement.contentString(): String? = runCatching {
        when (this) {
            is JsonPrimitive -> content.takeIf(String::isNotBlank)
            else -> jsonPrimitive.content.takeIf(String::isNotBlank)
        }
    }.getOrNull()
}
