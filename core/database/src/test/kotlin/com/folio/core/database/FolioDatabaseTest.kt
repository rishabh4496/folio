package com.folio.core.database

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
        assertTrue(File("schemas/1.json").isFile)
        val version = database.openHelper.readableDatabase.query("PRAGMA user_version").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
        assertEquals(1, version)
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
}

private typealias MangaEntity = MediaEntity
