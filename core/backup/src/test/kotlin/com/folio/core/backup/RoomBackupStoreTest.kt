package com.folio.core.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.folio.core.database.FolioDatabase
import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.Category
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.ReadingHistory
import com.folio.core.domain.model.TrackingRecord
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomBackupStoreTest {
    @Test
    fun restorePersistsMediaChildrenAssignmentsTrackingHistoryAndAnimeMetadata() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FolioDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val manga = MangaItem(
                id = 100,
                sourceId = 10,
                url = "local/manga",
                title = "Manga",
            )
            val anime = AnimeItem(
                id = 200,
                sourceId = 20,
                url = "local/anime",
                title = "Anime",
                backgroundUrl = "https://backup.example/background.jpg",
                seasonFlags = 7,
                seasonNumber = 2.5f,
                seasonSourceOrder = 12,
                fetchType = 3,
                parentId = 100,
            )
            val backup = FolioBackup(
                media = listOf(
                    BackupMedia(
                        item = manga,
                        chapters = listOf(
                            ChapterItem(
                                id = 101,
                                mediaId = manga.id,
                                url = "chapter/one",
                                name = "Chapter 1",
                                read = true,
                                bookmark = true,
                                lastPageRead = 18,
                            ),
                        ),
                        categoryIds = setOf(301),
                    ),
                    BackupMedia(
                        item = anime.copy(backgroundUrl = "https://stale.example/background.jpg"),
                        episodes = listOf(
                            EpisodeItem(
                                id = 201,
                                mediaId = anime.id,
                                url = "episode/one",
                                name = "Episode 1",
                                seen = true,
                                lastSecondSeen = 700,
                                totalSeconds = 1_200,
                                fillermark = true,
                            ),
                        ),
                        categoryIds = setOf(301),
                        tracking = listOf(
                            TrackingRecord(
                                syncId = 5,
                                libraryId = 6,
                                mediaId = anime.id,
                                trackingUrl = "https://tracking.example/anime/one",
                                title = "Anime",
                                lastProgress = 1f,
                                totalUnits = 12,
                                score = 8f,
                                status = 2,
                                startedDate = 100,
                                finishedDate = 0,
                            ),
                        ),
                        history = listOf(
                            ReadingHistory(
                                mediaId = anime.id,
                                chapterOrEpisodeId = 201,
                                lastReadEpochMs = 2_000,
                                readDurationMs = 900,
                                mediaType = MediaType.ANIME,
                            ),
                        ),
                        backgroundUrl = "https://backup.example/background.jpg",
                        seasonFlags = 7,
                        seasonNumber = 2.5f,
                        seasonSourceOrder = 12,
                        fetchType = 3,
                        parentId = manga.id,
                    ),
                ),
                categories = listOf(Category(301, "Manga library")),
                animeCategories = listOf(Category(301, "Anime library")),
            )

            val progress = RoomBackupStore(database).restore(backup).toList()

            assertEquals(1, progress.size)
            assertEquals(RestoreProgress(4, 4, "Restore complete"), progress.single())
            assertEquals(2, database.mediaDao().all().size)
            assertEquals(1, database.chapterDao().all().size)
            assertEquals(1, database.episodeDao().all().size)
            assertEquals(2, database.categoryDao().all().size)
            assertEquals(2, database.categoryDao().allAssignments().size)
            assertEquals(1, database.trackingDao().all().size)
            assertEquals(1, database.historyDao().all().size)

            val restoredChapter = database.chapterDao().get(101)
            assertEquals("Chapter 1", restoredChapter?.name)
            assertEquals(true, restoredChapter?.read)
            assertEquals(true, restoredChapter?.bookmark)
            assertEquals(18, restoredChapter?.lastPageRead)
            val restoredEpisode = database.episodeDao().get(201)
            assertEquals("Episode 1", restoredEpisode?.name)
            assertEquals(true, restoredEpisode?.seen)
            assertEquals(true, restoredEpisode?.fillermark)
            assertEquals(700L, restoredEpisode?.lastSecondSeen)
            assertEquals(1_200L, restoredEpisode?.totalSeconds)
            val restoredTracking = database.trackingDao().all().single()
            assertEquals(200L, restoredTracking.mediaId)
            assertEquals(1f, restoredTracking.lastProgress, 0f)
            val restoredHistory = database.historyDao().all().single()
            assertEquals(201L, restoredHistory.chapterOrEpisodeId)
            assertEquals(900L, restoredHistory.readDurationMs)

            val categoryIdsByName = database.categoryDao().all().associate { it.name to it.id }
            val mangaCategoryId = categoryIdsByName.getValue("Manga library")
            val animeCategoryId = categoryIdsByName.getValue("Anime library")
            assertEquals(301L, mangaCategoryId)
            assertNotEquals(mangaCategoryId, animeCategoryId)
            val assignments = database.categoryDao().allAssignments().associate { it.mediaId to it.categoryId }
            assertEquals(mangaCategoryId, assignments[100])
            assertEquals(animeCategoryId, assignments[200])
            assertEquals(MediaType.MANGA, database.chapterDao().get(101)?.mediaType)
            assertEquals(MediaType.ANIME, database.episodeDao().get(201)?.mediaType)

            val storedAnime = database.mediaDao().get(200)
            assertNotNull(storedAnime)
            assertEquals("https://backup.example/background.jpg", storedAnime?.backgroundUrl)
            assertEquals(7, storedAnime?.seasonFlags)
            assertEquals(2.5f, storedAnime?.seasonNumber ?: 0f, 0f)
            assertEquals(12L, storedAnime?.seasonSourceOrder)
            assertEquals(3, storedAnime?.fetchType)
            assertEquals(100L, storedAnime?.parentId)

            val exported = RoomBackupStore(database).snapshot()
            assertEquals(listOf("Manga library"), exported.categories.map(Category::name))
            assertEquals(listOf("Anime library"), exported.animeCategories.map(Category::name))
            assertEquals(setOf(mangaCategoryId), exported.media.single { it.item.id == 100L }.categoryIds)
            assertEquals(setOf(animeCategoryId), exported.media.single { it.item.id == 200L }.categoryIds)
        } finally {
            database.close()
        }
    }
}
