package com.folio.core.domain.model

enum class ReadingUnitSort { SOURCE_ORDER, CHAPTER_NUMBER, UPLOAD_DATE }

sealed interface ReadingUnit {
    val id: Long
    val mediaId: Long
    val url: String
    val name: String
    val scanlator: String?
    val read: Boolean
    val bookmark: Boolean
    val lastPageRead: Int
    val dateFetch: Long
    val dateUpload: Long
    val chapterNumber: Float
    val sourceOrder: Long
    val lastModifiedAt: Long
    val thumbnailUrl: String?
}

data class ChapterItem(
    override val id: Long,
    override val mediaId: Long,
    override val url: String,
    override val name: String,
    override val scanlator: String? = null,
    override val read: Boolean = false,
    override val bookmark: Boolean = false,
    override val lastPageRead: Int = 0,
    override val dateFetch: Long = 0,
    override val dateUpload: Long = 0,
    override val chapterNumber: Float = -1f,
    override val sourceOrder: Long = 0,
    override val lastModifiedAt: Long = 0,
    override val thumbnailUrl: String? = null,
) : ReadingUnit

data class EpisodeItem(
    override val id: Long,
    override val mediaId: Long,
    override val url: String,
    override val name: String,
    override val scanlator: String? = null,
    override val read: Boolean = false,
    override val bookmark: Boolean = false,
    override val lastPageRead: Int = 0,
    override val dateFetch: Long = 0,
    override val dateUpload: Long = 0,
    override val chapterNumber: Float = -1f,
    override val sourceOrder: Long = 0,
    override val lastModifiedAt: Long = 0,
    override val thumbnailUrl: String? = null,
    val seen: Boolean = false,
    val lastSecondSeen: Long = 0,
    val totalSeconds: Long = 0,
    val fillermark: Boolean = false,
    val summary: String? = null,
    val previewUrl: String? = null,
    val seasonParentId: Long? = null,
) : ReadingUnit

data class Category(val id: Long, val name: String, val order: Int = 0, val flags: Int = 0)

data class ReadingHistory(
    val mediaId: Long,
    val chapterOrEpisodeId: Long,
    val lastReadEpochMs: Long,
    val readDurationMs: Long,
    val mediaType: MediaType,
)

data class TrackingRecord(
    val syncId: Long,
    val libraryId: Long,
    val mediaId: Long,
    val trackingUrl: String,
    val title: String,
    val lastProgress: Float,
    val totalUnits: Int,
    val score: Float,
    val status: Int,
    val startedDate: Long,
    val finishedDate: Long,
)

enum class ExtensionRepoType { MANGA_MIHON, ANIME_ANIYOMI, CUSTOM }

data class ExtensionRepo(
    val id: Long,
    val url: String,
    val name: String,
    val enabled: Boolean = true,
    val type: ExtensionRepoType = ExtensionRepoType.CUSTOM,
    val isBuiltInDefault: Boolean = false,
    val signingKeyFingerprint: String? = null,
)

data class SourceVisualPreset(val sourceId: Long, val mediaType: MediaType, val settingsJson: String)

data class GlobalTagBlacklist(val tag: String)

fun mergeChapterProgress(current: ChapterItem, incoming: ChapterItem): ChapterItem =
    incoming.copy(
        read = current.read || incoming.read,
        lastPageRead = maxOf(current.lastPageRead, incoming.lastPageRead),
        lastModifiedAt = maxOf(current.lastModifiedAt, incoming.lastModifiedAt),
    )

fun mergeEpisodeProgress(current: EpisodeItem, incoming: EpisodeItem): EpisodeItem =
    incoming.copy(
        read = current.read || incoming.read,
        lastPageRead = maxOf(current.lastPageRead, incoming.lastPageRead),
        seen = current.seen || incoming.seen,
        lastSecondSeen = maxOf(current.lastSecondSeen, incoming.lastSecondSeen),
        totalSeconds = maxOf(current.totalSeconds, incoming.totalSeconds),
        lastModifiedAt = maxOf(current.lastModifiedAt, incoming.lastModifiedAt),
    )
