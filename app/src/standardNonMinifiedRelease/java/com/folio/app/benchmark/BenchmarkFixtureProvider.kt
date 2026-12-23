package com.folio.app.benchmark

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.folio.core.database.DatabaseModule
import com.folio.core.database.MediaEntity
import com.folio.core.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** Benchmark-only IPC lets the separately installed Macrobenchmark APK seed Folio's private database. */
class BenchmarkFixtureProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        check(method == SEED_METHOD) { "Unsupported benchmark fixture operation." }
        val context = requireNotNull(context)
        val database = DatabaseModule.database(context)
        try {
            runBlocking(Dispatchers.IO) {
                repeat(FIXTURE_COUNT) { index ->
                    database.mediaDao().upsert(
                        MediaEntity(
                            id = FIXTURE_MEDIA_ID_START + index,
                            mediaType = MediaType.MANGA,
                            sourceId = FIXTURE_SOURCE_ID,
                            url = "https://benchmark.folio/source/$index",
                            title = "$FIXTURE_TITLE_PREFIX ${index.toString().padStart(FIXTURE_TITLE_INDEX_WIDTH, '0')}",
                            artist = null,
                            author = null,
                            description = "Synthetic local fixture used only by Folio performance tests.",
                            genres = listOf("Benchmark"),
                            status = 0,
                            thumbnailUrl = null,
                            favorite = false,
                            dateAdded = index.toLong(),
                            favoriteModifiedAt = 0L,
                            lastModifiedAt = 0L,
                            viewerFlags = 0,
                            chapterFlags = 0,
                            updateStrategy = 0,
                            initialized = true,
                            notes = null,
                            memoJson = null,
                            nextUpdate = 0L,
                            contentRating = null,
                            excludedScanlators = emptySet(),
                        ),
                    )
                }
            }
            context.getSharedPreferences(SETUP_PREFERENCES, 0).edit().putBoolean(SETUP_COMPLETE_KEY, true).commit()
            return Bundle().apply { putInt(SEEDED_COUNT_KEY, FIXTURE_COUNT) }
        } finally {
            database.close()
        }
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        error("Unsupported benchmark fixture operation.")

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Unsupported benchmark fixture operation.")

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = error("Unsupported benchmark fixture operation.")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = error("Unsupported benchmark fixture operation.")

    private companion object {
        const val SEED_METHOD = "seed"
        const val SEEDED_COUNT_KEY = "seededCount"
        const val SETUP_PREFERENCES = "folio_setup"
        const val SETUP_COMPLETE_KEY = "complete"
        const val FIXTURE_COUNT = 500
        const val FIXTURE_MEDIA_ID_START = 8_800_000_000L
        const val FIXTURE_SOURCE_ID = 8_800_000_001L
        const val FIXTURE_TITLE_PREFIX = "Folio Benchmark"
        const val FIXTURE_TITLE_INDEX_WIDTH = 3
    }
}
