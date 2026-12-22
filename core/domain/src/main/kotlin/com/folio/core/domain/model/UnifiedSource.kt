package com.folio.core.domain.model

enum class SourceKind { BUILT_IN_MANGA, BUILT_IN_ANIME, MIHON_MANGA, ANIYOMI_ANIME, LOCAL, CUSTOM }

enum class SourceContentRating { SAFE, SUGGESTIVE, ADULT, MIXED }

data class UnifiedSourceDescriptor(
    val id: Long,
    val name: String,
    val language: String,
    val mediaType: MediaType,
    val kind: SourceKind,
    val contentRating: SourceContentRating = SourceContentRating.SAFE,
    val enabled: Boolean = true,
    val origin: String? = null,
)

data class SourceSearchRequest(
    val query: String = "",
    val page: Int = 1,
    val filters: Map<String, String> = emptyMap(),
) {
    init {
        require(page > 0)
    }
}

data class SourcePage(val url: String, val previewUrl: String? = null, val headers: Map<String, String> = emptyMap())

data class EpisodeStream(
    val url: String,
    val mimeType: String? = null,
    val referer: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

interface UnifiedMangaSource {
    val descriptor: UnifiedSourceDescriptor
    suspend fun search(request: SourceSearchRequest): List<MangaItem>
    suspend fun details(item: MangaItem): MangaItem
    suspend fun chapters(item: MangaItem): List<ChapterItem>
    suspend fun pages(item: MangaItem, chapter: ChapterItem): List<SourcePage>
    suspend fun filterOptions(): Map<String, List<String>> = emptyMap()
}

interface UnifiedAnimeSource {
    val descriptor: UnifiedSourceDescriptor
    suspend fun search(request: SourceSearchRequest): List<AnimeItem>
    suspend fun details(item: AnimeItem): AnimeItem
    suspend fun episodes(item: AnimeItem): List<EpisodeItem>
    suspend fun streams(item: AnimeItem, episode: EpisodeItem): List<EpisodeStream>
    suspend fun filterOptions(): Map<String, List<String>> = emptyMap()
}
