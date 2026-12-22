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
