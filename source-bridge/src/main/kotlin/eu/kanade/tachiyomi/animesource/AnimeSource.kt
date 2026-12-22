package eu.kanade.tachiyomi.animesource

import eu.kanade.tachiyomi.animesource.model.AnimePage
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.Video

interface AnimeSource {
    val id: Long
    val name: String
    val lang: String get() = ""
    val language: String get() = lang.ifBlank { "und" }
    suspend fun getPopularAnime(page: Int): AnimePage
    suspend fun getLatestUpdates(page: Int): AnimePage
    suspend fun getSearchAnime(page: Int, query: String, filters: List<Any>): AnimePage
    suspend fun getAnimeDetails(anime: SAnime): SAnime
    suspend fun getEpisodeList(anime: SAnime): List<SEpisode>
    suspend fun getVideoList(episode: SEpisode): List<Video>
}
