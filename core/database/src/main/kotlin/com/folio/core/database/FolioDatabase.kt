package com.folio.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        MediaEntity::class,
        MediaFtsEntity::class,
        ChapterEntity::class,
        EpisodeEntity::class,
        CategoryEntity::class,
        MediaCategoryCrossRefEntity::class,
        ReadingHistoryEntity::class,
        TrackingRecordEntity::class,
        ExtensionRepoEntity::class,
        SourceVisualPresetEntity::class,
        GlobalTagBlacklistEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(FolioTypeConverters::class)
abstract class FolioDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun chapterDao(): ChapterDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun categoryDao(): CategoryDao
    abstract fun historyDao(): HistoryDao
    abstract fun trackingDao(): TrackingDao
    abstract fun extensionRepoDao(): ExtensionRepoDao
    abstract fun visualPresetDao(): VisualPresetDao
    abstract fun globalTagBlacklistDao(): GlobalTagBlacklistDao
}
