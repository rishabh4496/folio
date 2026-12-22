package eu.kanade.tachiyomi.source.model

import java.io.Serializable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable as KotlinSerializable
import kotlinx.serialization.Transient

interface SManga : Serializable {
    var url: String
    var title: String
    var altTitles: List<String>
    var thumbnail_url: String?
    var banner: String?
    var artist: String?
    var author: String?
    var status: Int
    var language: String?
    var originalLanguage: String?
    var description: String?
    var genre: String?
    var genres: List<String>
    var contentRating: ContentRating?
    var rating: Float?

    companion object {
        @JvmStatic
        fun create(): SManga = SMangaImpl()
    }
}

data class SMangaImpl(
    override var url: String = "",
    override var title: String = "",
    override var altTitles: List<String> = emptyList(),
    override var thumbnail_url: String? = null,
    override var banner: String? = null,
    override var artist: String? = null,
    override var author: String? = null,
    override var status: Int = 0,
    override var language: String? = null,
    override var originalLanguage: String? = null,
    override var description: String? = null,
    override var genre: String? = null,
    override var genres: List<String> = emptyList(),
    override var contentRating: ContentRating? = null,
    override var rating: Float? = null,
) : SManga

enum class ContentRating { SAFE, SUGGESTIVE, ADULT }

interface SChapter : Serializable {
    var url: String
    var name: String
    var thumbnail: String?
    var volume: String?
    var chapter_number: Float
    var number: String?
    var scanlator: String?
    var scanlators: List<String>
    var date_upload: Long
    var language: String?

    companion object {
        @JvmStatic
        fun create(): SChapter = SChapterImpl()
    }
}

data class SChapterImpl(
    override var url: String = "",
    override var name: String = "",
    override var thumbnail: String? = null,
    override var volume: String? = null,
    override var chapter_number: Float = -1f,
    override var number: String? = null,
    override var scanlator: String? = null,
    override var scanlators: List<String> = emptyList(),
    override var date_upload: Long = 0,
    override var language: String? = null,
) : SChapter

@KotlinSerializable
open class Page(
    val index: Int,
    val url: String = "",
    var imageUrl: String? = null,
    @Transient var uri: android.net.Uri? = null,
) : eu.kanade.tachiyomi.network.ProgressListener {
    val number: Int get() = index + 1
    @Transient private val _statusFlow = MutableStateFlow<State>(State.Queue)
    @Transient val statusFlow: StateFlow<State> = _statusFlow.asStateFlow()
    @Transient private val _progressFlow = MutableStateFlow(0)
    @Transient val progressFlow: StateFlow<Int> = _progressFlow.asStateFlow()
    var progress: Int
        get() = _progressFlow.value
        set(value) { _progressFlow.value = value }
    var status: State
        get() = _statusFlow.value
        set(value) { _statusFlow.value = value }

    override fun update(bytesRead: Long, contentLength: Long, done: Boolean) {
        progress = if (contentLength > 0) (100 * bytesRead / contentLength).toInt() else -1
    }

    sealed interface State {
        data object Queue : State
        data object LoadPage : State
        data object DownloadImage : State
        data object Ready : State
        data class Error(val error: Throwable) : State
    }
}
data class MangasPage(val mangas: List<SManga>, val hasNextPage: Boolean)
data class FilterList(val filters: List<Filter<*>> = emptyList())
open class Filter<T>(val name: String, var state: T)
data class SMangaUpdate(val manga: SManga, val chapters: List<SChapter>)
