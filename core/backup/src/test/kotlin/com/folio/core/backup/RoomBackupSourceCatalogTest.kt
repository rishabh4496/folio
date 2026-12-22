package com.folio.core.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.folio.core.database.FolioDatabase
import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.MangaItem
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomBackupSourceCatalogTest {
    @Test
    fun snapshotIncludesCatalogDescriptorsAndFallbacksForReferencedSources() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FolioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val backup = FolioBackup(
                media = listOf(
                    BackupMedia(MangaItem(1, 10, "manga/one", "One")),
                    BackupMedia(AnimeItem(2, 30, "anime/one", "Anime")),
                ),
            )
            RoomBackupStore(database).restore(backup).toList()
            val catalog = object : BackupSourceCatalog {
                override fun mangaSources() = listOf(
                    BackupSource(10, "MangaDex", "en"),
                    BackupSource(11, "Built-in parser", "ja"),
                )

                override fun animeSources() = listOf(BackupSource(20, "AnimeSource", "en"))
            }

            val snapshot = RoomBackupStore(database).snapshot(catalog)

            assertEquals(
                listOf(BackupSource(10, "MangaDex", "en"), BackupSource(11, "Built-in parser", "ja")),
                snapshot.sources,
            )
            assertEquals(
                listOf(BackupSource(20, "AnimeSource", "en"), BackupSource(30, "30")),
                snapshot.animeSources,
            )
        } finally {
            database.close()
        }
    }
}
