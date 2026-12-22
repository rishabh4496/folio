package com.folio.core.backup

import com.folio.core.domain.model.Category
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.ReadingHistory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class KotatsuBackupImport(
    val backup: FolioBackup,
    val summary: KotatsuImportSummary,
    /** Raw JSON payloads from sections this codec does not model, keyed by safe root entry name. */
    val opaqueSections: Map<String, ByteArray> = emptyMap(),
)

/** Reads and writes Kotatsu's ZIP archive whose root entries are JSON arrays named without extensions. */
class KotatsuBackupCodec(
    private val appId: String = "com.folio.app",
    private val appVersion: Int = 10_000,
    private val clock: () -> Long = System::currentTimeMillis,
    private val curatedSourceIds: Map<String, Long> = emptyMap(),
    private val offlineSources: List<BackupSource> = emptyList(),
) {
    private val json = Json { allowSpecialFloatingPointValues = true; encodeDefaults = true }

    fun encode(backup: FolioBackup): ByteArray = encode(KotatsuBackupImport(backup, KotatsuImportSummary(0, emptyList(), emptyList())))

    fun encode(imported: KotatsuBackupImport): ByteArray = ByteArrayOutputStream().use { output ->
        write(imported, output)
        output.toByteArray()
    }

    fun write(backup: FolioBackup, output: OutputStream) = write(
        KotatsuBackupImport(backup, KotatsuImportSummary(0, emptyList(), emptyList())),
        output,
    )

    fun write(imported: KotatsuBackupImport, output: OutputStream) {
        val backup = imported.backup
        ZipOutputStream(output).use { zip ->
            val sourceNames = backup.sources.associate { it.id to it.name }
            val mangaRecords = backup.media.filter { it.item is MangaItem }
            val createdAt = clock()
            val indexRows = mangaRecords.map { record ->
                val item = record.item as MangaItem
                val sourceName = sourceNames[item.sourceId] ?: item.sourceId.toString()
                buildJsonObject {
                    put("manga_id", exportMangaId(sourceName, item.url).json())
                    put("chapters", JsonArray(record.chapters.map { chapterIndexJson(it, sourceName) }))
                }
            }.ifEmpty {
                listOf(buildJsonObject {
                    put("app_id", appId.json())
                    put("app_version", appVersion.json())
                    put("created_at", createdAt.json())
                })
            }
            zip.writeArray("index", indexRows)
            zip.writeArray("categories", backup.categories.map(::categoryJson))
            zip.writeArray("sources", kotatsuSources(backup).map(::sourceJson))

            val favouriteRows = backup.media.filter { it.item is MangaItem && it.item.favorite }.flatMap { record ->
                val item = record.item as MangaItem
                val sourceName = sourceNames[item.sourceId] ?: item.sourceId.toString()
                val categoryIds = record.categoryIds.ifEmpty { setOf(0L) }
                categoryIds.map { categoryId ->
                    buildJsonObject {
                        put("manga_id", exportMangaId(sourceName, item.url).json())
                        put("category_id", categoryId.json())
                        put("sort_key", 0.json())
                        put("pinned", false.json())
                        put("created_at", item.dateAdded.json())
                        put("manga", mangaJson(item, sourceName))
                    }
                }
            }
            zip.writeArray("favourites", favouriteRows)

            val historyRows = backup.media.filter { it.item is MangaItem }.flatMap { record ->
                val item = record.item as MangaItem
                val sourceName = sourceNames[item.sourceId] ?: item.sourceId.toString()
                record.history.filter { it.mediaType == MediaType.MANGA }.map { history ->
                    val chapter = record.chapters.firstOrNull { it.id == history.chapterOrEpisodeId }
                    buildJsonObject {
                        put("manga_id", exportMangaId(sourceName, item.url).json())
                        put("created_at", history.lastReadEpochMs.json())
                        put("updated_at", history.lastReadEpochMs.json())
                        put("chapter_id", chapter?.let { exportChapterId(sourceName, it) }?.json() ?: history.chapterOrEpisodeId.json())
                        put("page", chapter?.lastPageRead?.json() ?: 0.json())
                        put("scroll", 0.json())
                        put("percent", (-1f).json())
                        put("chapters", record.chapters.size.json())
                        put("manga", mangaJson(item, sourceName))
                    }
                }
            }
            zip.writeArray("history", historyRows)

            val bookmarkRows = backup.media.filter { it.item is MangaItem }.mapNotNull { record ->
                val item = record.item as MangaItem
                val chapters = record.chapters.filter(ChapterItem::bookmark)
                if (chapters.isEmpty()) return@mapNotNull null
                val name = sourceNames[item.sourceId] ?: item.sourceId.toString()
                buildJsonObject {
                    put("manga", mangaJson(item, name, includeTags = false))
                    put("tags", mangaTags(item, name))
                    put("bookmarks", JsonArray(chapters.map { chapter ->
                        buildJsonObject {
                            put("manga_id", exportMangaId(name, item.url).json())
                            put("page_id", kotatsuUid(name, "${chapter.url}#page=${chapter.lastPageRead}").json())
                            put("chapter_id", exportChapterId(name, chapter).json())
                            put("page", chapter.lastPageRead.json())
                            put("scroll", 0.json())
                            put("image_url", (chapter.thumbnailUrl ?: item.thumbnailUrl ?: "").json())
                            put("created_at", chapter.lastModifiedAt.json())
                            put("percent", (-1f).json())
                        }
                    }))
                }
            }
            zip.writeArray("bookmarks", bookmarkRows)

            imported.opaqueSections.forEach { (name, payload) ->
                if (name !in SUPPORTED_SECTIONS && isSafeRootEntry(name)) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(payload)
                    zip.closeEntry()
                }
            }
        }
    }

    fun decode(bytes: ByteArray, sourceIdResolver: (String) -> Long? = { null }): KotatsuBackupImport =
        read(ByteArrayInputStream(bytes), sourceIdResolver)

    fun read(input: InputStream, sourceIdResolver: (String) -> Long? = { null }): KotatsuBackupImport {
        val archiveSections = readSections(input)
        val sections = archiveSections.parsed
        val categories = sections["categories"].asArray().map { row ->
            val value = row.jsonObject
            val flags = (if (value.boolean("track")) TRACK_CATEGORY_FLAG else 0) or
                (if (value.boolean("show_in_lib")) SHOW_IN_LIBRARY_FLAG else 0)
            Category(value.long("category_id"), value.string("title"), value.int("sort_key"), flags)
        }
        val sourceRows = sections["sources"].asArray().map { it.jsonObject.string("source") }
        val resolvedIds = mutableMapOf<String, Long>()
        val unmatched = linkedSetOf<String>()
        fun resolveSource(name: String): Long = resolvedIds.getOrPut(name) {
            val normalizedName = normalizeSourceName(name)
            curatedSourceIds.entries.firstOrNull { normalizeSourceName(it.key) == normalizedName }?.value
                ?: offlineSources.firstOrNull { normalizeSourceName(it.name) == normalizedName }?.id
                ?: sourceIdResolver(name)
                ?: seeded31xHash(0L, name).also { unmatched += name }
        }

        val records = linkedMapOf<Pair<String, String>, MutableImportedMedia>()
        val recordByMangaId = mutableMapOf<Long, MutableImportedMedia>()
        fun mediaFor(manga: JsonObject, archiveMangaId: Long? = null): MutableImportedMedia {
            val sourceName = manga.string("source")
            val sourceId = resolveSource(sourceName)
            val url = manga.string("url")
            require(url.isNotBlank()) { "Kotatsu manga URL is missing" }
            val key = sourceName to url
            val record = records.getOrPut(key) {
                val genres = manga["tags"].asArray().mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
                val rating = manga["content_rating"]?.jsonPrimitive?.contentOrNull
                    ?: if (manga["nsfw"]?.jsonPrimitive?.content == "true") "ADULT" else null
                MutableImportedMedia(
                    MangaItem(
                        id = exportMangaId(sourceName, url),
                        sourceId = sourceId,
                        url = url,
                        title = manga.string("title"),
                        author = manga.stringOrNull("author"),
                        description = null,
                        genres = genres,
                        status = 0,
                        thumbnailUrl = manga.stringOrNull("cover_url")?.takeIf(String::isNotBlank),
                        contentRating = rating,
                    ),
                )
            }
            recordByMangaId[exportMangaId(sourceName, url)] = record
            manga.long("id").takeIf { it != 0L }?.let { recordByMangaId[it] = record }
            archiveMangaId?.takeIf { it != 0L }?.let { recordByMangaId[it] = record }
            return record
        }

        sections["favourites"].asArray().forEach { value ->
            val favourite = value.jsonObject
            val record = mediaFor(favourite.objectAt("manga"), favourite.long("manga_id"))
            record.categories += favourite.long("category_id")
            record.item = record.item.copy(
                favorite = true,
                dateAdded = favourite.long("created_at"),
                favoriteModifiedAt = favourite.long("created_at"),
            )
        }

        sections["history"].asArray().forEach { value ->
            val history = value.jsonObject
            val record = mediaFor(history.objectAt("manga"), history.long("manga_id"))
            val chapterId = history.long("chapter_id")
            record.history += ReadingHistory(
                mediaId = record.item.id,
                chapterOrEpisodeId = chapterId,
                lastReadEpochMs = history.long("updated_at"),
                readDurationMs = 0,
                mediaType = MediaType.MANGA,
            )
            record.upsertChapter(
                ChapterItem(
                    id = chapterId,
                    mediaId = record.item.id,
                    url = "",
                    name = "Reading position",
                    lastPageRead = history.int("page"),
                    lastModifiedAt = history.long("updated_at"),
                ),
            )
            record.item = record.item.copy(lastModifiedAt = maxOf(record.item.lastModifiedAt, history.long("updated_at")))
        }

        sections["index"].asArray().forEach { value ->
            val index = value.jsonObject
            val record = recordByMangaId[index.long("manga_id")] ?: return@forEach
            index["chapters"].asArray().forEach { encoded ->
                val chapter = encoded.jsonObject
                val id = chapter.long("id").takeIf { it != 0L } ?: chapter.long("chapter_id")
                if (id == 0L) return@forEach
                val mapped = ChapterItem(
                    id = id,
                    mediaId = record.item.id,
                    url = chapter.string("url"),
                    name = chapter.string("name").ifBlank { "Chapter" },
                    scanlator = chapter.stringOrNull("scanlator"),
                    dateUpload = chapter.long("upload_date"),
                    chapterNumber = chapter.float("number", -1f),
                )
                record.upsertChapter(mapped)
            }
        }

        sections["bookmarks"].asArray().forEach { value ->
            val bookmarkGroup = value.jsonObject
            val record = mediaFor(bookmarkGroup.objectAt("manga"))
            bookmarkGroup["bookmarks"].asArray().forEach { encoded ->
                val bookmark = encoded.jsonObject
                val chapterId = bookmark.long("chapter_id")
                val chapter = ChapterItem(
                    id = chapterId,
                    mediaId = record.item.id,
                    url = "",
                    name = "Bookmark",
                    bookmark = true,
                    lastPageRead = bookmark.int("page"),
                    lastModifiedAt = bookmark.long("created_at"),
                    thumbnailUrl = bookmark.stringOrNull("image_url"),
                )
                record.upsertChapter(chapter)
                record.item = record.item.copy(lastModifiedAt = maxOf(record.item.lastModifiedAt, chapter.lastModifiedAt))
            }
        }

        val backupSources = (sourceRows + records.keys.map { it.first }).distinct().map { name ->
            BackupSource(resolveSource(name), name)
        }
        val media = records.values.map { record ->
            BackupMedia(record.item, record.chapters.toList(), categoryIds = record.categories.toSet(), history = record.history.toList())
        }
        return KotatsuBackupImport(
            FolioBackup(media = media, categories = categories, sources = backupSources),
            KotatsuImportSummary(
                media.size,
                unmatched.toList(),
                media.filter { imported -> imported.chapters.none { it.url.isNotBlank() } }
                    .map { it.item.title }.distinct(),
            ),
            archiveSections.opaque,
        )
    }

    /** Kotatsu's MangaParser.generateUid(url): seeded 31x hash of parser source name then relative URL. */
    fun exportMangaId(sourceName: String, url: String): Long = kotatsuUid(sourceName, url)

    private fun kotatsuSources(backup: FolioBackup): List<BackupSource> {
        val byId = backup.sources.associateBy(BackupSource::id).toMutableMap()
        backup.media.map { it.item }.forEach { item ->
            if (item.mediaType == MediaType.MANGA && item.sourceId !in byId) {
                byId[item.sourceId] = BackupSource(item.sourceId, item.sourceId.toString())
            }
        }
        return byId.values.sortedBy(BackupSource::id)
    }

    private fun categoryJson(category: Category) = buildJsonObject {
        put("category_id", category.id.json())
        put("created_at", 0.json())
        put("sort_key", category.order.json())
        put("title", category.name.json())
        put("order", "NEWEST".json())
        put("track", (category.flags and TRACK_CATEGORY_FLAG != 0).json())
        put("show_in_lib", (category.flags and SHOW_IN_LIBRARY_FLAG != 0).json())
    }

    private fun sourceJson(source: BackupSource) = buildJsonObject {
        put("source", source.name.json())
        put("sort_key", 0.json())
        put("used_at", 0.json())
        put("added_in", 0.json())
        put("pinned", false.json())
        put("enabled", true.json())
    }

    private fun chapterIndexJson(chapter: ChapterItem, sourceName: String) = buildJsonObject {
        put("id", exportChapterId(sourceName, chapter).json())
        put("name", chapter.name.json())
        put("number", chapter.chapterNumber.json())
        put("url", chapter.url.json())
        put("scanlator", chapter.scanlator?.json() ?: JsonNull)
        put("upload_date", chapter.dateUpload.json())
        put("branch", JsonNull)
    }

    private fun mangaJson(item: MangaItem, sourceName: String, includeTags: Boolean = true) = buildJsonObject {
        put("id", exportMangaId(sourceName, item.url).json())
        put("title", item.title.json())
        put("alt_title", JsonNull)
        put("url", item.url.json())
        put("public_url", item.url.json())
        put("rating", (-1f).json())
        put("nsfw", (item.contentRating.equals("ADULT", true)).json())
        put("content_rating", item.contentRating?.json() ?: JsonNull)
        put("cover_url", (item.thumbnailUrl ?: "").json())
        put("large_cover_url", JsonNull)
        put("state", JsonNull)
        put("author", listOfNotNull(item.author, item.artist).distinct().takeIf { it.isNotEmpty() }?.joinToString(", ")?.json() ?: JsonNull)
        put("source", sourceName.json())
        put("tags", if (includeTags) mangaTags(item, sourceName) else JsonArray(emptyList()))
    }

    private fun mangaTags(item: MangaItem, sourceName: String) = JsonArray(item.genres.distinct().map { genre ->
        buildJsonObject {
            put("id", kotatsuUid(sourceName, "tag:$genre").json())
            put("title", genre.json())
            put("key", genre.lowercase().json())
            put("source", sourceName.json())
            put("pinned", false.json())
        }
    })

    private fun ZipOutputStream.writeArray(name: String, values: List<JsonObject>) {
        putNextEntry(ZipEntry(name))
        write(JsonArray(values).toString().toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private data class ReadSections(val parsed: Map<String, JsonElement>, val opaque: Map<String, ByteArray>)

    private fun readSections(input: InputStream): ReadSections {
        val sections = mutableMapOf<String, JsonElement>()
        val opaque = mutableMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || '/' in entry.name || '\\' in entry.name) {
                    zip.closeEntry()
                    continue
                }
                if (entry.name in SUPPORTED_SECTIONS) {
                    require(entry.name !in sections) { "Duplicate Kotatsu backup section: ${entry.name}" }
                    val bytes = zip.readBounded(MAX_SECTION_BYTES)
                    sections[entry.name] = json.parseToJsonElement(bytes.decodeToString())
                } else if (isSafeRootEntry(entry.name)) {
                    require(entry.name !in opaque) { "Duplicate Kotatsu backup section: ${entry.name}" }
                    opaque[entry.name] = zip.readBounded(MAX_SECTION_BYTES)
                }
                zip.closeEntry()
            }
        }
        return ReadSections(sections, opaque)
    }

    private class MutableImportedMedia(var item: MangaItem) {
        val categories = linkedSetOf<Long>()
        val chapters = mutableListOf<ChapterItem>()
        val history = mutableListOf<ReadingHistory>()

        fun upsertChapter(chapter: ChapterItem) {
            val index = chapters.indexOfFirst { it.id == chapter.id }
            if (index < 0) chapters += chapter
            else {
                val current = chapters[index]
                chapters[index] = chapter.copy(
                    url = chapter.url.ifBlank { current.url },
                    name = chapter.name.ifBlank { current.name },
                    scanlator = chapter.scanlator ?: current.scanlator,
                    read = current.read || chapter.read,
                    bookmark = current.bookmark || chapter.bookmark,
                    lastPageRead = maxOf(current.lastPageRead, chapter.lastPageRead),
                    dateUpload = maxOf(current.dateUpload, chapter.dateUpload),
                    chapterNumber = chapter.chapterNumber.takeIf { it >= 0f } ?: current.chapterNumber,
                    lastModifiedAt = maxOf(current.lastModifiedAt, chapter.lastModifiedAt),
                    thumbnailUrl = chapter.thumbnailUrl ?: current.thumbnailUrl,
                )
            }
        }
    }

    private fun JsonElement?.asArray(): JsonArray = this?.jsonArray ?: JsonArray(emptyList())
    private fun JsonObject.objectAt(name: String): JsonObject = requireNotNull(get(name)).jsonObject
    private fun JsonObject.string(name: String): String = get(name)?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.stringOrNull(name: String): String? = get(name)?.jsonPrimitive?.contentOrNull
    private fun JsonObject.long(name: String): Long = get(name)?.jsonPrimitive?.longOrNull ?: 0L
    private fun JsonObject.int(name: String): Int = get(name)?.jsonPrimitive?.intOrNull ?: 0
    private fun JsonObject.float(name: String, default: Float): Float = get(name)?.jsonPrimitive?.contentOrNull?.toFloatOrNull() ?: default
    private fun JsonObject.boolean(name: String): Boolean = get(name)?.jsonPrimitive?.content == "true"
    private fun String.json() = JsonPrimitive(this)
    private fun Long.json() = JsonPrimitive(this)
    private fun Int.json() = JsonPrimitive(this)
    private fun Float.json() = JsonPrimitive(this)
    private fun Boolean.json() = JsonPrimitive(this)

    private fun isSafeRootEntry(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\\' !in name && name.none { it.isISOControl() }

    private fun InputStream.readBounded(maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(out.size() + count <= maxBytes) { "Kotatsu backup section exceeds the size limit" }
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun exportChapterId(sourceName: String, chapter: ChapterItem): Long =
        chapter.url.takeIf(String::isNotBlank)?.let { kotatsuUid(sourceName, it) } ?: chapter.id

    private fun kotatsuUid(sourceName: String, relativeUrl: String): Long {
        var hash = KOTATSU_LONG_HASH_SEED
        sourceName.forEach { hash = hash * 31L + it.code }
        relativeUrl.forEach { hash = hash * 31L + it.code }
        return hash
    }

    private fun normalizeSourceName(name: String): String = name.trim().lowercase(Locale.ROOT)

    private fun seeded31xHash(seed: Long, value: String): Long =
        value.fold(seed) { hash, char -> hash * 31L + char.code }

    private companion object {
        const val KOTATSU_LONG_HASH_SEED = 1_125_899_906_842_597L
        const val TRACK_CATEGORY_FLAG = 1
        const val SHOW_IN_LIBRARY_FLAG = 2
        const val MAX_SECTION_BYTES = 64 * 1024 * 1024
        val SUPPORTED_SECTIONS = setOf("index", "categories", "sources", "favourites", "history", "bookmarks")
    }
}
