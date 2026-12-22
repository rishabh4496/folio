package com.folio.core.domain.model

enum class MediaType { MANGA, ANIME }

sealed interface MediaItem {
    val id: Long
    val sourceId: Long
    val url: String
    val title: String
    val artist: String?
    val author: String?
    val description: String?
    val genres: List<String>
    val status: Int
    val thumbnailUrl: String?
    val favorite: Boolean
    val dateAdded: Long
    val favoriteModifiedAt: Long
    val lastModifiedAt: Long
    val viewerFlags: Int
    val chapterFlags: Int
    val updateStrategy: Int
    val initialized: Boolean
    val notes: String?
    val memoJson: String?
    val nextUpdate: Long
    val contentRating: String?
    val excludedScanlators: Set<String>
    val mediaType: MediaType
}

data class MangaItem(
    override val id: Long,
    override val sourceId: Long,
    override val url: String,
    override val title: String,
    override val artist: String? = null,
    override val author: String? = null,
    override val description: String? = null,
    override val genres: List<String> = emptyList(),
    override val status: Int = 0,
    override val thumbnailUrl: String? = null,
    override val favorite: Boolean = false,
    override val dateAdded: Long = 0,
    override val favoriteModifiedAt: Long = 0,
    override val lastModifiedAt: Long = 0,
    override val viewerFlags: Int = 0,
    override val chapterFlags: Int = 0,
    override val updateStrategy: Int = 0,
    override val initialized: Boolean = false,
    override val notes: String? = null,
    override val memoJson: String? = null,
    override val nextUpdate: Long = 0,
    override val contentRating: String? = null,
    override val excludedScanlators: Set<String> = emptySet(),
) : MediaItem {
    override val mediaType = MediaType.MANGA
}

data class AnimeItem(
    override val id: Long,
    override val sourceId: Long,
    override val url: String,
    override val title: String,
    override val artist: String? = null,
    override val author: String? = null,
    override val description: String? = null,
    override val genres: List<String> = emptyList(),
    override val status: Int = 0,
    override val thumbnailUrl: String? = null,
    override val favorite: Boolean = false,
    override val dateAdded: Long = 0,
    override val favoriteModifiedAt: Long = 0,
    override val lastModifiedAt: Long = 0,
    override val viewerFlags: Int = 0,
    override val chapterFlags: Int = 0,
    override val updateStrategy: Int = 0,
    override val initialized: Boolean = false,
    override val notes: String? = null,
    override val memoJson: String? = null,
    override val nextUpdate: Long = 0,
    override val contentRating: String? = null,
    override val excludedScanlators: Set<String> = emptySet(),
    val backgroundUrl: String? = null,
    val seasonFlags: Int = 0,
    val seasonNumber: Float = 0f,
    val seasonSourceOrder: Long = 0,
    val fetchType: Int = 0,
    val parentId: Long? = null,
) : MediaItem {
    override val mediaType = MediaType.ANIME
}
