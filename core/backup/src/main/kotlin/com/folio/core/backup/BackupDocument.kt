package com.folio.core.backup

import com.folio.core.domain.model.*

data class FolioBackup(
    val media: List<BackupMedia> = emptyList(),
    val categories: List<Category> = emptyList(),
    val animeCategories: List<Category> = emptyList(),
    val sources: List<BackupSource> = emptyList(),
    val animeSources: List<BackupSource> = emptyList(),
    val extensionStores: List<BackupExtensionStore> = emptyList(),
    val animeExtensionStores: List<BackupExtensionStore> = emptyList(),
    val extensions: List<BackupExtension> = emptyList(),
    val preferences: List<BackupPreference> = emptyList(),
    val sourcePreferences: List<BackupSourcePreferences> = emptyList(),
    val savedSearches: List<String> = emptyList(),
    val feeds: List<String> = emptyList(),
    val customButtons: List<BackupCustomButton> = emptyList(),
    val brokenSources: List<ByteArray> = emptyList(),
    val isLegacyAnimeFormat: Boolean = false,
)

data class BackupMedia(
    val item: MediaItem,
    val chapters: List<ChapterItem> = emptyList(),
    val episodes: List<EpisodeItem> = emptyList(),
    val categoryIds: Set<Long> = emptySet(),
    val tracking: List<TrackingRecord> = emptyList(),
    val history: List<ReadingHistory> = emptyList(),
    val backgroundUrl: String? = null,
    val seasonFlags: Int = 0,
    val seasonNumber: Float = 0f,
    val seasonSourceOrder: Long = 0,
    val fetchType: Int = 0,
    val parentId: Long? = null,
)

data class BackupSource(val id: Long, val name: String, val language: String = "und")

data class BackupExtensionStore(
    val url: String,
    val name: String,
    val type: String = "MANGA_MIHON",
    val shortName: String? = null,
    val website: String? = null,
    val signingKeyFingerprint: String? = null,
)

data class BackupPreference(val key: String, val value: String)

data class BackupSourcePreferences(val sourceId: Long, val values: List<BackupPreference>)

data class BackupExtension(val packageName: String, val apk: ByteArray? = null)

data class BackupCustomButton(val name: String, val script: String, val position: Int = 0)

enum class ExportTargetProfile {
    FOLIO_UNIVERSAL,
    MIHON,
    KOMIKKU,
    TACHIYOMI_SY,
    YOKAI_J2K,
    ANIYOMI_ANIMETAIL,
    ANIKKU,
    KOTATSU_ZIP,
}

data class RestoreProgress(val completed: Int, val total: Int, val message: String)

data class KotatsuImportSummary(
    val importedMedia: Int,
    val unmatchedSources: List<String>,
    val entriesNeedingChapterRefresh: List<String>,
)
