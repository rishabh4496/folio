package com.folio.core.database

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import android.content.Context
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.usecase.sanitizeFtsQuery
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FolioDatabaseTest {
    @get:org.junit.Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FolioDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    private lateinit var database: FolioDatabase

    @Before
    fun openDatabase() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            FolioDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun schemaVersionAndExpectedTablesAreExported() = runBlocking {
        assertTrue(File("schemas/com.folio.core.database.FolioDatabase/3.json").isFile)
        val version = database.openHelper.readableDatabase.query("PRAGMA user_version").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
        assertEquals(3, version)
        val tables = database.openHelper.readableDatabase.query(
            "SELECT name FROM sqlite_master WHERE type = 'table'",
        ).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        assertTrue(tables.containsAll(setOf("media", "media_fts", "chapters", "episodes", "categories", "media_category_cross_ref", "reading_history", "tracking_records", "extension_repos", "source_visual_presets", "global_tag_blacklist")))
    }

    @Test
    fun mediaChapterEpisodeCrudPagingSearchAndCascade() = runBlocking {
        val media = MangaEntity(1, MediaType.MANGA, 9_223_372_036_854_000_000L, "manga/one", "One Piece", "Eiichiro", "Oda", "Pirates", listOf("Action", "Adventure"), 1, null, true, 100, 101, 102, 0, 0, 0, true, null, null, 0, null, emptySet())
        val anime = media.copy(id = 2, mediaType = MediaType.ANIME, sourceId = 9_223_372_036_854_000_001L, url = "anime/one", title = "One Piece Anime")
        database.mediaDao().insert(media)
        database.mediaDao().insert(anime)
        database.chapterDao().upsert(ChapterEntity(11, 1, MediaType.MANGA, "ch/1", "Chapter 1", "Scan", false, false, 0, 1, 2, 1f, 1, 2, null))
        database.episodeDao().upsert(EpisodeEntity(21, 2, MediaType.ANIME, "ep/1", "Episode 1", null, false, false, 0, 1, 2, 1f, 1, 2, null, false, 0, 24 * 60 * 60L, false, "Pilot", null, null))

        val page = database.mediaDao().pagingLibrary().load(PagingSource.LoadParams.Refresh(null, 10, false))
        assertEquals(2, (page as PagingSource.LoadResult.Page).data.size)
        val matching = database.mediaDao().search(sanitizeFtsQuery("one piece")!!)
            .load(PagingSource.LoadParams.Refresh(null, 10, false)) as PagingSource.LoadResult.Page
        assertEquals(2, matching.data.size)
        assertNotNull(database.chapterDao().get(11))
        assertNotNull(database.episodeDao().get(21))

        database.mediaDao().delete(1)
        database.mediaDao().delete(2)
        assertNull(database.chapterDao().get(11))
        assertNull(database.episodeDao().get(21))
    }

    @Test
    fun globalUnreadFeedsAndRecentHistorySupportUpdatesAndResume() = runBlocking {
        val manga = MediaEntity(41, MediaType.MANGA, 51, "manga/updates", "Updates", null, null, null, emptyList(), 0, null, true, 0, 0, 0, 0, 0, 0, true, null, null, 0, null, emptySet())
        val anime = manga.copy(id = 42, mediaType = MediaType.ANIME, sourceId = 52, url = "anime/updates")
        database.mediaDao().insert(manga)
        database.mediaDao().insert(anime)
        database.chapterDao().upsert(ChapterEntity(410, 41, MediaType.MANGA, "ch/unread", "Unread chapter", null, false, false, 0, 1, 2, 1f, 1, 0, null))
        database.chapterDao().upsert(ChapterEntity(411, 41, MediaType.MANGA, "ch/read", "Read chapter", null, true, false, 0, 1, 2, 2f, 2, 0, null))
        database.episodeDao().upsert(EpisodeEntity(420, 42, MediaType.ANIME, "ep/unseen", "Unseen episode", null, false, false, 0, 3, 4, 1f, 1, 0, null, false, 0, 100, false, null, null, null))

        val unread = database.chapterDao().pagingUnread().load(PagingSource.LoadParams.Refresh(null, 10, false)) as PagingSource.LoadResult.Page
        val unseen = database.episodeDao().pagingUnseen().load(PagingSource.LoadParams.Refresh(null, 10, false)) as PagingSource.LoadResult.Page
        assertEquals(listOf(410L), unread.data.map(ChapterEntity::id))
        assertEquals(listOf(420L), unseen.data.map(EpisodeEntity::id))
        database.chapterDao().markAllRead(41)
        database.episodeDao().markAllSeen(42)
        val readUpdates = database.chapterDao().pagingUnread().load(PagingSource.LoadParams.Refresh(null, 10, false)) as PagingSource.LoadResult.Page
        val seenUpdates = database.episodeDao().pagingUnseen().load(PagingSource.LoadParams.Refresh(null, 10, false)) as PagingSource.LoadResult.Page
        assertTrue(readUpdates.data.isEmpty())
        assertTrue(seenUpdates.data.isEmpty())

        val firstHistory = ReadingHistoryEntity(41, MediaType.MANGA, 410, 100, 50)
        val secondHistory = ReadingHistoryEntity(42, MediaType.ANIME, 420, 200, 90)
        database.historyDao().record(firstHistory)
        database.historyDao().record(secondHistory)
        assertEquals(2, database.historyDao().observeRecent().first().size)
        database.historyDao().remove(41, MediaType.MANGA, 410)
        assertEquals(listOf(420L), database.historyDao().observeRecent().first().map(ReadingHistoryEntity::chapterOrEpisodeId))
    }

    @Test
    fun readingStatisticsStayOnDeviceAndAggregateDurationsAndGenres() = runBlocking {
        val manga = MediaEntity(71, MediaType.MANGA, 81, "manga/stats", "Stats", null, null, null, listOf("Sci-Fi", "Drama"), 0, null, true, 0, 0, 0, 0, 0, 0, true, null, null, 0, null, emptySet())
        val anime = manga.copy(id = 72, mediaType = MediaType.ANIME, sourceId = 82, url = "anime/stats", genres = listOf("Sci-Fi"))
        database.mediaDao().insert(manga)
        database.mediaDao().insert(anime)
        database.chapterDao().upsert(ChapterEntity(710, 71, MediaType.MANGA, "chapter", "Chapter", null, true, false, 1, 0, 0, 1f, 1, 0, null))
        database.episodeDao().upsert(EpisodeEntity(720, 72, MediaType.ANIME, "episode", "Episode", null, true, false, 0, 0, 0, 1f, 1, 0, null, true, 100, 200, false, null, null, null))
        database.historyDao().record(ReadingHistoryEntity(71, MediaType.MANGA, 710, 100, 60_000))
        database.historyDao().record(ReadingHistoryEntity(72, MediaType.ANIME, 720, 200, 120_000))

        val stats = ReadingStatisticsRepositoryImpl(
            database.mediaDao(),
            database.chapterDao(),
            database.episodeDao(),
            database.historyDao(),
            Dispatchers.Unconfined,
        ).observe().first()

        assertEquals(1, stats.totalChapters)
        assertEquals(1, stats.totalEpisodes)
        assertEquals(180_000, stats.timeSpentMs)
        assertEquals(1, stats.activeDayEpochs.size)
        assertEquals("Sci-Fi", stats.topGenres.first().genre)
        assertEquals(2, stats.topGenres.first().mediaCount)
    }

    @Test
    fun trackingRepositoryCanObserveUniqueTrackedMediaIds() = runBlocking {
        val first = MediaEntity(91, MediaType.MANGA, 101, "tracked/one", "One", null, null, null, emptyList(), 0, null, false, 0, 0, 0, 0, 0, 0, false, null, null, 0, null, emptySet())
        val second = first.copy(id = 92, url = "tracked/two")
        database.mediaDao().insert(first)
        database.mediaDao().insert(second)
        database.trackingDao().save(TrackingRecordEntity(1, 1, first.id, "https://tracker/1", "One", 1f, 10, 0f, 1, 0, 0))
        database.trackingDao().save(TrackingRecordEntity(2, 1, first.id, "https://tracker/2", "One", 2f, 10, 0f, 1, 0, 0))
        database.trackingDao().save(TrackingRecordEntity(1, 1, second.id, "https://tracker/1", "Two", 0f, 8, 0f, 1, 0, 0))

        assertEquals(setOf(first.id, second.id), database.trackingDao().observeTrackedMediaIds().first().toSet())
        database.trackingDao().delete(1, 1, first.id)
        assertEquals(setOf(first.id, second.id), database.trackingDao().observeTrackedMediaIds().first().toSet())
        database.trackingDao().delete(2, 1, first.id)
        assertEquals(setOf(second.id), database.trackingDao().observeTrackedMediaIds().first().toSet())
    }

    @Test
    fun sourceAndUrlAreUniqueWithinEachMediaType() = runBlocking {
        val first = MangaEntity(1, MediaType.MANGA, 7, "same", "First", null, null, null, emptyList(), 0, null, false, 0, 0, 0, 0, 0, 0, false, null, null, 0, null, emptySet())
        database.mediaDao().insert(first)
        try {
            database.mediaDao().insert(first.copy(id = 2, title = "Duplicate"))
            fail("Expected unique source/type/url index to reject duplicate")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
            // Expected unique index violation.
        }
        database.mediaDao().insert(first.copy(id = 3, mediaType = MediaType.ANIME))
    }

    @Test
    fun defaultRepositoriesParseAndSeedIdempotently() = runBlocking {
        val json = """{"repositories":[{"name":"Keiyoushi","url":"https://example.org/index.pb","type":"MANGA_MIHON","signingKeyFingerprint":"${"a".repeat(64)}"},{"name":"Yuzono Anime","url":"https://example.org/index.min.json","type":"ANIME_ANIYOMI"}]}"""
        val repos = DefaultExtensionRepos.read(json)
        assertEquals(2, repos.size)
        assertTrue(repos.all { it.isBuiltInDefault })
        assertNotEquals(repos[0].id, repos[1].id)
        DefaultExtensionRepos.seed(database.openHelper.writableDatabase, repos)
        DefaultExtensionRepos.seed(database.openHelper.writableDatabase, repos)
        assertEquals(2, database.extensionRepoDao().getAll().size)
    }

    @Test
    fun versionOneMigrationSeedsDefaultsOnceAndPreservesCustomRepositories() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val databaseName = context.getDatabasePath("folio-stage3-migration-test.db").absolutePath
        context.deleteDatabase(databaseName)
        val defaultRepos = DefaultExtensionRepos.read(
            """{"repositories":[{"name":"Keiyoushi","url":"https://example.org/index.pb","type":"MANGA_MIHON"},{"name":"Yuzono Anime","url":"https://example.org/index.min.json","type":"ANIME_ANIYOMI"}]}""",
        )
        val oldDatabase = migrationHelper.createDatabase(databaseName, 1)
        oldDatabase.execSQL(
            "INSERT INTO extension_repos (id, url, name, enabled) VALUES (?, ?, ?, ?)",
            arrayOf<Any?>(3L, "https://custom.example/index.json", "Custom", 0),
        )
        oldDatabase.close()

        val migrated = migrationHelper.runMigrationsAndValidate(
            databaseName,
            2,
            true,
            FolioDatabase.migration1To2(defaultRepos),
        )
        val rows = migrated.query("SELECT id, isBuiltInDefault FROM extension_repos").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getInt(1)) }
        }
        assertEquals(3, rows.size)
        assertEquals(1, rows.single { it.first == defaultRepos.first().id }.second)
        assertEquals(0, rows.single { it.first == 3L }.second)
        migrated.execSQL("DELETE FROM extension_repos WHERE id = ?", arrayOf<Any?>(defaultRepos.first().id))
        migrated.close()

        val reopened = Room.databaseBuilder(context, FolioDatabase::class.java, databaseName)
            .addMigrations(FolioDatabase.migration1To2(defaultRepos), FolioDatabase.migration2To3)
            .build()
        try {
            assertFalse(reopened.extensionRepoDao().getAll().any { it.id == defaultRepos.first().id })
            assertEquals(2, reopened.extensionRepoDao().getAll().size)
        } finally {
            reopened.close()
            context.deleteDatabase(databaseName)
        }
    }
}

private typealias MangaEntity = MediaEntity
