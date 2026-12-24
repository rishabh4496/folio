package com.folio.source.parsers

import android.content.Context
import android.graphics.Bitmap as AndroidBitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect as AndroidRect
import android.webkit.WebView
import android.webkit.WebViewClient
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.SourceContentRating
import com.folio.core.domain.model.SourceKind
import com.folio.core.domain.model.SourcePage
import com.folio.core.domain.model.SourceSearchRequest
import com.folio.core.domain.model.UnifiedMangaSource
import com.folio.core.domain.model.UnifiedSourceDescriptor
import com.folio.core.network.FolioNetworkConfig
import com.folio.core.network.PersistentCookieJar
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import org.koitharu.kotatsu.parsers.DirectParsersAccess
import org.koitharu.kotatsu.parsers.MangaLoaderContext
import org.koitharu.kotatsu.parsers.MangaParser
import org.koitharu.kotatsu.parsers.ParsersBundle
import org.koitharu.kotatsu.parsers.bitmap.Bitmap
import org.koitharu.kotatsu.parsers.bitmap.Rect
import org.koitharu.kotatsu.parsers.config.ConfigKey
import org.koitharu.kotatsu.parsers.config.MangaSourceConfig
import org.koitharu.kotatsu.parsers.model.ContentRating
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.parsers.model.ParserMangaSource
import org.koitharu.kotatsu.parsers.model.SortOrder

@Singleton
class BuiltInParserRegistry @Inject constructor(
    @ApplicationContext context: Context,
    private val bundles: ParserBundleProvider,
    private val loaderContext: FolioMangaLoaderContext,
) {
    private val preferences = context.getSharedPreferences("folio_parser_sources", Context.MODE_PRIVATE)
    private val deviceLanguage = Locale.getDefault().language
    private val revision = MutableStateFlow(0)
    val changes: StateFlow<Int> = revision.asStateFlow()

    @OptIn(DirectParsersAccess::class)
    fun allSources(includeAdult: Boolean = false): List<UnifiedMangaSource> = bundles.current.sources.map { source ->
        val id = SourceIdMapper.forKotatsu(source.name)
        val rating = sourceContentRating(source.contentType)
        val defaultEnabled = isEnabledByDefault(source.locale, deviceLanguage)
        ParserMangaSourceAdapter(
            source = source,
            sourceId = id,
            loaderContext = loaderContext,
            sourceEnabled = preferences.getBoolean(sourcePreferenceKey(source.name), defaultEnabled) &&
                !source.isBroken && (includeAdult || rating != SourceContentRating.ADULT),
            includeAdult = includeAdult,
        )
    }

    fun find(sourceId: Long, includeAdult: Boolean = false): UnifiedMangaSource? =
        allSources(includeAdult).firstOrNull { it.descriptor.id == sourceId }

    @OptIn(DirectParsersAccess::class)
    fun setEnabled(sourceName: String, enabled: Boolean) {
        require(bundles.current.findSource(sourceName) != null) { "Unknown built-in source: $sourceName" }
        preferences.edit().putBoolean(sourcePreferenceKey(sourceName), enabled).apply()
        revision.value += 1
    }

    fun toggleEnabled(sourceName: String): Boolean {
        val currentlyEnabled = allSources(includeAdult = true).firstOrNull { it.descriptor.origin == "kotatsu:$sourceName" }?.descriptor?.enabled == true
        setEnabled(sourceName, !currentlyEnabled)
        return !currentlyEnabled
    }

    @OptIn(DirectParsersAccess::class)
    fun resetLanguageDefaults() {
        bundles.current.sources.forEach { preferences.edit().remove(sourcePreferenceKey(it.name)).apply() }
        revision.value += 1
    }

    private fun sourcePreferenceKey(name: String) = "source:$name"
}

private class ParserMangaSourceAdapter(
    private val source: ParserMangaSource,
    sourceId: Long,
    private val loaderContext: MangaLoaderContext,
    sourceEnabled: Boolean,
    includeAdult: Boolean,
) : UnifiedMangaSource {
    private val accessPolicy = ParserSourceAccessPolicy(sourceEnabled, includeAdult)
    override val descriptor = UnifiedSourceDescriptor(
        id = sourceId,
        name = source.title,
        language = source.locale,
        mediaType = MediaType.MANGA,
        kind = SourceKind.BUILT_IN_MANGA,
        contentRating = sourceContentRating(source.contentType),
        enabled = accessPolicy.enabled,
        origin = "kotatsu:${source.name}",
    )

    private val parser: MangaParser get() = loaderContext.parsers.newParser(source, loaderContext)

    override suspend fun search(request: SourceSearchRequest): List<MangaItem> {
        if (!accessPolicy.enabled) return emptyList()
        val currentParser = parser
        val options = currentParser.getFilterOptions()
        val filter = request.toParserFilter(options.availableTags)
        val sort = request.filters["sort"]?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() }
            ?.takeIf { it in currentParser.availableSortOrders }
            ?: currentParser.availableSortOrders.firstOrNull()
            ?: SortOrder.POPULARITY
        return currentParser.getList((request.page - 1) * 30, sort, filter)
            .filter { accessPolicy.canAccess(it.contentRating?.name) }
            .map { it.toDomain() }
    }

    override suspend fun details(item: MangaItem): MangaItem {
        accessPolicy.requireAccess(item.contentRating)
        val detailed = parser.getDetails(item.toParserManga())
        accessPolicy.requireAccess(detailed.contentRating?.name ?: item.contentRating)
        return detailed.toDomain().copy(
            favorite = item.favorite,
            dateAdded = item.dateAdded,
            favoriteModifiedAt = item.favoriteModifiedAt,
            lastModifiedAt = item.lastModifiedAt,
            viewerFlags = item.viewerFlags,
            chapterFlags = item.chapterFlags,
            updateStrategy = item.updateStrategy,
            initialized = true,
            notes = item.notes,
            memoJson = item.memoJson,
            nextUpdate = item.nextUpdate,
            excludedScanlators = item.excludedScanlators,
        )
    }

    override suspend fun chapters(item: MangaItem): List<ChapterItem> {
        accessPolicy.requireAccess(item.contentRating)
        val detailed = parser.getDetails(item.toParserManga())
        accessPolicy.requireAccess(detailed.contentRating?.name ?: item.contentRating)
        return detailed.chapters.orEmpty().mapIndexed { index, chapter -> chapter.toDomain(item.id, descriptor.id, index) }
    }

    override suspend fun pages(item: MangaItem, chapter: ChapterItem): List<SourcePage> {
        accessPolicy.requireAccess(item.contentRating)
        val currentParser = parser
        val detailed = currentParser.getDetails(item.toParserManga())
        accessPolicy.requireAccess(detailed.contentRating?.name ?: item.contentRating)
        val parserChapter = MangaChapter(
            id = chapter.id,
            title = chapter.name,
            number = chapter.chapterNumber,
            volume = 0,
            url = chapter.url,
            scanlator = chapter.scanlator,
            uploadDate = chapter.dateUpload,
            branch = null,
            source = source,
        )
        return currentParser.getPages(parserChapter).map { page ->
            SourcePage(currentParser.getPageUrl(page), page.preview, currentParser.getRequestHeaders().toMultimap().mapValues { it.value.joinToString(",") })
        }
    }

    override suspend fun filterOptions(): Map<String, List<String>> {
        val options = parser.getFilterOptions()
        return mapOf(
            "tags" to options.availableTags.map { "${it.key}|${it.title}" },
            "states" to options.availableStates.map { it.name },
            "contentRating" to options.availableContentRating.map { it.name },
            "types" to options.availableContentTypes.map { it.name },
            "demographics" to options.availableDemographics.map { it.name },
            "locales" to options.availableLocales.map(Locale::toLanguageTag),
        )
    }

    private fun Manga.toDomain(): MangaItem = MangaItem(
        id = SourceIdMapper.contentId(descriptor.id, url),
        sourceId = descriptor.id,
        url = url,
        title = title,
        author = authors.firstOrNull(),
        description = description,
        genres = tags.map { it.title },
        status = state?.ordinal ?: 0,
        thumbnailUrl = coverUrl,
        contentRating = (contentRating ?: descriptor.contentRating.toParserRating())?.name,
    )

    private fun MangaItem.toParserManga(): Manga = Manga(
        id = id,
        title = title,
        altTitles = emptySet(),
        url = url,
        publicUrl = url,
        rating = 0f,
        contentRating = contentRating?.let { runCatching { ContentRating.valueOf(it) }.getOrNull() },
        coverUrl = thumbnailUrl,
        tags = emptySet(),
        state = null,
        authors = listOfNotNull(author).toSet(),
        description = description,
        source = source,
    )

    private fun MangaChapter.toDomain(mediaId: Long, sourceId: Long, index: Int) = ChapterItem(
        id = SourceIdMapper.contentId(sourceId, url),
        mediaId = mediaId,
        url = url,
        name = title ?: deprecatedName(),
        scanlator = scanlator,
        dateUpload = uploadDate,
        chapterNumber = number,
        sourceOrder = index.toLong(),
    )

    @Suppress("DEPRECATION")
    private fun MangaChapter.deprecatedName(): String = name
}

internal class ParserSourceAccessPolicy(
    val enabled: Boolean,
    private val includeAdult: Boolean,
) {
    fun canAccess(contentRating: String?): Boolean = enabled &&
        (includeAdult || !contentRating.equals(ContentRating.ADULT.name, ignoreCase = true))

    fun requireAccess(contentRating: String?) {
        check(canAccess(contentRating)) { "Parser source is disabled or the item is blocked by content-rating preferences" }
    }
}

@Singleton
class FolioMangaLoaderContext @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val cookieStore: PersistentCookieJar,
    private val config: FolioNetworkConfig,
    private val bundles: ParserBundleProvider,
) : MangaLoaderContext() {
    private val challengeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override val httpClient: OkHttpClient get() = client
    override val cookieJar: CookieJar get() = cookieStore
    override val parsers: ParsersBundle get() = bundles.current
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override suspend fun evaluateJs(script: String): String? = evaluateJs("about:blank", script, 5_000)
    @Suppress("OVERRIDE_DEPRECATION")
    override suspend fun evaluateJs(baseUrl: String, script: String, timeout: Long): String? = withContext(Dispatchers.Main.immediate) {
        val scheme = runCatching { android.net.Uri.parse(baseUrl).scheme?.lowercase() }.getOrNull()
        require(baseUrl == "about:blank" || scheme == "http" || scheme == "https") {
            "Disallowed JS evaluation baseUrl scheme: $scheme"
        }
        withTimeoutOrNull(timeout) {
            suspendCancellableCoroutine { continuation ->
                val view = WebView(context)
                var evaluated = false
                view.settings.javaScriptEnabled = true
                view.settings.allowFileAccess = false
                view.settings.allowContentAccess = false
                @Suppress("DEPRECATION")
                view.settings.allowFileAccessFromFileURLs = false
                view.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        if (evaluated) return
                        evaluated = true
                        view.evaluateJavascript(script) { value ->
                            val decoded = value?.takeUnless { it == "null" }?.let { raw ->
                                runCatching { org.json.JSONTokener(raw).nextValue()?.toString() }.getOrNull()
                                    ?: raw.removeSurrounding("\"")
                            }
                            if (continuation.isActive) continuation.resume(decoded)
                            view.stopLoading()
                            view.destroy()
                        }
                    }
                }
                continuation.invokeOnCancellation {
                    view.post {
                        view.stopLoading()
                        view.destroy()
                    }
                }
                view.loadUrl(baseUrl)
            }
        }
    }

    override fun getConfig(source: org.koitharu.kotatsu.parsers.model.MangaSource): MangaSourceConfig = object : MangaSourceConfig {
        override fun <T> get(key: ConfigKey<T>): T {
            if (key is ConfigKey.UserAgent) {
                @Suppress("UNCHECKED_CAST")
                return config.userAgent as T
            }
            return key.defaultValue
        }
    }

    override fun getDefaultUserAgent(): String = config.userAgent
    override fun redrawImageResponse(response: Response, redraw: (Bitmap) -> Bitmap): Response {
        val body = requireNotNull(response.body)
        val imageBytes = body.bytes()
        val image = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            ?: error("Parser response is not a decodable image")
        val output = (redraw(AndroidBitmapAdapter(image)) as AndroidBitmapAdapter).bitmap
        val bytes = java.io.ByteArrayOutputStream().use { stream ->
            output.compress(AndroidBitmap.CompressFormat.PNG, 100, stream)
            stream.toByteArray()
        }
        return response.newBuilder().body(bytes.toResponseBody("image/png".toMediaTypeOrNull())).build()
    }

    override fun createBitmap(width: Int, height: Int): Bitmap = AndroidBitmapAdapter(
        AndroidBitmap.createBitmap(width, height, AndroidBitmap.Config.ARGB_8888),
    )

    @Suppress("DEPRECATION")
    override fun requestCloudflareVerification(parser: MangaParser, url: String): Nothing {
        challengeScope.launch {
            runCatching {
                client.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { }
            }
        }
        throw UnsupportedOperationException("Cloudflare verification has been requested from Folio's solver")
    }
}

private class AndroidBitmapAdapter(val bitmap: AndroidBitmap) : Bitmap {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height
    override fun drawBitmap(sourceBitmap: Bitmap, src: Rect, dst: Rect) {
        val source = (sourceBitmap as AndroidBitmapAdapter).bitmap
        Canvas(bitmap).drawBitmap(source, AndroidRect(src.left, src.top, src.right, src.bottom), AndroidRect(dst.left, dst.top, dst.right, dst.bottom), null)
    }
}

object SourceIdMapper {
    fun forKotatsu(sourceName: String): Long = md5("kotatsu:$sourceName")
    fun contentId(sourceId: Long, url: String): Long = md5("$sourceId:$url")
    private fun md5(value: String): Long = MessageDigest.getInstance("MD5").digest(value.toByteArray())
        .take(8).fold(0L) { result, byte -> (result shl 8) or (byte.toLong() and 0xff) }
}

interface BuiltInVideoParser : com.folio.core.domain.model.UnifiedAnimeSource

@Singleton
class BuiltInVideoRegistry @Inject constructor() {
    private val sources = java.util.concurrent.ConcurrentHashMap<Long, BuiltInVideoParser>()
    private val revision = MutableStateFlow(0)
    val changes: StateFlow<Int> = revision.asStateFlow()

    fun install(parsers: List<BuiltInVideoParser>) {
        parsers.forEach { parser -> sources[parser.descriptor.id] = parser }
        revision.value += 1
    }

    fun allSources(): List<BuiltInVideoParser> = sources.values.sortedBy { it.descriptor.name }
    fun find(sourceId: Long): BuiltInVideoParser? = sources[sourceId]
}

private fun SourceSearchRequest.toParserFilter(availableTags: Set<MangaTag>): MangaListFilter = MangaListFilter(
    query = query.ifBlank { null },
    tags = filterTags(filters["tags"], availableTags),
    tagsExclude = filterTags(filters["tagsExclude"], availableTags),
    states = enumValues<MangaState>().filterTo(mutableSetOf()) { it.name in filters["states"].csv() },
    contentRating = enumValues<ContentRating>().filterTo(mutableSetOf()) { it.name in filters["contentRating"].csv() },
    types = enumValues<ContentType>().filterTo(mutableSetOf()) { it.name in filters["types"].csv() },
    demographics = org.koitharu.kotatsu.parsers.model.Demographic.entries.filterTo(mutableSetOf()) { it.name in filters["demographics"].csv() },
    locale = filters["locale"]?.let(Locale::forLanguageTag),
    originalLocale = filters["originalLocale"]?.let(Locale::forLanguageTag),
    year = filters["year"]?.toIntOrNull() ?: -1,
    yearFrom = filters["yearFrom"]?.toIntOrNull() ?: -1,
    yearTo = filters["yearTo"]?.toIntOrNull() ?: -1,
    author = filters["author"],
)

private fun filterTags(value: String?, available: Set<MangaTag>): Set<MangaTag> = value.csv().mapNotNull { key ->
    available.firstOrNull { it.key == key || it.title.equals(key, true) }
}.toSet()

private fun String?.csv(): Set<String> = orEmpty().split(',').map(String::trim).filter(String::isNotEmpty).toSet()

private fun SourceContentRating.toParserRating(): ContentRating? = when (this) {
    SourceContentRating.SAFE -> ContentRating.SAFE
    SourceContentRating.SUGGESTIVE -> ContentRating.SUGGESTIVE
    SourceContentRating.ADULT -> ContentRating.ADULT
    SourceContentRating.MIXED -> null
}

internal fun sourceContentRating(type: ContentType): SourceContentRating = when (type) {
    ContentType.HENTAI -> SourceContentRating.ADULT
    ContentType.DOUJINSHI -> SourceContentRating.SUGGESTIVE
    else -> SourceContentRating.SAFE
}

internal fun isEnabledByDefault(sourceLanguage: String, deviceLanguage: String): Boolean =
    sourceLanguage.equals("en", true) || Locale.forLanguageTag(sourceLanguage).language.equals(deviceLanguage, true)
