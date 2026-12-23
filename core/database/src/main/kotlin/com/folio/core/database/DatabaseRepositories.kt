package com.folio.core.database

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import androidx.room.withTransaction
import com.folio.core.domain.model.*
import com.folio.core.domain.repository.*
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.combine

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

private fun MediaEntity.toDomain(): MediaItem {
    return if (mediaType == MediaType.MANGA) MangaItem(
        id, sourceId, url, title, artist, author, description, genres, status, thumbnailUrl, favorite,
        dateAdded, favoriteModifiedAt, lastModifiedAt, viewerFlags, chapterFlags, updateStrategy,
        initialized, notes, memoJson, nextUpdate, contentRating, excludedScanlators,
    ) else AnimeItem(
        id, sourceId, url, title, artist, author, description, genres, status, thumbnailUrl, favorite,
        dateAdded, favoriteModifiedAt, lastModifiedAt, viewerFlags, chapterFlags, updateStrategy,
        initialized, notes, memoJson, nextUpdate, contentRating, excludedScanlators,
        backgroundUrl, seasonFlags, seasonNumber, seasonSourceOrder, fetchType, parentId,
    )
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

private fun ChapterEntity.toDomain() = ChapterItem(
    id, mediaId, url, name, scanlator, read, bookmark, lastPageRead, dateFetch, dateUpload,
    chapterNumber, sourceOrder, lastModifiedAt, thumbnailUrl,
)

private fun ChapterItem.toEntity() = ChapterEntity(
    id, mediaId, MediaType.MANGA, url, name, scanlator, read, bookmark, lastPageRead, dateFetch,
    dateUpload, chapterNumber, sourceOrder, lastModifiedAt, thumbnailUrl,
)

private fun EpisodeEntity.toDomain() = EpisodeItem(
    id, mediaId, url, name, scanlator, read, bookmark, lastPageRead, dateFetch, dateUpload,
    chapterNumber, sourceOrder, lastModifiedAt, thumbnailUrl, seen, lastSecondSeen, totalSeconds,
    fillermark, summary, previewUrl, seasonParentId,
)

private fun EpisodeItem.toEntity() = EpisodeEntity(
    id, mediaId, MediaType.ANIME, url, name, scanlator, read, bookmark, lastPageRead, dateFetch,
    dateUpload, chapterNumber, sourceOrder, lastModifiedAt, thumbnailUrl, seen, lastSecondSeen,
    totalSeconds, fillermark, summary, previewUrl, seasonParentId,
)

private fun CategoryEntity.toDomain() = Category(id, name, order, flags)
private fun Category.toEntity() = CategoryEntity(id, name, order, flags)
private fun ReadingHistoryEntity.toDomain() = ReadingHistory(mediaId, chapterOrEpisodeId, lastReadEpochMs, readDurationMs, mediaType)
private fun ReadingHistory.toEntity() = ReadingHistoryEntity(mediaId, mediaType, chapterOrEpisodeId, lastReadEpochMs, readDurationMs)
private fun TrackingRecordEntity.toDomain() = TrackingRecord(syncId, libraryId, mediaId, trackingUrl, title, lastProgress, totalUnits, score, status, startedDate, finishedDate)
private fun TrackingRecord.toEntity() = TrackingRecordEntity(syncId, libraryId, mediaId, trackingUrl, title, lastProgress, totalUnits, score, status, startedDate, finishedDate)
private fun ExtensionRepoEntity.toDomain() = ExtensionRepo(
    id = id,
    url = url,
    name = name,
    enabled = enabled,
    type = ExtensionRepoType.valueOf(type),
    isBuiltInDefault = isBuiltInDefault,
    signingKeyFingerprint = signingKeyFingerprint,
)

private fun ExtensionRepo.toEntity() = ExtensionRepoEntity(
    id, url, name, enabled, type.name, isBuiltInDefault, signingKeyFingerprint,
)
private fun SourceVisualPresetEntity.toDomain() = SourceVisualPreset(sourceId, mediaType, settingsJson)
private fun SourceVisualPreset.toEntity() = SourceVisualPresetEntity(sourceId, mediaType, settingsJson)

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val dao: MediaDao,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : LibraryRepository {
    override fun observeLibrary(): Flow<PagingData<MediaItem>> = Pager(PagingConfig(30)) { dao.pagingLibrary() }
        .flow.map { page -> page.map(MediaEntity::toDomain) }.flowOn(dispatcher)

    override fun observeMedia(mediaId: Long): Flow<MediaItem?> = dao.observe(mediaId).flowOn(dispatcher).map { it?.toDomain() }

    override fun search(query: String): Flow<PagingData<MediaItem>> = Pager(PagingConfig(30)) { dao.search(query) }
        .flow.map { page -> page.map(MediaEntity::toDomain) }.flowOn(dispatcher)

    override suspend fun toggleFavorite(mediaId: Long, modifiedAt: Long) = dao.toggleFavorite(mediaId, modifiedAt)

    override suspend fun remove(mediaId: Long) = dao.delete(mediaId)
}

@Singleton
class ChapterRepositoryImpl @Inject constructor(
    private val database: FolioDatabase,
    private val dao: ChapterDao,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : ChapterRepository {
    override fun observeChapters(mediaId: Long, sort: ReadingUnitSort): Flow<PagingData<ChapterItem>> = Pager(PagingConfig(30)) { dao.paging(mediaId, sort.name) }
        .flow.map { page -> page.map(ChapterEntity::toDomain) }.flowOn(dispatcher)

    override fun observeUnread(): Flow<PagingData<ChapterItem>> = Pager(PagingConfig(30)) { dao.pagingUnread() }
        .flow.map { page -> page.map(ChapterEntity::toDomain) }.flowOn(dispatcher)

    override suspend fun markAllRead(mediaId: Long) = dao.markAllRead(mediaId)

    override suspend fun getChapter(id: Long): ChapterItem? = dao.get(id)?.toDomain()

    override suspend fun updateProgress(chapter: ChapterItem): ChapterItem = database.withTransaction {
        val merged = dao.get(chapter.id)?.toDomain()?.let { mergeChapterProgress(it, chapter) } ?: chapter
        dao.upsert(merged.toEntity())
        merged
    }
}

@Singleton
class EpisodeRepositoryImpl @Inject constructor(
    private val database: FolioDatabase,
    private val dao: EpisodeDao,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : EpisodeRepository {
    override fun observeEpisodes(mediaId: Long, sort: ReadingUnitSort): Flow<PagingData<EpisodeItem>> = Pager(PagingConfig(30)) { dao.paging(mediaId, sort.name) }
        .flow.map { page -> page.map(EpisodeEntity::toDomain) }.flowOn(dispatcher)

    override fun observeUnseen(): Flow<PagingData<EpisodeItem>> = Pager(PagingConfig(30)) { dao.pagingUnseen() }
        .flow.map { page -> page.map(EpisodeEntity::toDomain) }.flowOn(dispatcher)

    override suspend fun markAllSeen(mediaId: Long) = dao.markAllSeen(mediaId)

    override suspend fun getEpisode(id: Long): EpisodeItem? = dao.get(id)?.toDomain()

    override suspend fun updateProgress(episode: EpisodeItem): EpisodeItem = database.withTransaction {
        val merged = dao.get(episode.id)?.toDomain()?.let { mergeEpisodeProgress(it, episode) } ?: episode
        dao.upsert(merged.toEntity())
        merged
    }
}

@Singleton
class CategoryRepositoryImpl @Inject constructor(private val dao: CategoryDao, @IoDispatcher private val dispatcher: CoroutineDispatcher) : CategoryRepository {
    override fun observeCategories(): Flow<List<Category>> = dao.observe().map { rows -> rows.map(CategoryEntity::toDomain) }.flowOn(dispatcher)
    override fun observeMediaIds(categoryId: Long): Flow<Set<Long>> = dao.observeMediaIds(categoryId).map(List<Long>::toSet).flowOn(dispatcher)
    override suspend fun save(category: Category) = dao.save(category.toEntity())
    override suspend fun delete(categoryId: Long) = dao.delete(categoryId)
    override suspend fun assign(mediaId: Long, mediaType: MediaType, categoryId: Long, assigned: Boolean) {
        if (assigned) dao.assign(MediaCategoryCrossRefEntity(mediaId, mediaType, categoryId))
        else dao.unassign(mediaId, mediaType, categoryId)
    }
}

@Singleton
class HistoryRepositoryImpl @Inject constructor(private val dao: HistoryDao, @IoDispatcher private val dispatcher: CoroutineDispatcher) : HistoryRepository {
    override fun observeHistory(mediaId: Long): Flow<List<ReadingHistory>> = dao.observe(mediaId).map { rows -> rows.map(ReadingHistoryEntity::toDomain) }.flowOn(dispatcher)
    override fun observeRecentHistory(): Flow<List<ReadingHistory>> = dao.observeRecent().map { rows -> rows.map(ReadingHistoryEntity::toDomain) }.flowOn(dispatcher)
    override suspend fun record(history: ReadingHistory) = dao.record(history.toEntity())
    override suspend fun remove(history: ReadingHistory) = dao.remove(history.mediaId, history.mediaType, history.chapterOrEpisodeId)
}

@Singleton
class ReadingStatisticsRepositoryImpl @Inject constructor(
    private val mediaDao: MediaDao,
    private val chapterDao: ChapterDao,
    private val episodeDao: EpisodeDao,
    private val historyDao: HistoryDao,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : ReadingStatisticsRepository {
    override fun observe(): Flow<ReadingStatistics> = combine(
        chapterDao.observeCount(),
        episodeDao.observeCount(),
        historyDao.observeAll(),
        mediaDao.observeAll(),
    ) { chapters, episodes, historyRows, mediaRows ->
        val history = historyRows.map(ReadingHistoryEntity::toDomain)
        val topGenres = mediaRows.asSequence()
            .flatMap { it.genres.asSequence() }
            .map(String::trim)
            .filter(String::isNotEmpty)
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .take(8)
            .map { GenreReadCount(it.key, it.value) }
        ReadingStatistics(
            totalChapters = chapters,
            totalEpisodes = episodes,
            timeSpentMs = history.sumOf { it.readDurationMs.coerceAtLeast(0) },
            activeDayEpochs = history.asSequence()
                .filter { it.lastReadEpochMs > 0 }
                .map { Instant.ofEpochMilli(it.lastReadEpochMs).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                .toSet(),
            topGenres = topGenres,
        )
    }.flowOn(dispatcher)
}

@Singleton
class TrackingRepositoryImpl @Inject constructor(private val dao: TrackingDao, @IoDispatcher private val dispatcher: CoroutineDispatcher) : TrackingRepository {
    override fun observeTracking(mediaId: Long): Flow<List<TrackingRecord>> = dao.observe(mediaId).map { rows -> rows.map(TrackingRecordEntity::toDomain) }.flowOn(dispatcher)
    override fun observeTrackedMediaIds(): Flow<Set<Long>> = dao.observeTrackedMediaIds().map { it.toSet() }.flowOn(dispatcher)
    override suspend fun save(record: TrackingRecord) = dao.save(record.toEntity())
    override suspend fun delete(syncId: Long, libraryId: Long, mediaId: Long) = dao.delete(syncId, libraryId, mediaId)
}

@Singleton
class ExtensionRepoRepositoryImpl @Inject constructor(
    private val dao: ExtensionRepoDao,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : ExtensionRepoRepository {
    override fun observeRepositories(): Flow<List<ExtensionRepo>> = dao.observe().map { rows -> rows.map(ExtensionRepoEntity::toDomain) }.flowOn(dispatcher)
    override suspend fun save(repository: ExtensionRepo) = dao.save(repository.toEntity())
    override suspend fun delete(repositoryId: Long) = dao.delete(repositoryId)
    override suspend fun resetDefaults() = dao.saveAll(DefaultExtensionRepos.read(context).map { it.toEntity() })
}

@Singleton
class VisualPresetRepositoryImpl @Inject constructor(private val dao: VisualPresetDao, @IoDispatcher private val dispatcher: CoroutineDispatcher) : VisualPresetRepository {
    override fun observePreset(sourceId: Long, mediaType: MediaType): Flow<SourceVisualPreset?> = dao.observe(sourceId, mediaType).map { it?.toDomain() }.flowOn(dispatcher)
    override suspend fun save(preset: SourceVisualPreset) = dao.save(preset.toEntity())
}

@Singleton
class GlobalTagBlacklistRepositoryImpl @Inject constructor(private val dao: GlobalTagBlacklistDao, @IoDispatcher private val dispatcher: CoroutineDispatcher) : GlobalTagBlacklistRepository {
    override fun observeTags(): Flow<List<GlobalTagBlacklist>> = dao.observe().map { rows -> rows.map { GlobalTagBlacklist(it.tag) } }.flowOn(dispatcher)
    override suspend fun setBlocked(tag: String, blocked: Boolean) {
        if (blocked) dao.block(GlobalTagBlacklistEntity(tag)) else dao.unblock(tag)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): FolioDatabase {
        val defaultRepos = DefaultExtensionRepos.read(context)
        return Room.databaseBuilder(context, FolioDatabase::class.java, "folio.db")
            .addMigrations(FolioDatabase.migration1To2(defaultRepos), FolioDatabase.migration2To3)
            .addCallback(DefaultRepoSeedCallback(defaultRepos))
            .build()
    }

    @Provides @IoDispatcher fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides fun mediaDao(db: FolioDatabase) = db.mediaDao()
    @Provides fun chapterDao(db: FolioDatabase) = db.chapterDao()
    @Provides fun episodeDao(db: FolioDatabase) = db.episodeDao()
    @Provides fun categoryDao(db: FolioDatabase) = db.categoryDao()
    @Provides fun historyDao(db: FolioDatabase) = db.historyDao()
    @Provides fun trackingDao(db: FolioDatabase) = db.trackingDao()
    @Provides fun extensionRepoDao(db: FolioDatabase) = db.extensionRepoDao()
    @Provides fun visualPresetDao(db: FolioDatabase) = db.visualPresetDao()
    @Provides fun globalTagBlacklistDao(db: FolioDatabase) = db.globalTagBlacklistDao()
}

private class DefaultRepoSeedCallback(private val defaultRepos: List<ExtensionRepo>) : RoomDatabase.Callback() {
    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        DefaultExtensionRepos.seed(db, defaultRepos)
    }
}

object DefaultExtensionRepos {
    fun seed(db: androidx.sqlite.db.SupportSQLiteDatabase, repositories: List<ExtensionRepo>) {
        repositories.forEach { repo ->
            db.execSQL(
                "INSERT OR IGNORE INTO extension_repos (id, url, name, enabled, type, isBuiltInDefault, signingKeyFingerprint) VALUES (?, ?, ?, 1, ?, 1, ?)",
                arrayOf<Any?>(repo.id, repo.url, repo.name, repo.type.name, repo.signingKeyFingerprint),
            )
        }
    }

    fun read(context: Context): List<ExtensionRepo> = context.assets.open("default_repos.json").bufferedReader().use { read(it.readText()) }

    fun read(json: String): List<ExtensionRepo> {
        val rows = JSONObject(json).getJSONArray("repositories")
        return (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            val url = row.getString("url")
            ExtensionRepo(
                id = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(8)
                    .fold(0L) { result, byte -> (result shl 8) or (byte.toLong() and 0xff) },
                url = url,
                name = row.getString("name"),
                type = ExtensionRepoType.valueOf(row.getString("type")),
                isBuiltInDefault = true,
                signingKeyFingerprint = row.optString("signingKeyFingerprint").takeIf(String::isNotBlank),
            )
        }
    }

}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryBindings {
    @Binds abstract fun library(impl: LibraryRepositoryImpl): LibraryRepository
    @Binds abstract fun chapters(impl: ChapterRepositoryImpl): ChapterRepository
    @Binds abstract fun episodes(impl: EpisodeRepositoryImpl): EpisodeRepository
    @Binds abstract fun categories(impl: CategoryRepositoryImpl): CategoryRepository
    @Binds abstract fun history(impl: HistoryRepositoryImpl): HistoryRepository
    @Binds abstract fun readingStatistics(impl: ReadingStatisticsRepositoryImpl): ReadingStatisticsRepository
    @Binds abstract fun tracking(impl: TrackingRepositoryImpl): TrackingRepository
    @Binds abstract fun extensionRepos(impl: ExtensionRepoRepositoryImpl): ExtensionRepoRepository
    @Binds abstract fun visualPresets(impl: VisualPresetRepositoryImpl): VisualPresetRepository
    @Binds abstract fun globalTagBlacklist(impl: GlobalTagBlacklistRepositoryImpl): GlobalTagBlacklistRepository
}
