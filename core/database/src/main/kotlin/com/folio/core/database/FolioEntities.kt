package com.folio.core.database

import androidx.room.*
import com.folio.core.domain.model.MediaType

@Entity(
    tableName = "media",
    indices = [
        Index(value = ["mediaType", "sourceId", "url"], unique = true),
        Index(value = ["id", "mediaType"], unique = true),
    ],
)
data class MediaEntity(
    @PrimaryKey val id: Long,
    val mediaType: MediaType,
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
    @ColumnInfo(defaultValue = "NULL") val backgroundUrl: String? = null,
    @ColumnInfo(defaultValue = "0") val seasonFlags: Int = 0,
    @ColumnInfo(defaultValue = "0.0") val seasonNumber: Float = 0f,
    @ColumnInfo(defaultValue = "0") val seasonSourceOrder: Long = 0,
    @ColumnInfo(defaultValue = "0") val fetchType: Int = 0,
    @ColumnInfo(defaultValue = "NULL") val parentId: Long? = null,
)

@Fts4(contentEntity = MediaEntity::class)
@Entity(tableName = "media_fts")
data class MediaFtsEntity(
    val title: String,
    val artist: String?,
    val author: String?,
    val description: String?,
    val genres: String?,
)

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id", "mediaType"],
            childColumns = ["mediaId", "mediaType"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["mediaId", "mediaType"]), Index(value = ["mediaId", "sourceOrder"])],
)
data class ChapterEntity(
    @PrimaryKey val id: Long,
    val mediaId: Long,
    val mediaType: MediaType = MediaType.MANGA,
    val url: String,
    val name: String,
    val scanlator: String?,
    val read: Boolean,
    val bookmark: Boolean,
    val lastPageRead: Int,
    val dateFetch: Long,
    val dateUpload: Long,
    val chapterNumber: Float,
    val sourceOrder: Long,
    val lastModifiedAt: Long,
    val thumbnailUrl: String?,
)

@Entity(
    tableName = "episodes",
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id", "mediaType"],
            childColumns = ["mediaId", "mediaType"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["mediaId", "mediaType"]), Index(value = ["mediaId", "sourceOrder"])],
)
data class EpisodeEntity(
    @PrimaryKey val id: Long,
    val mediaId: Long,
    val mediaType: MediaType = MediaType.ANIME,
    val url: String,
    val name: String,
    val scanlator: String?,
    val read: Boolean,
    val bookmark: Boolean,
    val lastPageRead: Int,
    val dateFetch: Long,
    val dateUpload: Long,
    val chapterNumber: Float,
    val sourceOrder: Long,
    val lastModifiedAt: Long,
    val thumbnailUrl: String?,
    val seen: Boolean,
    val lastSecondSeen: Long,
    val totalSeconds: Long,
    val fillermark: Boolean,
    val summary: String?,
    val previewUrl: String?,
    val seasonParentId: Long?,
)

@Entity(tableName = "categories")
data class CategoryEntity(@PrimaryKey val id: Long, val name: String, val order: Int, val flags: Int)

@Entity(
    tableName = "media_category_cross_ref",
    primaryKeys = ["mediaId", "mediaType", "categoryId"],
    foreignKeys = [
        ForeignKey(MediaEntity::class, ["id", "mediaType"], ["mediaId", "mediaType"], onDelete = ForeignKey.CASCADE),
        ForeignKey(CategoryEntity::class, ["id"], ["categoryId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("categoryId")],
)
data class MediaCategoryCrossRefEntity(val mediaId: Long, val mediaType: MediaType, val categoryId: Long)

@Entity(
    tableName = "reading_history",
    primaryKeys = ["mediaId", "mediaType", "chapterOrEpisodeId"],
    foreignKeys = [
        ForeignKey(MediaEntity::class, ["id", "mediaType"], ["mediaId", "mediaType"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("chapterOrEpisodeId")],
)
data class ReadingHistoryEntity(
    val mediaId: Long,
    val mediaType: MediaType,
    val chapterOrEpisodeId: Long,
    val lastReadEpochMs: Long,
    val readDurationMs: Long,
)

@Entity(
    tableName = "tracking_records",
    primaryKeys = ["syncId", "libraryId", "mediaId"],
    foreignKeys = [
        ForeignKey(MediaEntity::class, ["id"], ["mediaId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("mediaId")],
)
data class TrackingRecordEntity(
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

@Entity(tableName = "extension_repos")
data class ExtensionRepoEntity(
    @PrimaryKey val id: Long,
    val url: String,
    val name: String,
    val enabled: Boolean,
    @ColumnInfo(defaultValue = "'CUSTOM'") val type: String = "CUSTOM",
    @ColumnInfo(defaultValue = "0") val isBuiltInDefault: Boolean = false,
    val signingKeyFingerprint: String?,
)

@Entity(tableName = "source_visual_presets", primaryKeys = ["sourceId", "mediaType"])
data class SourceVisualPresetEntity(val sourceId: Long, val mediaType: MediaType, val settingsJson: String)

@Entity(tableName = "global_tag_blacklist")
data class GlobalTagBlacklistEntity(@PrimaryKey val tag: String)
