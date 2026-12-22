package com.folio.core.backup

import androidx.room.withTransaction
import com.folio.core.database.CategoryEntity
import com.folio.core.database.ChapterEntity
import com.folio.core.database.EpisodeEntity
import com.folio.core.database.ExtensionRepoEntity
import com.folio.core.database.FolioDatabase
import com.folio.core.database.MediaCategoryCrossRefEntity
import com.folio.core.database.MediaEntity
import com.folio.core.database.ReadingHistoryEntity
import com.folio.core.database.TrackingRecordEntity
import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.Category
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.ExtensionRepoType
import com.folio.core.domain.model.MediaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.ReadingHistory
import com.folio.core.domain.model.TrackingRecord
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

@Singleton
class RoomBackupStore @Inject constructor(private val database: FolioDatabase) {
    suspend fun snapshot(): FolioBackup = withContext(Dispatchers.IO) {
        val media = database.mediaDao().all()
        val chapters = database.chapterDao().all().groupBy(ChapterEntity::mediaId)
        val episodes = database.episodeDao().all().groupBy(EpisodeEntity::mediaId)
        val assignments = database.categoryDao().allAssignments().groupBy(MediaCategoryCrossRefEntity::mediaId)
        val tracking = database.trackingDao().all().groupBy(TrackingRecordEntity::mediaId)
        val history = database.historyDao().all().groupBy(ReadingHistoryEntity::mediaId)
        val categories = database.categoryDao().all().map { Category(it.id, it.name, it.order, it.flags) }
        val repositories = database.extensionRepoDao().getAll().map {
            BackupExtensionStore(it.url, it.name, it.type, signingKeyFingerprint = it.signingKeyFingerprint)
        }
        FolioBackup(
            media = media.map { entity ->
                val item = entity.toDomain()
                val anime = item as? AnimeItem
                BackupMedia(
                    item = item,
                    chapters = chapters[entity.id].orEmpty().map(ChapterEntity::toDomain),
                    episodes = episodes[entity.id].orEmpty().map(EpisodeEntity::toDomain),
                    categoryIds = assignments[entity.id].orEmpty().mapTo(mutableSetOf(), MediaCategoryCrossRefEntity::categoryId),
                    tracking = tracking[entity.id].orEmpty().map(TrackingRecordEntity::toDomain),
                    history = history[entity.id].orEmpty().map(ReadingHistoryEntity::toDomain),
                    backgroundUrl = anime?.backgroundUrl,
                    seasonFlags = anime?.seasonFlags ?: 0,
                    seasonNumber = anime?.seasonNumber ?: 0f,
                    seasonSourceOrder = anime?.seasonSourceOrder ?: 0,
                    fetchType = anime?.fetchType ?: 0,
                    parentId = anime?.parentId,
                )
            },
            categories = categories,
            animeCategories = categories,
            extensionStores = repositories.filterNot { it.type.equals(ExtensionRepoType.ANIME_ANIYOMI.name, true) },
            animeExtensionStores = repositories.filter { it.type.equals(ExtensionRepoType.ANIME_ANIYOMI.name, true) },
        )
    }

    fun restore(backup: FolioBackup): Flow<RestoreProgress> = flow {
        val categories = (backup.categories + backup.animeCategories).distinctBy(Category::id)
        val total = categories.size + backup.media.size
        var completed = 0
        database.withTransaction {
            categories.forEach { category ->
                database.categoryDao().save(CategoryEntity(category.id, category.name, category.order, category.flags))
                completed++
                if (completed % 100 == 0) emit(RestoreProgress(completed, total, "Restoring categories"))
            }
            backup.media.forEach { entry ->
                val anime = entry.item as? AnimeItem
                val item = anime?.copy(
                    backgroundUrl = entry.backgroundUrl ?: anime.backgroundUrl,
                    seasonFlags = entry.seasonFlags,
                    seasonNumber = entry.seasonNumber,
                    seasonSourceOrder = entry.seasonSourceOrder,
                    fetchType = entry.fetchType,
                    parentId = entry.parentId ?: anime.parentId,
                ) ?: entry.item
                database.mediaDao().upsert(item.toEntity())
                entry.chapters.forEach { database.chapterDao().upsert(it.toEntity()) }
                entry.episodes.forEach { database.episodeDao().upsert(it.toEntity()) }
                entry.categoryIds.forEach { categoryId ->
                    database.categoryDao().assign(MediaCategoryCrossRefEntity(item.id, item.mediaType, categoryId))
                }
                entry.tracking.forEach { database.trackingDao().save(it.toEntity()) }
                database.historyDao().recordAll(entry.history.map(ReadingHistory::toEntity))
                completed++
                if (completed % 100 == 0) emit(RestoreProgress(completed, total, "Restoring library"))
            }
            (backup.extensionStores + backup.animeExtensionStores).forEach { repository ->
                database.extensionRepoDao().save(
                    ExtensionRepoEntity(
                        id = stableId(repository.url),
                        url = repository.url,
                        name = repository.name,
                        enabled = true,
                        type = runCatching { ExtensionRepoType.valueOf(repository.type).name }.getOrDefault(ExtensionRepoType.CUSTOM.name),
                        isBuiltInDefault = false,
                        signingKeyFingerprint = repository.signingKeyFingerprint,
                    ),
                )
            }
        }
        emit(RestoreProgress(total, total, "Restore complete"))
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface BackupWorkerEntryPoint {
    fun roomBackupStore(): RoomBackupStore
}

private fun MediaEntity.toDomain(): MediaItem = if (mediaType == MediaType.MANGA) {
    MangaItem(id, sourceId, url, title, artist, author, description, genres, status, thumbnailUrl, favorite, dateAdded, favoriteModifiedAt, lastModifiedAt, viewerFlags, chapterFlags, updateStrategy, initialized, notes, memoJson, nextUpdate, contentRating, excludedScanlators)
} else {
    AnimeItem(id, sourceId, url, title, artist, author, description, genres, status, thumbnailUrl, favorite, dateAdded, favoriteModifiedAt, lastModifiedAt, viewerFlags, chapterFlags, updateStrategy, initialized, notes, memoJson, nextUpdate, contentRating, excludedScanlators, backgroundUrl, seasonFlags, seasonNumber, seasonSourceOrder, fetchType, parentId)
}

private fun MediaItem.toEntity() = MediaEntity(
    id, mediaType, sourceId, url, title, artist, author, description, genres, status, thumbnailUrl,
    favorite, dateAdded, favoriteModifiedAt, lastModifiedAt, viewerFlags, chapterFlags, updateStrategy,
    initialized, notes, memoJson, nextUpdate, contentRating, excludedScanlators,
    (this as? AnimeItem)?.backgroundUrl,
    (this as? AnimeItem)?.seasonFlags ?: 0,
    (this as? AnimeItem)?.seasonNumber ?: 0f,
    (this as? AnimeItem)?.seasonSourceOrder ?: 0,
    (this as? AnimeItem)?.fetchType ?: 0,
    (this as? AnimeItem)?.parentId,
)

private fun ChapterEntity.toDomain() = ChapterItem(id, mediaId, url, name, scanlator, read, bookmark, lastPageRead, dateFetch, dateUpload, chapterNumber, sourceOrder, lastModifiedAt, thumbnailUrl)
private fun EpisodeEntity.toDomain() = EpisodeItem(id, mediaId, url, name, scanlator, read, bookmark, lastPageRead, dateFetch, dateUpload, chapterNumber, sourceOrder, lastModifiedAt, thumbnailUrl, seen, lastSecondSeen, totalSeconds, fillermark, summary, previewUrl, seasonParentId)
private fun ChapterItem.toEntity() = ChapterEntity(id, mediaId, MediaType.MANGA, url, name, scanlator, read, bookmark, lastPageRead, dateFetch, dateUpload, chapterNumber, sourceOrder, lastModifiedAt, thumbnailUrl)
private fun EpisodeItem.toEntity() = EpisodeEntity(id, mediaId, MediaType.ANIME, url, name, scanlator, read, bookmark, lastPageRead, dateFetch, dateUpload, chapterNumber, sourceOrder, lastModifiedAt, thumbnailUrl, seen, lastSecondSeen, totalSeconds, fillermark, summary, previewUrl, seasonParentId)
private fun TrackingRecordEntity.toDomain() = TrackingRecord(syncId, libraryId, mediaId, trackingUrl, title, lastProgress, totalUnits, score, status, startedDate, finishedDate)
private fun TrackingRecord.toEntity() = TrackingRecordEntity(syncId, libraryId, mediaId, trackingUrl, title, lastProgress, totalUnits, score, status, startedDate, finishedDate)
private fun ReadingHistoryEntity.toDomain() = ReadingHistory(mediaId, chapterOrEpisodeId, lastReadEpochMs, readDurationMs, mediaType)
private fun ReadingHistory.toEntity() = ReadingHistoryEntity(mediaId, mediaType, chapterOrEpisodeId, lastReadEpochMs, readDurationMs)
private fun stableId(value: String): Long = java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).take(8).fold(0L) { result, byte -> (result shl 8) or (byte.toLong() and 0xff) }
