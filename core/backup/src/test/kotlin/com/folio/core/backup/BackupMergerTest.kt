package com.folio.core.backup

import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.Category
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.ReadingHistory
import com.folio.core.domain.model.TrackingRecord
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMergerTest {
    @Test
    fun preservesPriorityWireMetadataWhenMergingDuplicateMediaAndChapters() {
        val primaryMetadata = BackupMihonMediaWireMetadata(altTitles = listOf("Priority alt"), language = "ja")
        val laterMetadata = BackupMihonMediaWireMetadata(altTitles = listOf("Later alt"), language = "en")
        val primaryChapterMetadata = BackupChapterWireMetadata(volume = "2", number = "2.5", language = "ja")
        val laterChapterMetadata = BackupChapterWireMetadata(volume = "9", number = "9", language = "en")
        val merged = BackupMerger().merge(
            FolioBackup(
                media = listOf(
                    BackupMedia(
                        MangaItem(1, 7, "manga/extended", "Manga"),
                        chapters = listOf(ChapterItem(11, 1, "chapter/1", "Chapter")),
                        mangaWireMetadata = primaryMetadata,
                        chapterWireMetadata = mapOf(11L to primaryChapterMetadata),
                    ),
                ),
            ),
            FolioBackup(
                media = listOf(
                    BackupMedia(
                        MangaItem(21, 7, "manga/extended", "Manga"),
                        chapters = listOf(ChapterItem(111, 21, "chapter/1", "Chapter")),
                        mangaWireMetadata = laterMetadata,
                        chapterWireMetadata = mapOf(111L to laterChapterMetadata),
                    ),
                ),
            ),
        ).media.single()

        assertEquals(primaryMetadata, merged.mangaWireMetadata)
        assertEquals(primaryChapterMetadata, merged.chapterWireMetadata.values.single())
    }

    @Test
    fun mergesChapterProgressPriorityMetadataAndHistoryDuration() {
        val first = BackupMedia(
            item = MangaItem(1, 7, "manga/a", "Priority title", genres = listOf("Action"), dateAdded = 500),
            chapters = listOf(ChapterItem(11, 1, "chapter/1", "Chapter one", lastPageRead = 5)),
            history = listOf(ReadingHistory(1, 11, 100, 3, MediaType.MANGA)),
        )
        val second = BackupMedia(
            item = MangaItem(
                21, 7, "manga/a", "Later title", artist = "Artist", genres = listOf("Action", "Drama"), dateAdded = 100,
            ),
            chapters = listOf(
                ChapterItem(111, 21, "chapter/1", "Chapter one", read = true, bookmark = true, lastPageRead = 22),
            ),
            history = listOf(ReadingHistory(21, 111, 200, 7, MediaType.MANGA)),
        )

        val result = BackupMerger().merge(FolioBackup(media = listOf(first)), FolioBackup(media = listOf(second)))
        val media = result.media.single()
        val chapter = media.chapters.single()

        assertEquals("Priority title", media.item.title)
        assertEquals("Artist", media.item.artist)
        assertEquals(listOf("Action", "Drama"), media.item.genres)
        assertEquals(100L, media.item.dateAdded)
        assertTrue(chapter.read)
        assertTrue(chapter.bookmark)
        assertEquals(22, chapter.lastPageRead)
        assertEquals(media.item.id, chapter.mediaId)
        assertEquals(1, media.history.size)
        assertEquals(chapter.id, media.history.single().chapterOrEpisodeId)
        assertEquals(10L, media.history.single().readDurationMs)
        assertEquals(200L, media.history.single().lastReadEpochMs)
    }

    @Test
    fun mergesEpisodePlaybackFlagsCategoriesAndNormalizedSourceIds() {
        val firstItem = AnimeItem(
            2, 8, "anime/a", "Anime", dateAdded = 300,
            seasonFlags = 2, seasonNumber = 1f, seasonSourceOrder = 11, fetchType = 2,
        )
        val secondItem = AnimeItem(32, 9, "anime/a", "Different title", dateAdded = 100)
        val first = BackupMedia(
            item = firstItem,
            episodes = listOf(EpisodeItem(12, 2, "episode/1", "Episode 1", lastSecondSeen = 15, totalSeconds = 100)),
            categoryIds = setOf(40),
        )
        val second = BackupMedia(
            item = secondItem,
            episodes = listOf(
                EpisodeItem(
                    112, 32, "episode/1", "Episode 1", read = true, bookmark = true,
                    lastSecondSeen = 80, totalSeconds = 120, seen = true, fillermark = true,
                ),
            ),
            categoryIds = setOf(1),
        )
        val merger = BackupMerger { id -> if (id == 8L || id == 9L) 42L else id }

        val result = merger.merge(
            FolioBackup(
                media = listOf(
                    first.copy(
                        backgroundUrl = "https://one/bg.jpg", seasonFlags = 0, seasonNumber = 0f,
                        seasonSourceOrder = 0, fetchType = 0,
                    ),
                ),
                animeCategories = listOf(Category(40, "Watching", 3)),
                animeSources = listOf(BackupSource(8, "Kotatsu source")),
                animeExtensionStores = listOf(BackupExtensionStore("https://anime-repo", "Anime repo")),
            ),
            FolioBackup(
                media = listOf(
                    second.copy(
                        backgroundUrl = "https://two/bg.jpg", seasonFlags = 4, seasonNumber = 2f,
                        seasonSourceOrder = 12, fetchType = 3,
                    ),
                ),
                animeCategories = listOf(Category(1, "watching", 0)),
                animeSources = listOf(BackupSource(9, "Mihon source")),
                animeExtensionStores = listOf(
                    BackupExtensionStore(
                        "https://anime-repo",
                        "Renamed repo",
                        shortName = "anime",
                        website = "https://website.example",
                        signingKeyFingerprint = "fingerprint",
                    ),
                ),
                isLegacyAnimeFormat = true,
            ),
        )
        val merged = result.media.single()
        val episode = merged.episodes.single()

        assertEquals(42L, merged.item.sourceId)
        assertEquals(100L, merged.item.dateAdded)
        assertTrue(result.categories.isEmpty())
        assertEquals(1, result.animeCategories.size)
        assertEquals(0L, result.animeCategories.single().id)
        assertEquals(0, result.animeCategories.single().order)
        assertEquals(setOf(0L), merged.categoryIds)
        assertTrue(result.sources.isEmpty())
        assertEquals(42L, result.animeSources.single().id)
        assertEquals("Kotatsu source", result.animeSources.single().name)
        assertEquals(
            listOf(
                BackupExtensionStore(
                    "https://anime-repo",
                    "Anime repo",
                    shortName = "anime",
                    website = "https://website.example",
                    signingKeyFingerprint = "fingerprint",
                ),
            ),
            result.animeExtensionStores,
        )
        assertTrue(result.isLegacyAnimeFormat)
        val anime = merged.item as AnimeItem
        assertEquals("https://one/bg.jpg", anime.backgroundUrl)
        assertEquals(2, anime.seasonFlags)
        assertEquals(1f, anime.seasonNumber, 0f)
        assertEquals(11L, anime.seasonSourceOrder)
        assertEquals(2, anime.fetchType)
        assertEquals(anime.backgroundUrl, merged.backgroundUrl)
        assertTrue(episode.read)
        assertTrue(episode.seen)
        assertTrue(episode.bookmark)
        assertTrue(episode.fillermark)
        assertEquals(80L, episode.lastSecondSeen)
        assertEquals(120L, episode.totalSeconds)
    }

    @Test
    fun keepsFirstPreferenceAndUnionsListsByPriority() {
        val result = BackupMerger().merge(
            FolioBackup(
                preferences = listOf(BackupPreference("theme", "dark")),
                savedSearches = listOf(BackupSavedSearch("Action"), BackupSavedSearch("Drama")),
                feeds = listOf(BackupFeed(source = 3, savedSearch = BackupSavedSearch("feed-a"))),
                customButtons = listOf(BackupCustomButton("button", "a", 1)),
                extensions = listOf(BackupExtension("org.example.extension")),
            ),
            FolioBackup(
                preferences = listOf(BackupPreference("theme", "light"), BackupPreference("reader", "rtl")),
                savedSearches = listOf(BackupSavedSearch("Drama"), BackupSavedSearch("Comedy")),
                feeds = listOf(BackupFeed(source = 4, global = false, savedSearch = BackupSavedSearch("feed-b"))),
                customButtons = listOf(BackupCustomButton("button", "a", 1), BackupCustomButton("other", "b", 2)),
                extensions = listOf(
                    BackupExtension("org.example.extension", byteArrayOf(1, 2, 3)),
                    BackupExtension("org.example.other"),
                ),
            ),
        )

        assertEquals(listOf(BackupPreference("theme", "dark"), BackupPreference("reader", "rtl")), result.preferences)
        assertEquals(
            listOf(BackupSavedSearch("Action"), BackupSavedSearch("Drama"), BackupSavedSearch("Comedy")),
            result.savedSearches,
        )
        assertEquals(
            listOf(
                BackupFeed(source = 3, savedSearch = BackupSavedSearch("feed-a")),
                BackupFeed(source = 4, global = false, savedSearch = BackupSavedSearch("feed-b")),
            ),
            result.feeds,
        )
        assertEquals(
            listOf(BackupCustomButton("button", "a", 1), BackupCustomButton("other", "b", 2)),
            result.customButtons,
        )
        assertEquals(
            listOf("org.example.extension", "org.example.other"),
            result.extensions.map(BackupExtension::packageName),
        )
        assertArrayEquals(byteArrayOf(1, 2, 3), result.extensions.first().apk!!)
        assertTrue(result.media.isEmpty())
    }

    @Test
    fun categoryIdsStayUniqueAcrossMangaAndAnimeNamespaces() {
        val result = BackupMerger().merge(
            FolioBackup(
                media = listOf(
                    BackupMedia(MangaItem(1, 2, "manga/one", "Manga"), categoryIds = setOf(0)),
                    BackupMedia(AnimeItem(2, 3, "anime/one", "Anime"), categoryIds = setOf(0)),
                ),
                categories = listOf(Category(0, "Reading")),
                animeCategories = listOf(Category(0, "Watching")),
            ),
        )

        assertEquals(listOf(0L), result.categories.map(Category::id))
        assertEquals(listOf(1L), result.animeCategories.map(Category::id))
        assertEquals(setOf(0L), result.media[0].categoryIds)
        assertEquals(setOf(1L), result.media[1].categoryIds)
    }

    @Test
    fun repeatedMergeIsIdempotentForReadDurationBrokenSourcesAndRespectsLatestFavoriteAndTracking() {
        val original = FolioBackup(
            media = listOf(
                BackupMedia(
                    item = MangaItem(1, 2, "manga/one", "Title", favorite = true, favoriteModifiedAt = 100L),
                    history = listOf(ReadingHistory(1, 10, lastReadEpochMs = 500L, readDurationMs = 1_200L, mediaType = MediaType.MANGA)),
                    tracking = listOf(TrackingRecord(1, 100, 1, "https://track", "Title", lastProgress = 2f, totalUnits = 10, score = 7f, status = 1, startedDate = 0L, finishedDate = 0L)),
                ),
            ),
            brokenSources = listOf(byteArrayOf(1, 2, 3)),
        )
        val updated = FolioBackup(
            media = listOf(
                BackupMedia(
                    item = MangaItem(1, 2, "manga/one", "Title", favorite = false, favoriteModifiedAt = 200L),
                    history = listOf(ReadingHistory(1, 10, lastReadEpochMs = 600L, readDurationMs = 1_500L, mediaType = MediaType.MANGA)),
                    tracking = listOf(TrackingRecord(1, 100, 1, "https://track", "Title", lastProgress = 5f, totalUnits = 10, score = 9f, status = 2, startedDate = 0L, finishedDate = 0L)),
                ),
            ),
            brokenSources = listOf(byteArrayOf(1, 2, 3), byteArrayOf(4, 5)),
        )

        val once = BackupMerger().merge(original, updated)
        val twice = BackupMerger().merge(once, updated)

        assertFalse(once.media.single().item.favorite)
        assertEquals(2_700L, once.media.single().history.single().readDurationMs)
        assertEquals(2_700L, twice.media.single().history.single().readDurationMs)
        assertEquals(9f, twice.media.single().tracking.single().score, 0f)
        assertEquals(2, twice.media.single().tracking.single().status)
        assertEquals(2, twice.brokenSources.size)
    }
}
