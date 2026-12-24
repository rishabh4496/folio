package com.folio.core.database

import androidx.paging.PagingSource
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT * FROM media")
    suspend fun all(): List<MediaEntity>

    @Query("SELECT * FROM media")
    fun observeAll(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media ORDER BY title COLLATE NOCASE")
    fun pagingLibrary(): PagingSource<Int, MediaEntity>

    @Query("SELECT * FROM media WHERE favorite = 1 ORDER BY title COLLATE NOCASE")
    fun pagingFavorites(): PagingSource<Int, MediaEntity>

    @Query("SELECT media.* FROM media JOIN media_fts ON media.id = media_fts.rowid WHERE media_fts MATCH :query ORDER BY media.title COLLATE NOCASE")
    fun search(query: String): PagingSource<Int, MediaEntity>

    @Query("SELECT * FROM media WHERE id = :id")
    fun observe(id: Long): Flow<MediaEntity?>

    @Query("SELECT * FROM media WHERE id = :id")
    suspend fun get(id: Long): MediaEntity?

    @Query("SELECT * FROM media WHERE mediaType = :mediaType AND sourceId = :sourceId AND url = :url LIMIT 1")
    suspend fun getByIdentity(mediaType: com.folio.core.domain.model.MediaType, sourceId: Long, url: String): MediaEntity?

    @Insert
    suspend fun insert(media: MediaEntity)

    @Upsert
    suspend fun upsert(media: MediaEntity)

    @Query("UPDATE media SET favorite = CASE WHEN favorite = 1 THEN 0 ELSE 1 END, favoriteModifiedAt = :modifiedAt WHERE id = :id")
    suspend fun toggleFavorite(id: Long, modifiedAt: Long)

    @Query("DELETE FROM media WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters")
    suspend fun all(): List<ChapterEntity>

    @Query("SELECT COUNT(*) FROM chapters")
    fun observeCount(): Flow<Int>

    @Query(
        """SELECT * FROM chapters WHERE mediaId = :mediaId
            ORDER BY
            CASE WHEN :sort = 'SOURCE_ORDER' THEN sourceOrder END DESC,
            CASE WHEN :sort = 'CHAPTER_NUMBER' AND chapterNumber < 0 THEN 1 ELSE 0 END ASC,
            CASE WHEN :sort = 'CHAPTER_NUMBER' THEN chapterNumber END ASC,
            CASE WHEN :sort = 'UPLOAD_DATE' THEN dateUpload END DESC,
            id DESC""",
    )
    fun paging(mediaId: Long, sort: String): PagingSource<Int, ChapterEntity>

    @Query("SELECT * FROM chapters WHERE mediaId = :mediaId ORDER BY sourceOrder DESC")
    fun observe(mediaId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE read = 0 ORDER BY dateFetch DESC")
    fun pagingUnread(): PagingSource<Int, ChapterEntity>

    @Query("UPDATE chapters SET read = 1 WHERE mediaId = :mediaId")
    suspend fun markAllRead(mediaId: Long)

    @Query("SELECT * FROM chapters WHERE id = :id")
    suspend fun get(id: Long): ChapterEntity?

    @Upsert
    suspend fun upsert(chapter: ChapterEntity)

    @Upsert
    suspend fun upsertAll(chapters: List<ChapterEntity>)
}

@Dao
interface EpisodeDao {
    @Query("SELECT * FROM episodes")
    suspend fun all(): List<EpisodeEntity>

    @Query("SELECT COUNT(*) FROM episodes")
    fun observeCount(): Flow<Int>

    @Query(
        """SELECT * FROM episodes WHERE mediaId = :mediaId
            ORDER BY
            CASE WHEN :sort = 'SOURCE_ORDER' THEN sourceOrder END ASC,
            CASE WHEN :sort = 'CHAPTER_NUMBER' AND chapterNumber < 0 THEN 1 ELSE 0 END ASC,
            CASE WHEN :sort = 'CHAPTER_NUMBER' THEN chapterNumber END ASC,
            CASE WHEN :sort = 'UPLOAD_DATE' THEN dateUpload END DESC,
            id ASC""",
    )
    fun paging(mediaId: Long, sort: String): PagingSource<Int, EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE mediaId = :mediaId ORDER BY sourceOrder")
    fun observe(mediaId: Long): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE seen = 0 ORDER BY dateFetch DESC")
    fun pagingUnseen(): PagingSource<Int, EpisodeEntity>

    @Query("UPDATE episodes SET seen = 1, read = 1 WHERE mediaId = :mediaId")
    suspend fun markAllSeen(mediaId: Long)

    @Query("SELECT * FROM episodes WHERE id = :id")
    suspend fun get(id: Long): EpisodeEntity?

    @Upsert
    suspend fun upsert(episode: EpisodeEntity)

    @Upsert
    suspend fun upsertAll(episodes: List<EpisodeEntity>)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories")
    suspend fun all(): List<CategoryEntity>

    @Query("SELECT * FROM media_category_cross_ref")
    suspend fun allAssignments(): List<MediaCategoryCrossRefEntity>

    @Query("SELECT * FROM categories ORDER BY `order`, name")
    fun observe(): Flow<List<CategoryEntity>>

    @Query("SELECT mediaId FROM media_category_cross_ref WHERE categoryId = :categoryId")
    fun observeMediaIds(categoryId: Long): Flow<List<Long>>

    @Upsert
    suspend fun save(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun assign(ref: MediaCategoryCrossRefEntity)

    @Query("DELETE FROM media_category_cross_ref WHERE mediaId = :mediaId AND mediaType = :mediaType AND categoryId = :categoryId")
    suspend fun unassign(mediaId: Long, mediaType: com.folio.core.domain.model.MediaType, categoryId: Long)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM reading_history")
    suspend fun all(): List<ReadingHistoryEntity>

    @Query("SELECT * FROM reading_history ORDER BY lastReadEpochMs DESC")
    fun observeAll(): Flow<List<ReadingHistoryEntity>>

    @Query("SELECT * FROM reading_history WHERE mediaId = :mediaId ORDER BY lastReadEpochMs DESC")
    fun observe(mediaId: Long): Flow<List<ReadingHistoryEntity>>

    @Query("SELECT * FROM reading_history ORDER BY lastReadEpochMs DESC LIMIT 500")
    fun observeRecent(): Flow<List<ReadingHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun record(history: ReadingHistoryEntity)

    @Query("DELETE FROM reading_history WHERE mediaId = :mediaId AND mediaType = :mediaType AND chapterOrEpisodeId = :unitId")
    suspend fun remove(mediaId: Long, mediaType: com.folio.core.domain.model.MediaType, unitId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordAll(history: List<ReadingHistoryEntity>)
}

@Dao
interface TrackingDao {
    @Query("SELECT * FROM tracking_records")
    suspend fun all(): List<TrackingRecordEntity>

    @Query("SELECT DISTINCT mediaId FROM tracking_records")
    fun observeTrackedMediaIds(): Flow<List<Long>>

    @Query("SELECT * FROM tracking_records WHERE mediaId = :mediaId")
    fun observe(mediaId: Long): Flow<List<TrackingRecordEntity>>

    @Upsert
    suspend fun save(record: TrackingRecordEntity)

    @Upsert
    suspend fun saveAll(records: List<TrackingRecordEntity>)

    @Query("DELETE FROM tracking_records WHERE syncId = :syncId AND libraryId = :libraryId AND mediaId = :mediaId")
    suspend fun delete(syncId: Long, libraryId: Long, mediaId: Long)
}

@Dao
interface ExtensionRepoDao {
    @Query("SELECT * FROM extension_repos ORDER BY name COLLATE NOCASE")
    fun observe(): Flow<List<ExtensionRepoEntity>>

    @Upsert
    suspend fun save(repository: ExtensionRepoEntity)

    @Upsert
    suspend fun saveAll(repositories: List<ExtensionRepoEntity>)

    @Query("SELECT * FROM extension_repos ORDER BY name COLLATE NOCASE")
    suspend fun getAll(): List<ExtensionRepoEntity>

    @Query("DELETE FROM extension_repos WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface VisualPresetDao {
    @Query("SELECT * FROM source_visual_presets WHERE sourceId = :sourceId AND mediaType = :mediaType")
    fun observe(sourceId: Long, mediaType: com.folio.core.domain.model.MediaType): Flow<SourceVisualPresetEntity?>

    @Upsert
    suspend fun save(preset: SourceVisualPresetEntity)
}

@Dao
interface GlobalTagBlacklistDao {
    @Query("SELECT * FROM global_tag_blacklist ORDER BY tag COLLATE NOCASE")
    fun observe(): Flow<List<GlobalTagBlacklistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun block(tag: GlobalTagBlacklistEntity)

    @Query("DELETE FROM global_tag_blacklist WHERE tag = :tag")
    suspend fun unblock(tag: String)
}
