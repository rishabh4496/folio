package com.folio.core.backup

import com.folio.core.domain.model.Category
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.ReadingHistory
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KotatsuBackupCodecTest {
    @Test
    fun zipJsonRoundTripKeepsFavouritesCategoriesHistoryAndBookmarks() {
        val manga = MangaItem(
            id = 10,
            sourceId = 42,
            url = "manga/東京",
            title = "東京 story",
            author = "Writer",
            genres = listOf("Drama", "Mystery"),
            thumbnailUrl = "https://example.org/cover.jpg",
            favorite = true,
            dateAdded = 100,
            contentRating = "SUGGESTIVE",
        )
        val chapter = ChapterItem(
            id = 77,
            mediaId = manga.id,
            url = "chapter/1",
            name = "Chapter 1",
            bookmark = true,
            lastPageRead = 6,
            lastModifiedAt = 200,
            thumbnailUrl = "https://example.org/page.jpg",
        )
        val backup = FolioBackup(
            media = listOf(
                BackupMedia(
                    item = manga,
                    chapters = listOf(chapter),
                    categoryIds = setOf(5),
                    history = listOf(ReadingHistory(manga.id, chapter.id, 300, 0, MediaType.MANGA)),
                ),
            ),
            categories = listOf(Category(5, "Reading", order = 2, flags = 3)),
            sources = listOf(BackupSource(42, "MangaDex", "en")),
        )
        val codec = KotatsuBackupCodec(clock = { 500 })

        val bytes = codec.encode(backup)
        val names = buildSet {
            ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    add(entry.name)
                }
            }
        }
        assertEquals(setOf("index", "categories", "sources", "favourites", "history", "bookmarks"), names)
        val index = readEntry(bytes, "index")
        assertTrue(index.contains("\"manga_id\":${codec.exportMangaId("MangaDex", manga.url)}"))
        assertTrue(index.contains("\"chapters\":[{"))

        val restored = codec.decode(bytes) { name -> if (name == "MangaDex") 42 else null }
        val imported = restored.backup.media.single()
        assertEquals(codec.exportMangaId("MangaDex", manga.url), imported.item.id)
        assertTrue(imported.item.favorite)
        assertEquals(setOf(5L), imported.categoryIds)
        assertEquals(listOf("Drama", "Mystery"), imported.item.genres)
        assertEquals(300L, imported.history.single().lastReadEpochMs)
        assertTrue(imported.chapters.single().bookmark)
        assertEquals(6, imported.chapters.single().lastPageRead)
        assertEquals("chapter/1", imported.chapters.single().url)
        assertEquals(Category(5, "Reading", 2, 3), restored.backup.categories.single())
        assertEquals(1, restored.summary.importedMedia)
        assertTrue(restored.summary.unmatchedSources.isEmpty())
        assertTrue(restored.summary.entriesNeedingChapterRefresh.isEmpty())

        val remappedSource = codec.decode(bytes) { 100L }
        assertEquals(100L, remappedSource.backup.media.single().item.sourceId)
        assertEquals("chapter/1", remappedSource.backup.media.single().chapters.single().url)

        val secondRoundTrip = codec.decode(codec.encode(restored)) { name -> if (name == "MangaDex") 42 else null }
        assertEquals("東京 story", secondRoundTrip.backup.media.single().item.title)
        assertEquals("chapter/1", secondRoundTrip.backup.media.single().chapters.single().url)
        assertEquals(300L, secondRoundTrip.backup.media.single().history.single().lastReadEpochMs)
    }

    @Test
    fun unregisteredKotatsuSourcesAreReportedAndHashIdsAreDeterministic() {
        val codec = KotatsuBackupCodec(clock = { 0 })
        val backup = FolioBackup(
            media = listOf(
                BackupMedia(MangaItem(1, 5, "series/one", "One", favorite = true)),
            ),
            sources = listOf(BackupSource(5, "OfflineSource")),
        )
        val bytes = codec.encode(backup)
        val restored = codec.decode(bytes)
        val restoredAgain = codec.decode(bytes)

        val importedItem = restored.backup.media.single().item as MangaItem
        val repeatedItem = restoredAgain.backup.media.single().item as MangaItem
        assertEquals(codec.exportMangaId("OfflineSource", importedItem.url), importedItem.id)
        assertEquals(importedItem.id, repeatedItem.id)
        assertFalse(restored.summary.unmatchedSources.isEmpty())
        assertEquals(1, restored.summary.entriesNeedingChapterRefresh.size)
    }

    @Test
    fun unknownRootSectionsSurviveDecodeAndReencode() {
        val payload = "{\"future\":[1,2,3]}".toByteArray()
        val imported = KotatsuBackupImport(
            backup = FolioBackup(),
            summary = KotatsuImportSummary(0, emptyList(), emptyList()),
            opaqueSections = mapOf("future_section" to payload),
        )
        val codec = KotatsuBackupCodec(clock = { 0 })

        val restored = codec.decode(codec.encode(imported))
        val reencoded = codec.encode(restored)

        assertEquals(payload.decodeToString(), readEntry(reencoded, "future_section"))
    }

    @Test
    fun metadataOnlyKotatsuIndexIsAccepted() {
        val codec = KotatsuBackupCodec(clock = { 123 })

        val restored = codec.decode(codec.encode(FolioBackup()))

        assertTrue(restored.backup.media.isEmpty())
        assertTrue(restored.summary.entriesNeedingChapterRefresh.isEmpty())
    }

    @Test
    fun mangaIdMatchesKotatsuParserLongHashKnownVector() {
        val codec = KotatsuBackupCodec()

        assertEquals(-8_073_881_065_318_492_066L, codec.exportMangaId("MangaDex", "manga/東京"))
    }

    @Test
    fun sourceResolutionChecksCuratedThenOfflineThenOptionalLookup() {
        val backup = FolioBackup(
            media = listOf(BackupMedia(MangaItem(1, 5, "series/one", "One", favorite = true))),
            sources = listOf(BackupSource(5, "MangaDex")),
        )
        val codec = KotatsuBackupCodec(
            curatedSourceIds = mapOf("mangadex" to 10L),
            offlineSources = listOf(BackupSource(11, "Other source")),
            clock = { 0 },
        )
        val bytes = codec.encode(backup)

        assertEquals(10L, codec.decode(bytes) { 12L }.backup.media.single().item.sourceId)
        assertEquals(
            11L,
            KotatsuBackupCodec(offlineSources = listOf(BackupSource(11, "MangaDex"))).decode(bytes) { 12L }
                .backup.media.single().item.sourceId,
        )
        assertEquals(12L, KotatsuBackupCodec().decode(bytes) { 12L }.backup.media.single().item.sourceId)
    }

    private fun readEntry(bytes: ByteArray, name: String): String {
        var contents: String? = null
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (contents == null) {
                val entry = zip.nextEntry ?: break
                if (entry.name == name) contents = zip.readBytes().decodeToString()
                else zip.closeEntry()
            }
        }
        return requireNotNull(contents) { "Missing ZIP entry: $name" }
    }
}
