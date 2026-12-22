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
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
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

    @Test
    fun preservesSavedSearchQueriesFiltersAndFeedSourceAcrossReadAndWrite() {
        val backup = FolioBackup(
            savedSearches = listOf(BackupSavedSearch("Recent", "title:book", "sort:latest", 42)),
            feeds = listOf(
                BackupFeed(
                    source = 42,
                    global = false,
                    savedSearch = BackupSavedSearch("Updates", "status:ongoing", "unread:true", 42),
                ),
            ),
        )

        val restored = mapper.read(
            ByteArrayInputStream(encodeMessages(mapper.messages(backup, ExportTargetProfile.KOMIKKU).toList())),
            BackupWireKind.MIHON,
        )

        assertEquals(backup.savedSearches, restored.savedSearches)
        assertEquals(backup.feeds, restored.feeds)
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun preservesMihonMangaAndChapterExtendedTagsAcrossReadAndWrite() {
        val externalLink = byteArrayOf(0x0a, 0x04, 't'.code.toByte(), 'e'.code.toByte(), 's'.code.toByte(), 't'.code.toByte())
        val extraInfo = byteArrayOf(0x0a, 0x03, 'x'.code.toByte(), 't'.code.toByte(), 'r'.code.toByte())
        val mangaWire = TachibkMangaWire(
            source = 42,
            url = "series/extended",
            title = "Extended",
            chapters = listOf(
                TachibkChapterWire(
                    url = "chapter/extended",
                    name = "Chapter extended",
                    lastPageRead = 12,
                    volume = "3",
                    number = "3.5",
                    scanlators = listOf("Team A", "Team B"),
                    language = "en",
                    contentAccess = 2,
                    note = "chapter note",
                    unlockAt = 1234,
                    thumbnailUrl = "https://example.org/chapter.jpg",
                    thumbnailAspectRatio = 1.42,
                    views = 450,
                    likes = 29,
                    hasMusic = true,
                ),
            ),
            altTitles = listOf("Alt one", "Alt two"),
            banner = "https://example.org/banner.jpg",
            language = "ja",
            contentRating = 2,
            score = 85,
            readingMode = 4,
            votes = 67,
            originalLanguage = "ja",
            externalLinks = listOf(externalLink),
            trackers = listOf(TachibkStringPairWire("tracker", "12345")),
            views = 1000,
            likes = 200,
            followers = 300,
            extraInfo = listOf(extraInfo),
        )
        val incoming = encodeMessages(
            listOf(
                BackupProtoMessage(
                    rootFieldNumber = 1,
                    payload = ProtoBuf.encodeToByteArray(TachibkMangaWire.serializer(), mangaWire),
                ),
            ),
        )

        val restored = mapper.read(ByteArrayInputStream(incoming), BackupWireKind.MIHON)
        val exported = mapper.messages(restored, ExportTargetProfile.MIHON)
            .single { it.rootFieldNumber == 1 }
            .let { ProtoBuf.decodeFromByteArray(TachibkMangaWire.serializer(), it.payload) }
        val exportedChapter = exported.chapters.single()

        assertEquals(mangaWire.altTitles, exported.altTitles)
        assertEquals(mangaWire.banner, exported.banner)
        assertEquals(mangaWire.language, exported.language)
        assertEquals(mangaWire.contentRating, exported.contentRating)
        assertEquals(mangaWire.score, exported.score)
        assertEquals(mangaWire.readingMode, exported.readingMode)
        assertEquals(mangaWire.votes, exported.votes)
        assertEquals(mangaWire.originalLanguage, exported.originalLanguage)
        assertArrayEquals(externalLink, exported.externalLinks.single())
        assertEquals(mangaWire.trackers, exported.trackers)
        assertEquals(mangaWire.views, exported.views)
        assertEquals(mangaWire.likes, exported.likes)
        assertEquals(mangaWire.followers, exported.followers)
        assertArrayEquals(extraInfo, exported.extraInfo.single())
        assertEquals(mangaWire.chapters.single().volume, exportedChapter.volume)
        assertEquals(mangaWire.chapters.single().number, exportedChapter.number)
        assertEquals(mangaWire.chapters.single().scanlators, exportedChapter.scanlators)
        assertEquals(mangaWire.chapters.single().language, exportedChapter.language)
        assertEquals(mangaWire.chapters.single().contentAccess, exportedChapter.contentAccess)
        assertEquals(mangaWire.chapters.single().note, exportedChapter.note)
        assertEquals(mangaWire.chapters.single().unlockAt, exportedChapter.unlockAt)
        assertEquals(mangaWire.chapters.single().thumbnailUrl, exportedChapter.thumbnailUrl)
        assertEquals(mangaWire.chapters.single().thumbnailAspectRatio, exportedChapter.thumbnailAspectRatio, 0.0)
        assertEquals(mangaWire.chapters.single().views, exportedChapter.views)
        assertEquals(mangaWire.chapters.single().likes, exportedChapter.likes)
        assertEquals(mangaWire.chapters.single().hasMusic, exportedChapter.hasMusic)
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun preservesAniyomiAnimeExtendedTagsAcrossReadAndWrite() {
        val externalLink = byteArrayOf(0x0a, 0x04, 'a'.code.toByte(), 'n'.code.toByte(), 'i'.code.toByte(), 'm'.code.toByte())
        val extraInfo = byteArrayOf(0x0a, 0x03, 's'.code.toByte(), 'e'.code.toByte(), 'a'.code.toByte())
        val animeWire = TachibkAnimeWire(
            source = 42,
            url = "anime/extended",
            title = "Extended anime",
            id = 701,
            altTitles = listOf("Alternative anime"),
            banner = "https://example.org/anime-banner.jpg",
            language = "ja",
            contentRating = 1,
            score = 91,
            readingMode = 3,
            votes = 47,
            originalLanguage = "ja",
            externalLinks = listOf(externalLink),
            trackers = listOf(TachibkStringPairWire("tracker", "anime-id")),
            views = 700,
            likes = 80,
            followers = 90,
            extraInfo = listOf(extraInfo),
        )
        val incoming = encodeMessages(
            listOf(
                BackupProtoMessage(rootFieldNumber = 500, payload = byteArrayOf(0), wireType = 0),
                BackupProtoMessage(
                    rootFieldNumber = 501,
                    payload = ProtoBuf.encodeToByteArray(TachibkAnimeWire.serializer(), animeWire),
                ),
            ),
        )

        val restored = mapper.read(ByteArrayInputStream(incoming))
        val exported = mapper.messages(restored, ExportTargetProfile.ANIYOMI_ANIMETAIL)
            .single { it.rootFieldNumber == 501 }
            .let { ProtoBuf.decodeFromByteArray(TachibkAnimeWire.serializer(), it.payload) }

        assertEquals(animeWire.id, exported.id)
        assertEquals(animeWire.altTitles, exported.altTitles)
        assertEquals(animeWire.banner, exported.banner)
        assertEquals(animeWire.language, exported.language)
        assertEquals(animeWire.contentRating, exported.contentRating)
        assertEquals(animeWire.score, exported.score)
        assertEquals(animeWire.readingMode, exported.readingMode)
        assertEquals(animeWire.votes, exported.votes)
        assertEquals(animeWire.originalLanguage, exported.originalLanguage)
        assertArrayEquals(externalLink, exported.externalLinks.single())
        assertEquals(animeWire.trackers, exported.trackers)
        assertEquals(animeWire.views, exported.views)
        assertEquals(animeWire.likes, exported.likes)
        assertEquals(animeWire.followers, exported.followers)
        assertArrayEquals(extraInfo, exported.extraInfo.single())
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
