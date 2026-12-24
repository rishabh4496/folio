package com.folio.core.backup

import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.Category
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.MediaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.ReadingHistory
import com.folio.core.domain.model.TrackingRecord
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Locale

/** Merges backups in priority order: index 0 supplies conflicting metadata before later inputs. */
class BackupMerger(private val normalizeSourceId: (Long) -> Long = { it }) {
    fun merge(vararg backups: FolioBackup): FolioBackup = merge(backups.toList())

    fun merge(backups: List<FolioBackup>): FolioBackup {
        val categories = mergeCategories(backups, anime = false)
        val animeCategories = mergeCategories(backups, anime = true, idOffset = categories.categories.size.toLong())
        val groups = linkedMapOf<MediaKey, MutableList<LocatedMedia>>()
        backups.forEachIndexed { backupIndex, backup ->
            backup.media.forEach { media ->
                val key = MediaKey(media.item.mediaType, normalizeSourceId(media.item.sourceId), media.item.url)
                groups.getOrPut(key, ::mutableListOf).add(LocatedMedia(backupIndex, media))
            }
        }

        val usedMediaIds = mutableSetOf<Long>()
        val plans = groups.map { (key, records) ->
            val seed = "media:${key.mediaType}:${key.sourceId}:${key.url}"
            val id = uniqueId(records.first().media.item.id, seed, usedMediaIds)
            MediaPlan(records, id, mergeItem(records, id, key.sourceId))
        }
        val itemIdMap = plans.flatMap { plan ->
            plan.records.map { (backupIndex, media) -> MediaAlias(backupIndex, media.item.id) to plan.id }
        }.toMap()
        val usedChapterIds = mutableSetOf<Long>()
        val usedEpisodeIds = mutableSetOf<Long>()
        val chapterAliases = mutableMapOf<UnitAlias, Long>()
        val episodeAliases = mutableMapOf<UnitAlias, Long>()

        val mergedMedia = plans.map { plan ->
            val chapterGroups = groupChapters(plan.records)
            val chapters = chapterGroups.map { (unitKey, rows) ->
                val id = uniqueId(rows.first().chapter.id, "chapter:${plan.id}:$unitKey", usedChapterIds)
                rows.forEach { chapterAliases[UnitAlias(it.backupIndex, it.mediaId, it.chapter.id)] = id }
                mergeChapter(rows.map { it.chapter }, plan.id, id)
            }
            val episodeGroups = groupEpisodes(plan.records)
            val locatedEpisodes = episodeGroups.map { (unitKey, rows) ->
                val id = uniqueId(rows.first().episode.id, "episode:${plan.id}:$unitKey", usedEpisodeIds)
                rows.forEach { episodeAliases[UnitAlias(it.backupIndex, it.mediaId, it.episode.id)] = id }
                id to rows
            }
            val episodes = locatedEpisodes.map { (id, rows) ->
                val merged = mergeEpisode(rows.map { it.episode }, plan.id, id)
                val parent = rows.firstNotNullOfOrNull { row ->
                    row.episode.seasonParentId?.let { oldId -> itemIdMap[MediaAlias(row.backupIndex, oldId)] }
                }
                merged.copy(seasonParentId = parent ?: merged.seasonParentId)
            }
            val categoryMap = if (plan.item.mediaType == MediaType.ANIME) {
                animeCategories.idByBackupAndCategory
            } else {
                categories.idByBackupAndCategory
            }
            val categoryIds = plan.records.flatMap { (backupIndex, media) ->
                media.categoryIds.mapNotNull { oldId -> categoryMap[backupIndex to oldId] }
            }.toSet()
            val tracking = mergeTracking(plan.records, plan.id)
            val history = mergeHistory(plan.records, plan.id, chapterAliases, episodeAliases)
            val animeMetadata = mergeAnimeMetadata(plan.records)
            val parentId = plan.records.firstNotNullOfOrNull { (backupIndex, media) ->
                val oldId = media.parentId ?: (media.item as? AnimeItem)?.parentId
                oldId?.let { itemIdMap[MediaAlias(backupIndex, it)] }
            }
            val mergedItem = (plan.item as? AnimeItem)?.copy(parentId = parentId) ?: plan.item
            val chapterWireMetadata = linkedMapOf<Long, BackupChapterWireMetadata>()
            plan.records.forEach { (backupIndex, media) ->
                media.chapterWireMetadata.forEach { (chapterId, metadata) ->
                    val mergedChapterId = chapterAliases[UnitAlias(backupIndex, media.item.id, chapterId)]
                    if (mergedChapterId != null && mergedChapterId !in chapterWireMetadata) {
                        chapterWireMetadata[mergedChapterId] = metadata
                    }
                }
            }
            BackupMedia(
                item = mergedItem,
                chapters = chapters,
                episodes = episodes,
                categoryIds = categoryIds,
                tracking = tracking,
                history = history,
                backgroundUrl = animeMetadata.backgroundUrl,
                seasonFlags = animeMetadata.seasonFlags,
                seasonNumber = animeMetadata.seasonNumber,
                seasonSourceOrder = animeMetadata.seasonSourceOrder,
                fetchType = animeMetadata.fetchType,
                parentId = parentId,
                mangaWireMetadata = plan.records.firstNotNullOfOrNull { it.media.mangaWireMetadata },
                animeWireMetadata = plan.records.firstNotNullOfOrNull { it.media.animeWireMetadata },
                chapterWireMetadata = chapterWireMetadata,
            )
        }

        return FolioBackup(
            media = mergedMedia,
            categories = categories.categories,
            animeCategories = animeCategories.categories,
            sources = mergeSources(backups, anime = false),
            animeSources = mergeSources(backups, anime = true),
            extensionStores = mergeExtensionStores(backups.flatMap(FolioBackup::extensionStores)),
            animeExtensionStores = mergeExtensionStores(backups.flatMap(FolioBackup::animeExtensionStores)),
            extensions = mergeExtensions(backups),
            preferences = mergePreferences(backups.flatMap(FolioBackup::preferences)),
            sourcePreferences = mergeSourcePreferences(backups.flatMapIndexed { index, backup ->
                backup.sourcePreferences.map { index to it }
            }),
            savedSearches = backups.flatMap(FolioBackup::savedSearches).distinct(),
            feeds = backups.flatMap(FolioBackup::feeds).distinct(),
            customButtons = backups.flatMap(FolioBackup::customButtons).distinct(),
            brokenSources = backups.flatMap(FolioBackup::brokenSources).distinctBy { it.contentHashCode() to it.size }
                .fold(mutableListOf<ByteArray>()) { unique, bytes ->
                    if (unique.none { existing -> existing.contentEquals(bytes) }) unique.add(bytes)
                    unique
                },
            isLegacyAnimeFormat = backups.any(FolioBackup::isLegacyAnimeFormat),
        )
    }

    private fun mergeItem(records: List<LocatedMedia>, id: Long, sourceId: Long): MediaItem {
        val items = records.map { it.media.item }
        val primary = items.first()
        val animeMetadata = mergeAnimeMetadata(records)
        val latestFavorite = items.maxByOrNull(MediaItem::favoriteModifiedAt)
        val favorite = if (latestFavorite != null && latestFavorite.favoriteModifiedAt > 0L) {
            latestFavorite.favorite
        } else {
            items.any(MediaItem::favorite)
        }
        val shared = MediaFields(
            id = id,
            sourceId = sourceId,
            url = primary.url,
            title = firstText(items.map(MediaItem::title)).orEmpty(),
            artist = firstText(items.map(MediaItem::artist)),
            author = firstText(items.map(MediaItem::author)),
            description = firstText(items.map(MediaItem::description)),
            genres = items.flatMap(MediaItem::genres).distinct(),
            status = items.firstOrNull { it.status != 0 }?.status ?: primary.status,
            thumbnailUrl = firstText(items.map(MediaItem::thumbnailUrl)),
            favorite = favorite,
            dateAdded = earliestPositive(items.map(MediaItem::dateAdded)),
            favoriteModifiedAt = items.maxOf(MediaItem::favoriteModifiedAt),
            lastModifiedAt = items.maxOf(MediaItem::lastModifiedAt),
            viewerFlags = primary.viewerFlags,
            chapterFlags = primary.chapterFlags,
            updateStrategy = primary.updateStrategy,
            initialized = items.any(MediaItem::initialized),
            notes = firstText(items.map(MediaItem::notes)),
            memoJson = firstText(items.map(MediaItem::memoJson)),
            nextUpdate = primary.nextUpdate,
            contentRating = firstText(items.map(MediaItem::contentRating)),
            excludedScanlators = items.flatMapTo(linkedSetOf()) { it.excludedScanlators },
        )
        return when (primary) {
            is MangaItem -> MangaItem(
                shared.id, shared.sourceId, shared.url, shared.title, shared.artist, shared.author,
                shared.description, shared.genres, shared.status, shared.thumbnailUrl, shared.favorite,
                shared.dateAdded, shared.favoriteModifiedAt, shared.lastModifiedAt, shared.viewerFlags,
                shared.chapterFlags, shared.updateStrategy, shared.initialized, shared.notes, shared.memoJson,
                shared.nextUpdate, shared.contentRating, shared.excludedScanlators,
            )
            is AnimeItem -> AnimeItem(
                shared.id, shared.sourceId, shared.url, shared.title, shared.artist, shared.author,
                shared.description, shared.genres, shared.status, shared.thumbnailUrl, shared.favorite,
                shared.dateAdded, shared.favoriteModifiedAt, shared.lastModifiedAt, shared.viewerFlags,
                shared.chapterFlags, shared.updateStrategy, shared.initialized, shared.notes, shared.memoJson,
                shared.nextUpdate, shared.contentRating, shared.excludedScanlators,
                backgroundUrl = animeMetadata.backgroundUrl,
                seasonFlags = animeMetadata.seasonFlags,
                seasonNumber = animeMetadata.seasonNumber,
                seasonSourceOrder = animeMetadata.seasonSourceOrder,
                fetchType = animeMetadata.fetchType,
            )
        }
    }

    private fun mergeAnimeMetadata(records: List<LocatedMedia>): AnimeMetadata {
        val animeRecords = records.filter { it.media.item.mediaType == MediaType.ANIME }
        if (animeRecords.isEmpty()) return AnimeMetadata()
        return AnimeMetadata(
            backgroundUrl = firstText(animeRecords.map { row ->
                row.media.backgroundUrl ?: (row.media.item as? AnimeItem)?.backgroundUrl
            }),
            seasonFlags = firstNonZero(animeRecords.map { row ->
                row.media.seasonFlags.takeIf { it != 0 } ?: (row.media.item as? AnimeItem)?.seasonFlags ?: 0
            }),
            seasonNumber = firstNonZeroFloat(animeRecords.map { row ->
                row.media.seasonNumber.takeIf { it != 0f } ?: (row.media.item as? AnimeItem)?.seasonNumber ?: 0f
            }),
            seasonSourceOrder = firstNonZero(animeRecords.map { row ->
                row.media.seasonSourceOrder.takeIf { it != 0L }
                    ?: (row.media.item as? AnimeItem)?.seasonSourceOrder ?: 0L
            }),
            fetchType = firstNonZero(animeRecords.map { row ->
                row.media.fetchType.takeIf { it != 0 } ?: (row.media.item as? AnimeItem)?.fetchType ?: 0
            }),
        )
    }

    private fun mergeChapter(chapters: List<ChapterItem>, mediaId: Long, id: Long): ChapterItem {
        val primary = chapters.first()
        return primary.copy(
            id = id,
            mediaId = mediaId,
            name = firstText(chapters.map(ChapterItem::name)).orEmpty(),
            scanlator = firstText(chapters.map(ChapterItem::scanlator)),
            read = chapters.any(ChapterItem::read),
            bookmark = chapters.any(ChapterItem::bookmark),
            lastPageRead = chapters.maxOf(ChapterItem::lastPageRead),
            dateFetch = chapters.maxOf(ChapterItem::dateFetch),
            dateUpload = firstPositive(chapters.map(ChapterItem::dateUpload)),
            chapterNumber = chapters.firstOrNull { it.chapterNumber != -1f }?.chapterNumber ?: primary.chapterNumber,
            lastModifiedAt = chapters.maxOf(ChapterItem::lastModifiedAt),
            thumbnailUrl = firstText(chapters.map(ChapterItem::thumbnailUrl)),
        )
    }

    private fun mergeEpisode(episodes: List<EpisodeItem>, mediaId: Long, id: Long): EpisodeItem {
        val primary = episodes.first()
        return primary.copy(
            id = id,
            mediaId = mediaId,
            name = firstText(episodes.map(EpisodeItem::name)).orEmpty(),
            scanlator = firstText(episodes.map(EpisodeItem::scanlator)),
            read = episodes.any(EpisodeItem::read),
            bookmark = episodes.any(EpisodeItem::bookmark),
            lastPageRead = episodes.maxOf(EpisodeItem::lastPageRead),
            dateFetch = episodes.maxOf(EpisodeItem::dateFetch),
            dateUpload = firstPositive(episodes.map(EpisodeItem::dateUpload)),
            chapterNumber = episodes.firstOrNull { it.chapterNumber != -1f }?.chapterNumber ?: primary.chapterNumber,
            lastModifiedAt = episodes.maxOf(EpisodeItem::lastModifiedAt),
            thumbnailUrl = firstText(episodes.map(EpisodeItem::thumbnailUrl)),
            seen = episodes.any(EpisodeItem::seen),
            lastSecondSeen = episodes.maxOf(EpisodeItem::lastSecondSeen),
            totalSeconds = episodes.maxOf(EpisodeItem::totalSeconds),
            fillermark = episodes.any(EpisodeItem::fillermark),
            summary = firstText(episodes.map(EpisodeItem::summary)),
            previewUrl = firstText(episodes.map(EpisodeItem::previewUrl)),
            seasonParentId = episodes.firstNotNullOfOrNull(EpisodeItem::seasonParentId),
        )
    }

    private fun mergeTracking(records: List<LocatedMedia>, mediaId: Long): List<TrackingRecord> =
        records.flatMap { it.media.tracking }.groupBy { it.syncId to it.libraryId }.values.map { rows ->
            val primary = rows.first()
            val mostProgressed = rows.maxByOrNull(TrackingRecord::lastProgress) ?: primary
            primary.copy(
                mediaId = mediaId,
                trackingUrl = firstText(rows.map(TrackingRecord::trackingUrl)).orEmpty(),
                title = firstText(rows.map(TrackingRecord::title)).orEmpty(),
                lastProgress = mostProgressed.lastProgress,
                totalUnits = rows.maxOf(TrackingRecord::totalUnits),
                score = if (mostProgressed.score != 0f) mostProgressed.score else rows.firstOrNull { it.score != 0f }?.score ?: primary.score,
                status = if (mostProgressed.status != 0) mostProgressed.status else rows.firstOrNull { it.status != 0 }?.status ?: primary.status,
                startedDate = earliestPositive(rows.map(TrackingRecord::startedDate)),
                finishedDate = rows.maxOf(TrackingRecord::finishedDate),
            )
        }

    private fun mergeHistory(
        records: List<LocatedMedia>,
        mediaId: Long,
        chapterAliases: Map<UnitAlias, Long>,
        episodeAliases: Map<UnitAlias, Long>,
    ): List<ReadingHistory> {
        val rows = records.flatMap { (backupIndex, media) ->
            media.history.map { history ->
                val alias = UnitAlias(backupIndex, media.item.id, history.chapterOrEpisodeId)
                val aliases = if (history.mediaType == MediaType.MANGA) chapterAliases else episodeAliases
                val unitId = aliases[alias]
                    ?: history.chapterOrEpisodeId
                history.copy(mediaId = mediaId, chapterOrEpisodeId = unitId)
            }
        }
        return rows.groupBy { Triple(it.mediaType, it.chapterOrEpisodeId, it.mediaId) }.values.map { histories ->
            val readDurationMs = histories
                .groupBy(ReadingHistory::lastReadEpochMs)
                .values
                .map { sameSession -> sameSession.maxOf(ReadingHistory::readDurationMs) }
                .fold(0L) { sum, duration -> saturatedAdd(sum, duration) }
            histories.first().copy(
                lastReadEpochMs = histories.maxOf(ReadingHistory::lastReadEpochMs),
                readDurationMs = readDurationMs,
            )
        }
    }

    private fun mergeSources(backups: List<FolioBackup>, anime: Boolean): List<BackupSource> {
        val result = linkedMapOf<Long, BackupSource>()
        backups.flatMap { if (anime) it.animeSources else it.sources }.forEach { source ->
            result.putIfAbsent(normalizeSourceId(source.id), source.copy(id = normalizeSourceId(source.id)))
        }
        return result.values.toList()
    }

    private fun mergeExtensions(backups: List<FolioBackup>): List<BackupExtension> =
        backups.flatMap(FolioBackup::extensions).groupBy(BackupExtension::packageName).values.map { rows ->
            rows.first().copy(apk = rows.firstNotNullOfOrNull(BackupExtension::apk))
        }

    private fun mergeExtensionStores(stores: List<BackupExtensionStore>): List<BackupExtensionStore> =
        stores.groupBy(BackupExtensionStore::url).values.map { rows ->
            val first = rows.first()
            first.copy(
                shortName = firstText(rows.map(BackupExtensionStore::shortName)),
                website = firstText(rows.map(BackupExtensionStore::website)),
                signingKeyFingerprint = firstText(rows.map(BackupExtensionStore::signingKeyFingerprint)),
            )
        }

    private fun mergePreferences(preferences: List<BackupPreference>): List<BackupPreference> {
        val result = linkedMapOf<String, BackupPreference>()
        preferences.forEach { result.putIfAbsent(it.key, it) }
        return result.values.toList()
    }

    private fun mergeSourcePreferences(rows: List<Pair<Int, BackupSourcePreferences>>): List<BackupSourcePreferences> {
        val grouped = linkedMapOf<Long, MutableList<Pair<Int, BackupSourcePreferences>>>()
        rows.forEach { (index, row) ->
            grouped.getOrPut(normalizeSourceId(row.sourceId), ::mutableListOf).add(index to row)
        }
        return grouped.map { (sourceId, indexedRows) ->
            val values = linkedMapOf<String, BackupPreference>()
            indexedRows.flatMap { it.second.values }.forEach { values.putIfAbsent(it.key, it) }
            BackupSourcePreferences(sourceId, values.values.toList())
        }
    }

    private fun mergeCategories(backups: List<FolioBackup>, anime: Boolean, idOffset: Long = 0): CategoryMerge {
        val categoriesByKey = linkedMapOf<String, Category>()
        val oldIds = mutableListOf<Map<Long, String>>()
        backups.forEachIndexed { backupIndex, backup ->
            val idToName = linkedMapOf<Long, String>()
            val sourceCategories = if (anime) backup.animeCategories else backup.categories
            sourceCategories.sortedBy(Category::order).forEach { category ->
                val key = categoryKey(category.name)
                categoriesByKey.putIfAbsent(key, category)
                idToName[category.id] = key
            }
            backup.media.filter { (it.item.mediaType == MediaType.ANIME) == anime }
                .flatMap(BackupMedia::categoryIds).forEach { oldId ->
                    if (oldId !in idToName) {
                        val key = "recovered:$backupIndex:$oldId"
                        categoriesByKey.putIfAbsent(key, Category(oldId, "Category $oldId"))
                        idToName[oldId] = key
                    }
                }
            oldIds += idToName
        }
        val categoryIdByKey = categoriesByKey.keys.withIndex().associate { (index, key) -> key to index.toLong() + idOffset }
        val merged = categoriesByKey.entries.mapIndexed { index, (_, category) ->
            category.copy(id = index.toLong() + idOffset, order = index + idOffset.toInt())
        }
        val idByBackupAndCategory = oldIds.flatMapIndexed { backupIndex, map ->
            map.map { (oldId, key) -> (backupIndex to oldId) to categoryIdByKey.getValue(key) }
        }.toMap()
        return CategoryMerge(merged, idByBackupAndCategory)
    }

    private fun groupChapters(records: List<LocatedMedia>): List<Pair<String, List<LocatedChapter>>> {
        val groups = linkedMapOf<String, MutableList<LocatedChapter>>()
        records.forEach { (backupIndex, media) ->
            media.chapters.forEach { chapter ->
                val key = chapter.url.takeIf(String::isNotBlank)?.let { "url:$it" } ?: "id:${chapter.id}"
                groups.getOrPut(key, ::mutableListOf).add(LocatedChapter(backupIndex, media.item.id, chapter))
            }
        }
        return groups.map { it.key to it.value }
    }

    private fun groupEpisodes(records: List<LocatedMedia>): List<Pair<String, List<LocatedEpisode>>> {
        val groups = linkedMapOf<String, MutableList<LocatedEpisode>>()
        records.forEach { (backupIndex, media) ->
            media.episodes.forEach { episode ->
                val key = episode.url.takeIf(String::isNotBlank)?.let { "url:$it" } ?: "id:${episode.id}"
                groups.getOrPut(key, ::mutableListOf).add(LocatedEpisode(backupIndex, media.item.id, episode))
            }
        }
        return groups.map { it.key to it.value }
    }

    private fun uniqueId(preferred: Long, seed: String, used: MutableSet<Long>): Long {
        if (used.add(preferred)) return preferred
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        var candidate = ByteBuffer.wrap(digest, 0, Long.SIZE_BYTES).long
        while (!used.add(candidate)) candidate++
        return candidate
    }

    private fun firstText(values: List<String?>): String? = values.firstOrNull { !it.isNullOrBlank() }
    private fun firstNonZero(values: List<Int>): Int = values.firstOrNull { it != 0 } ?: 0
    private fun firstNonZero(values: List<Long>): Long = values.firstOrNull { it != 0L } ?: 0L
    private fun firstNonZeroFloat(values: List<Float>): Float = values.firstOrNull { it != 0f } ?: 0f
    private fun earliestPositive(values: List<Long>): Long =
        values.filter { it > 0 }.minOrNull() ?: values.firstOrNull() ?: 0
    private fun firstPositive(values: List<Long>): Long = values.firstOrNull { it > 0 } ?: values.firstOrNull() ?: 0
    private fun categoryKey(name: String): String = name.trim().lowercase(Locale.ROOT)

    private fun saturatedAdd(first: Long, second: Long): Long = when {
        second > 0 && first > Long.MAX_VALUE - second -> Long.MAX_VALUE
        second < 0 && first < Long.MIN_VALUE - second -> Long.MIN_VALUE
        else -> first + second
    }

    private data class MediaKey(val mediaType: MediaType, val sourceId: Long, val url: String)
    private data class MediaAlias(val backupIndex: Int, val mediaId: Long)
    private data class LocatedMedia(val backupIndex: Int, val media: BackupMedia)
    private data class MediaPlan(val records: List<LocatedMedia>, val id: Long, val item: MediaItem)
    private data class LocatedChapter(val backupIndex: Int, val mediaId: Long, val chapter: ChapterItem)
    private data class LocatedEpisode(val backupIndex: Int, val mediaId: Long, val episode: EpisodeItem)
    private data class UnitAlias(val backupIndex: Int, val mediaId: Long, val unitId: Long)
    private data class CategoryMerge(
        val categories: List<Category>,
        val idByBackupAndCategory: Map<Pair<Int, Long>, Long>,
    )
    private data class AnimeMetadata(
        val backgroundUrl: String? = null,
        val seasonFlags: Int = 0,
        val seasonNumber: Float = 0f,
        val seasonSourceOrder: Long = 0,
        val fetchType: Int = 0,
    )
    private data class MediaFields(
        val id: Long,
        val sourceId: Long,
        val url: String,
        val title: String,
        val artist: String?,
        val author: String?,
        val description: String?,
        val genres: List<String>,
        val status: Int,
        val thumbnailUrl: String?,
        val favorite: Boolean,
        val dateAdded: Long,
        val favoriteModifiedAt: Long,
        val lastModifiedAt: Long,
        val viewerFlags: Int,
        val chapterFlags: Int,
        val updateStrategy: Int,
        val initialized: Boolean,
        val notes: String?,
        val memoJson: String?,
        val nextUpdate: Long,
        val contentRating: String?,
        val excludedScanlators: Set<String>,
    )
}
