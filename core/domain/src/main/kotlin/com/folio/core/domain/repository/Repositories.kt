package com.folio.core.domain.repository

import androidx.paging.PagingData
import com.folio.core.domain.model.*
import kotlinx.coroutines.flow.Flow

interface LibraryRepository {
    fun observeLibrary(): Flow<PagingData<MediaItem>>
    fun observeMedia(mediaId: Long): Flow<MediaItem?>
    fun search(query: String): Flow<PagingData<MediaItem>>
    suspend fun toggleFavorite(mediaId: Long, modifiedAt: Long)
    suspend fun remove(mediaId: Long)
}

interface ChapterRepository {
    fun observeChapters(mediaId: Long, sort: ReadingUnitSort = ReadingUnitSort.SOURCE_ORDER): Flow<PagingData<ChapterItem>>
    fun observeUnread(): Flow<PagingData<ChapterItem>>
    suspend fun markAllRead(mediaId: Long)
    suspend fun getChapter(id: Long): ChapterItem?
    suspend fun updateProgress(chapter: ChapterItem): ChapterItem
}

interface EpisodeRepository {
    fun observeEpisodes(mediaId: Long, sort: ReadingUnitSort = ReadingUnitSort.SOURCE_ORDER): Flow<PagingData<EpisodeItem>>
    fun observeUnseen(): Flow<PagingData<EpisodeItem>>
    suspend fun markAllSeen(mediaId: Long)
    suspend fun getEpisode(id: Long): EpisodeItem?
    suspend fun updateProgress(episode: EpisodeItem): EpisodeItem
}

interface CategoryRepository {
    fun observeCategories(): Flow<List<Category>>
    fun observeMediaIds(categoryId: Long): Flow<Set<Long>>
    suspend fun save(category: Category)
    suspend fun delete(categoryId: Long)
    suspend fun assign(mediaId: Long, mediaType: MediaType, categoryId: Long, assigned: Boolean)
}

interface HistoryRepository {
    fun observeHistory(mediaId: Long): Flow<List<ReadingHistory>>
    fun observeRecentHistory(): Flow<List<ReadingHistory>>
    suspend fun record(history: ReadingHistory)
    suspend fun remove(history: ReadingHistory)
}

interface ReadingStatisticsRepository {
    fun observe(): Flow<ReadingStatistics>
}

interface TrackingRepository {
    fun observeTracking(mediaId: Long): Flow<List<TrackingRecord>>
    fun observeTrackedMediaIds(): Flow<Set<Long>>
    suspend fun save(record: TrackingRecord)
    suspend fun delete(syncId: Long, libraryId: Long, mediaId: Long)
}

interface ExtensionRepoRepository {
    fun observeRepositories(): Flow<List<ExtensionRepo>>
    suspend fun save(repository: ExtensionRepo)
    suspend fun delete(repositoryId: Long)
    suspend fun resetDefaults()
}

interface VisualPresetRepository {
    fun observePreset(sourceId: Long, mediaType: MediaType): Flow<SourceVisualPreset?>
    suspend fun save(preset: SourceVisualPreset)
}

interface GlobalTagBlacklistRepository {
    fun observeTags(): Flow<List<GlobalTagBlacklist>>
    suspend fun setBlocked(tag: String, blocked: Boolean)
}
