package com.folio.core.backup

import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.Category
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.ReadingHistory
import com.folio.core.domain.model.TrackingRecord
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupProtocolTest {
    private val mapper = BackupProtoMapperImpl()

    @Test
    fun folioMangaRoundTripsThroughMihonAndAcceptsUnknownRootFields() {
        val manga = MangaItem(
            id = 1,
            sourceId = 42,
            url = "series/one",
            title = "One",
            favorite = true,
            notes = "Keep this note",
            memoJson = "",
            favoriteModifiedAt = 200,
            lastModifiedAt = 300,
            excludedScanlators = setOf("group-a"),
        )
        val chapter = ChapterItem(
            id = 2,
            mediaId = 1,
            url = "chapter/one",
            name = "Chapter 1",
            read = true,
            bookmark = true,
            lastPageRead = 12,
        )
        val backup = FolioBackup(
            media = listOf(
                BackupMedia(
                    manga,
                    chapters = listOf(chapter),
                    categoryIds = setOf(8),
                    history = listOf(ReadingHistory(1, 2, 500, 600, MediaType.MANGA)),
                    tracking = listOf(
                        TrackingRecord(1, 2, 1, "https://tracker.example/one", "One", 3f, 12, 8f, 1, 100, 0),
                    ),
                ),
            ),
            categories = listOf(Category(8, "Reading", 2, 3)),
            brokenSources = listOf(byteArrayOf(4, 5, 6)),
        )
        val bytes = encodeRoot(backup, ExportTargetProfile.MIHON) + byteArrayOf(0xFA.toByte(), 0x3E, 0x03, 0x01, 0x02, 0x03)

        val restored = mapper.read(ByteArrayInputStream(bytes), BackupWireKind.MIHON)
        val record = restored.media.single()

        assertTrue(record.item.favorite)
        assertEquals("Keep this note", record.item.notes)
        assertEquals("{}", record.item.memoJson)
        assertEquals(setOf("group-a"), record.item.excludedScanlators)
        assertEquals(Category(8, "Reading", 2, 3), restored.categories.single())
        assertTrue(record.chapters.single().read)
        assertTrue(record.chapters.single().bookmark)
        assertEquals(12, record.chapters.single().lastPageRead)
        assertEquals(500L, record.history.single().lastReadEpochMs)
        assertEquals(600L, record.history.single().readDurationMs)
        assertArrayEquals(byteArrayOf(4, 5, 6), restored.brokenSources.single())
        assertEquals(record.item.id, record.tracking.single().mediaId)
    }

    @Test
    fun modernAniyomiAnimeRenumbersToAnikkuAndSeparatesField106() {
        val anime = AnimeItem(
            id = 10,
            sourceId = 20,
            url = "anime/one",
            title = "Anime one",
            parentId = 7,
            backgroundUrl = "https://example.org/background.jpg",
            seasonFlags = 4,
            seasonNumber = 2f,
        )
        val backup = FolioBackup(
            media = listOf(
                BackupMedia(
                    anime,
                    episodes = listOf(EpisodeItem(11, 10, "episode/one", "Episode 1", seen = true, lastSecondSeen = 55)),
                    categoryIds = setOf(12),
                    parentId = 7,
                ),
            ),
            animeCategories = listOf(Category(12, "Watching")),
            animeExtensionStores = listOf(BackupExtensionStore("https://anime.example/repo", "Anime repo", "ANIME_ANIYOMI")),
            extensionStores = listOf(BackupExtensionStore("https://manga.example/repo", "Manga repo")),
            extensions = listOf(BackupExtension("org.example.extension", byteArrayOf(9, 8, 7))),
            customButtons = listOf(BackupCustomButton("Action", "return true", 1)),
        )
        val modernMessages = mapper.messages(backup, ExportTargetProfile.ANIYOMI_ANIMETAIL).toList()
        val modern = mapper.read(ByteArrayInputStream(encodeMessages(modernMessages)))
        val legacyMessages = mapper.messages(modern, ExportTargetProfile.ANIKKU).toList()
        val legacy = mapper.read(ByteArrayInputStream(encodeMessages(legacyMessages)), BackupWireKind.ANIKKU)

        assertTrue(modernMessages.any { it.rootFieldNumber == 500 && it.wireType == 0 })
        assertTrue(modernMessages.any { it.rootFieldNumber == 501 })
        assertTrue(modernMessages.any { it.rootFieldNumber == 504 })
        assertFalse(modernMessages.any { it.rootFieldNumber == 106 && it.payload.contentEquals(byteArrayOf(9, 8, 7)) })
        assertEquals("https://manga.example/repo", modern.extensionStores.single().url)
        assertTrue(legacyMessages.any { it.rootFieldNumber == 3 })
        assertTrue(legacyMessages.any { it.rootFieldNumber == 106 })
        assertTrue(legacyMessages.any { it.rootFieldNumber == 109 })
        assertTrue(legacy.isLegacyAnimeFormat)
        assertTrue(legacy.extensionStores.isEmpty())
        assertEquals("org.example.extension", legacy.extensions.single().packageName)
        assertEquals("https://anime.example/repo", legacy.animeExtensionStores.single().url)
        assertEquals("Action", legacy.customButtons.single().name)
        val restoredAnime = legacy.media.single().item as AnimeItem
        assertEquals(7L, restoredAnime.parentId)
        assertEquals("https://example.org/background.jpg", restoredAnime.backgroundUrl)
        assertTrue(legacy.media.single().episodes.single().seen)
        assertEquals(55L, legacy.media.single().episodes.single().lastSecondSeen)
    }

    @Test
    fun mihonAndLegacyField106PayloadsUseTheirDeclaredLayout() {
        val modern = FolioBackup(
            extensionStores = listOf(BackupExtensionStore("https://repo.example", "Manga repo")),
        )
        val modernRead = mapper.read(
            ByteArrayInputStream(encodeRoot(modern, ExportTargetProfile.MIHON)),
            BackupWireKind.MIHON,
        )
        assertEquals("https://repo.example", modernRead.extensionStores.single().url)
        assertTrue(modernRead.extensions.isEmpty())

        val legacy = FolioBackup(
            media = listOf(BackupMedia(AnimeItem(1, 2, "a", "Anime"))),
            extensions = listOf(BackupExtension("org.example.extension", byteArrayOf(1, 2))),
        )
        val legacyRead = mapper.read(
            ByteArrayInputStream(encodeRoot(legacy, ExportTargetProfile.ANIKKU)),
            BackupWireKind.ANIKKU,
        )
        assertTrue(legacyRead.extensionStores.isEmpty())
        assertEquals("org.example.extension", legacyRead.extensions.single().packageName)
    }

    @Test
    fun readerAcceptsGzipAndNonLengthDelimitedUnknownRootFields() {
        val raw = encodeRoot(FolioBackup(), ExportTargetProfile.MIHON) + byteArrayOf(0x80.toByte(), 0x06, 0x01)
        val compressed = ByteArrayOutputStream().also { output ->
            GZIPOutputStream(output).use { it.write(raw) }
        }.toByteArray()

        assertTrue(mapper.read(ByteArrayInputStream(compressed)).media.isEmpty())
    }

    private fun encodeRoot(backup: FolioBackup, target: ExportTargetProfile): ByteArray =
        encodeMessages(mapper.messages(backup, target).toList())

    private fun encodeMessages(messages: List<BackupProtoMessage>): ByteArray = ByteArrayOutputStream().also { output ->
        messages.forEach { message ->
            output.writeVarint((message.rootFieldNumber.toLong() shl 3) or message.wireType.toLong())
            if (message.wireType == 2) output.writeVarint(message.payload.size.toLong())
            output.write(message.payload)
        }
    }.toByteArray()

    private fun ByteArrayOutputStream.writeVarint(value: Long) {
        var remaining = value
        while (remaining >= 0x80) {
            write(((remaining and 0x7f) or 0x80).toInt())
            remaining = remaining ushr 7
        }
        write(remaining.toInt())
    }
}
