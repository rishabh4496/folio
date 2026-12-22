package eu.kanade.tachiyomi.animesource.model

import eu.kanade.tachiyomi.source.model.ContentRating
import java.io.Serializable

interface SAnime : Serializable {
    var url: String
    var title: String
    var altTitles: List<String>
    var thumbnail_url: String?
    var artist: String?
    var author: String?
    var description: String?
    var genre: String?
    var genres: List<String>
    var status: Int
    var contentRating: ContentRating?
    companion object { @JvmStatic fun create(): SAnime = SAnimeImpl() }
}

data class SAnimeImpl(
    override var url: String = "",
    override var title: String = "",
    override var altTitles: List<String> = emptyList(),
    override var thumbnail_url: String? = null,
    override var artist: String? = null,
    override var author: String? = null,
    override var description: String? = null,
    override var genre: String? = null,
    override var genres: List<String> = emptyList(),
    override var status: Int = 0,
    override var contentRating: ContentRating? = null,
) : SAnime

interface SEpisode : Serializable {
    var url: String
    var name: String
    var thumbnail_url: String?
    var summary: String?
    var episode_number: Float
    var date_upload: Long
    companion object { @JvmStatic fun create(): SEpisode = SEpisodeImpl() }
}

data class SEpisodeImpl(
    override var url: String = "",
    override var name: String = "",
    override var thumbnail_url: String? = null,
    override var summary: String? = null,
    override var episode_number: Float = -1f,
    override var date_upload: Long = 0,
) : SEpisode

data class AnimePage(val anime: List<SAnime>, val hasNextPage: Boolean)
data class Video(val url: String, val quality: String = "", val videoUrl: String = url, val headers: Map<String, String> = emptyMap(), val resolution: Int = 0, val subtitleTracks: List<Track> = emptyList())
data class Track(val url: String, val language: String, val title: String = "", val type: String = "sub")
data class Hoster(val name: String, val url: String)
