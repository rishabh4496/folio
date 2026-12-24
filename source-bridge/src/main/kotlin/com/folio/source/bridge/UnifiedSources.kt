package com.folio.source.bridge

import android.content.Context
import android.net.Uri
import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.EpisodeStream
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.SourceKind
import com.folio.core.domain.model.SourcePage
import com.folio.core.domain.model.SourceSearchRequest
import com.folio.core.domain.model.UnifiedAnimeSource
import com.folio.core.domain.model.UnifiedMangaSource
import com.folio.core.domain.model.UnifiedSourceDescriptor
import com.folio.core.storage.ArchiveReader
import com.folio.core.storage.LocalLibraryEntry
import com.folio.core.storage.LocalSourceScanner
import com.folio.source.parsers.BuiltInParserRegistry
import com.folio.source.parsers.BuiltInVideoRegistry
import com.hippo.unifile.UniFile
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.kanade.tachiyomi.animesource.AnimeHttpSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.online.HttpSource
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

private val LOCAL_MANGA_DESCRIPTOR = UnifiedSourceDescriptor(
    LocalSourceScanner.LOCAL_MANGA_SOURCE_ID,
    "Local manga",
    "und",
    MediaType.MANGA,
    SourceKind.LOCAL,
)
private val LOCAL_ANIME_DESCRIPTOR = UnifiedSourceDescriptor(
    LocalSourceScanner.LOCAL_VIDEO_SOURCE_ID,
    "Local video",
    "und",
    MediaType.ANIME,
    SourceKind.LOCAL,
)

object SourceIdMapper {
    private data class Alias(val id: Long, val priority: Int)

    private val aliases = java.util.concurrent.ConcurrentHashMap<String, Alias>()
    private val directAliases = java.util.concurrent.ConcurrentHashMap<Long, String>()

    fun forKotatsu(name: String): Long = stable("kotatsu:$name")
    fun forMihon(sourceId: Long): Long = directAliases[sourceId]?.let { aliases[it]?.id } ?: sourceId

    fun register(
        name: String,
        language: String,
        unifiedId: Long,
        legacyId: Long? = null,
        preferKotatsu: Boolean = false,
    ) {
        val key = alias(name, language)
        val candidate = Alias(unifiedId, if (preferKotatsu) 0 else 1)
        aliases.compute(key) { _, previous ->
            if (previous == null || candidate.priority < previous.priority ||
                candidate.priority == previous.priority && candidate.id < previous.id
            ) candidate else previous
        }
        if (legacyId != null) directAliases[legacyId] = key
    }

    fun resolve(sourceId: Long, name: String?, language: String?): Long =
        name?.let { aliases[alias(it, language.orEmpty())]?.id } ?: forMihon(sourceId)

    private fun alias(name: String, language: String): String {
        val normalizedName = Normalizer.normalize(name, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .filter(Char::isLetterOrDigit)
        val normalizedLanguage = language.replace('_', '-').lowercase(Locale.ROOT).ifBlank { "und" }
        return "$normalizedLanguage:$normalizedName"
    }

    private fun stable(value: String) = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        .take(8).fold(0L) { result, byte -> (result shl 8) or (byte.toLong() and 0xff) }
}

class MihonSourceAdapter(
    private val source: Source,
    override val descriptor: UnifiedSourceDescriptor = UnifiedSourceDescriptor(
        SourceIdMapper.forMihon(source.id),
        source.name,
        source.language,
        MediaType.MANGA,
        SourceKind.MIHON_MANGA,
        origin = "mihon:${source.id}",
    ),
) : UnifiedMangaSource {

    override suspend fun search(request: SourceSearchRequest): List<MangaItem> =
        source.getSearchManga(request.page, request.query, eu.kanade.tachiyomi.source.model.FilterList())
            .mangas.map { it.toDomain(descriptor.id) }

    override suspend fun details(item: MangaItem): MangaItem = source.getMangaDetails(item.toLegacy()).toDomain(descriptor.id).copy(
        favorite = item.favorite, dateAdded = item.dateAdded, favoriteModifiedAt = item.favoriteModifiedAt,
        lastModifiedAt = item.lastModifiedAt, viewerFlags = item.viewerFlags, chapterFlags = item.chapterFlags,
        updateStrategy = item.updateStrategy, initialized = true, notes = item.notes, memoJson = item.memoJson,
        nextUpdate = item.nextUpdate, excludedScanlators = item.excludedScanlators,
    )

    override suspend fun chapters(item: MangaItem): List<ChapterItem> = source.getChapterList(item.toLegacy()).mapIndexed { index, chapter ->
        ChapterItem(
            id = stableContentId(descriptor.id, chapter.url),
            mediaId = item.id,
            url = chapter.url,
            name = chapter.name,
            scanlator = chapter.scanlator,
            dateUpload = chapter.date_upload,
            chapterNumber = chapter.chapter_number,
            sourceOrder = index.toLong(),
        )
    }

    override suspend fun pages(item: MangaItem, chapter: ChapterItem): List<SourcePage> = source.getPageList(
        eu.kanade.tachiyomi.source.model.SChapter.create().apply {
            url = chapter.url
            name = chapter.name
            chapter_number = chapter.chapterNumber
            scanlator = chapter.scanlator
            date_upload = chapter.dateUpload
        },
    ).map { page ->
        val headers = (source as? HttpSource)?.headers?.toMultimap()?.mapValues { it.value.joinToString(",") }.orEmpty()
        SourcePage(page.imageUrl ?: page.url, headers = headers)
    }

    private fun eu.kanade.tachiyomi.source.model.SManga.toDomain(sourceId: Long) = MangaItem(
        id = stableContentId(sourceId, url), sourceId = sourceId, url = url, title = title,
        artist = artist, author = author, description = description,
        genres = genres.ifEmpty { genre.orEmpty().split(',').map(String::trim).filter(String::isNotBlank) },
        status = status, thumbnailUrl = thumbnail_url, contentRating = contentRating?.name,
    )

    private fun MangaItem.toLegacy() = eu.kanade.tachiyomi.source.model.SManga.create().apply {
        url = this@toLegacy.url
        title = this@toLegacy.title
        artist = this@toLegacy.artist
        author = this@toLegacy.author
        description = this@toLegacy.description
        genres = this@toLegacy.genres
        thumbnail_url = this@toLegacy.thumbnailUrl
        contentRating = this@toLegacy.contentRating?.let { rating ->
            runCatching { eu.kanade.tachiyomi.source.model.ContentRating.valueOf(rating) }.getOrNull()
        }
        status = this@toLegacy.status
    }
}

class AniyomiSourceAdapter(private val source: AnimeSource) : UnifiedAnimeSource {
    override val descriptor: UnifiedSourceDescriptor
        get() = UnifiedSourceDescriptor(
            source.id,
            source.name,
            source.language,
            MediaType.ANIME,
            SourceKind.ANIYOMI_ANIME,
            origin = "aniyomi:${source.id}",
        )

    override suspend fun search(request: SourceSearchRequest): List<AnimeItem> =
        source.getSearchAnime(request.page, request.query, emptyList()).anime.map { it.toDomain(source.id) }

    override suspend fun details(item: AnimeItem): AnimeItem = source.getAnimeDetails(item.toLegacy()).toDomain(source.id).copy(
        favorite = item.favorite, dateAdded = item.dateAdded, favoriteModifiedAt = item.favoriteModifiedAt,
        lastModifiedAt = item.lastModifiedAt, viewerFlags = item.viewerFlags, chapterFlags = item.chapterFlags,
        updateStrategy = item.updateStrategy, initialized = true, notes = item.notes, memoJson = item.memoJson,
        nextUpdate = item.nextUpdate, excludedScanlators = item.excludedScanlators,
    )

    override suspend fun episodes(item: AnimeItem): List<EpisodeItem> = source.getEpisodeList(item.toLegacy()).mapIndexed { index, episode ->
        EpisodeItem(
            id = stableContentId(source.id, episode.url), mediaId = item.id, url = episode.url,
            name = episode.name, dateUpload = episode.date_upload, chapterNumber = episode.episode_number,
            sourceOrder = index.toLong(),
        )
    }

    override suspend fun streams(item: AnimeItem, episode: EpisodeItem): List<EpisodeStream> = source.getVideoList(
        eu.kanade.tachiyomi.animesource.model.SEpisode.create().apply { url = episode.url; name = episode.name },
    ).map { EpisodeStream(it.videoUrl, referer = (source as? AnimeHttpSource)?.baseUrl, headers = it.headers) }

    private fun eu.kanade.tachiyomi.animesource.model.SAnime.toDomain(sourceId: Long) = AnimeItem(
        id = stableContentId(sourceId, url), sourceId = sourceId, url = url, title = title,
        description = description, genres = genre.orEmpty().split(',').map(String::trim).filter(String::isNotBlank),
        status = status, thumbnailUrl = thumbnail_url,
    )

    private fun AnimeItem.toLegacy() = eu.kanade.tachiyomi.animesource.model.SAnime.create().apply {
        url = this@toLegacy.url; title = this@toLegacy.title; description = this@toLegacy.description
        genre = this@toLegacy.genres.joinToString(", "); thumbnail_url = this@toLegacy.thumbnailUrl; status = this@toLegacy.status
    }
}

@Singleton
class UnifiedSourceManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val builtInManga: BuiltInParserRegistry,
    private val builtInAnime: BuiltInVideoRegistry,
    private val downloadResolvers: SourceDownloadResolverRegistrar,
) {
    private val scanner = LocalSourceScanner()
    private val externalManga = MutableStateFlow<List<UnifiedMangaSource>>(emptyList())
    private val externalAnime = MutableStateFlow<List<UnifiedAnimeSource>>(emptyList())
    private val localEntries = MutableStateFlow<List<LocalLibraryEntry>>(emptyList())
    val installedMangaSources: StateFlow<List<UnifiedMangaSource>> = externalManga.asStateFlow()
    val installedAnimeSources: StateFlow<List<UnifiedAnimeSource>> = externalAnime.asStateFlow()

    fun register(source: Source) {
        val mappedId = SourceIdMapper.forMihon(source.id)
        SourceIdMapper.register(source.name, source.language, mappedId, source.id)
        val unified = MihonSourceAdapter(source)
        registerDownloadResolver(unified)
        externalManga.value = externalManga.value.filterNot { it.descriptor.id == unified.descriptor.id } + unified
    }

    fun register(source: AnimeSource) {
        val unified = AniyomiSourceAdapter(source)
        SourceIdMapper.register(source.name, source.language, unified.descriptor.id, source.id)
        registerDownloadResolver(unified)
        externalAnime.value = externalAnime.value.filterNot { it.descriptor.id == unified.descriptor.id } + unified
    }

    /** Rebinds built-in source resolvers after process recreation; queued jobs contain only DB IDs. */
    fun initializeDownloadResolvers() {
        mangaSources().forEach(::registerDownloadResolver)
        animeSources().forEach(::registerDownloadResolver)
    }

    fun scanLocal(root: UniFile) {
        localEntries.value = scanner.scan(root)
    }

    /** Stable local descriptors are available even before the selected storage tree has been scanned. */
    fun isLocalSource(sourceId: Long, mediaType: MediaType): Boolean =
        localDescriptor(mediaType).let { it.id == sourceId && it.kind == SourceKind.LOCAL }

    fun observeMangaSources(includeAdult: Boolean = false): Flow<List<UnifiedMangaSource>> =
        combine(externalManga, localEntries, builtInManga.changes) { external, local, _ ->
            builtIns(includeAdult) + external + localMangaSources(local)
        }

    fun observeAnimeSources(): Flow<List<UnifiedAnimeSource>> =
        combine(externalAnime, localEntries, builtInAnime.changes) { external, local, _ ->
            (builtInAnime.allSources() + external + localAnimeSources(local)).also { sources ->
                sources.forEach(::registerDownloadResolver)
            }
        }

    fun mangaSources(includeAdult: Boolean = false): List<UnifiedMangaSource> =
        builtIns(includeAdult) + externalManga.value + localMangaSources(localEntries.value)

    fun animeSources(): List<UnifiedAnimeSource> = (builtInAnime.allSources() + externalAnime.value + localAnimeSources(localEntries.value))
        .also { sources -> sources.forEach(::registerDownloadResolver) }

    private fun builtIns(includeAdult: Boolean): List<UnifiedMangaSource> {
        val builtIns = builtInManga.allSources(includeAdult)
        builtIns.forEach { source ->
            SourceIdMapper.register(
                source.descriptor.name,
                source.descriptor.language,
                source.descriptor.id,
                preferKotatsu = true,
            )
            source.descriptor.origin?.substringAfter("kotatsu:")?.let { name ->
                SourceIdMapper.register(name, source.descriptor.language, source.descriptor.id, preferKotatsu = true)
            }
        }
        builtIns.forEach(::registerDownloadResolver)
        return builtIns
    }

    private fun registerDownloadResolver(source: UnifiedMangaSource) {
        if (source.descriptor.kind != SourceKind.LOCAL) downloadResolvers.register(source)
    }

    private fun registerDownloadResolver(source: UnifiedAnimeSource) {
        if (source.descriptor.kind != SourceKind.LOCAL) downloadResolvers.register(source)
    }

    private fun localDescriptor(mediaType: MediaType): UnifiedSourceDescriptor =
        when (mediaType) {
            MediaType.MANGA -> LOCAL_MANGA_DESCRIPTOR
            MediaType.ANIME -> LOCAL_ANIME_DESCRIPTOR
        }

    private fun localMangaSources(entries: List<LocalLibraryEntry>): List<UnifiedMangaSource> = entries.filter { it.media is MangaItem }
        .takeIf { it.isNotEmpty() }?.let { listOf(LocalMangaSource(it)) }.orEmpty()

    private fun localAnimeSources(entries: List<LocalLibraryEntry>): List<UnifiedAnimeSource> = entries.filter { it.media is AnimeItem }
        .takeIf { it.isNotEmpty() }?.let { listOf(LocalAnimeSource(it)) }.orEmpty()

    private inner class LocalMangaSource(private val entries: List<LocalLibraryEntry>) : UnifiedMangaSource {
        override val descriptor = LOCAL_MANGA_DESCRIPTOR
        override suspend fun search(request: SourceSearchRequest): List<MangaItem> = entries.mapNotNull { it.media as? MangaItem }
            .filter { request.query.isBlank() || it.title.contains(request.query, true) }
        override suspend fun details(item: MangaItem): MangaItem = entries.first { it.media.id == item.id }.media as MangaItem
        override suspend fun chapters(item: MangaItem): List<ChapterItem> = entries.first { it.media.id == item.id }.chapters
        override suspend fun pages(item: MangaItem, chapter: ChapterItem): List<SourcePage> {
            val file = UniFile.fromUri(context, Uri.parse(chapter.url)) ?: return emptyList()
            if (file.isDirectory) return ArchiveReader.listFolderImages(file).map { SourcePage(it.uri.toString()) }
            return runCatching {
                ArchiveReader(file).use { archive ->
                    archive.listImages().map { entry ->
                        val pageUrl = Uri.Builder()
                            .scheme("folio-archive")
                            .appendQueryParameter("archive", chapter.url)
                            .appendQueryParameter("entry", entry.name)
                            .build()
                            .toString()
                        SourcePage(pageUrl)
                    }
                }
            }
                .getOrDefault(emptyList())
        }
    }

    private inner class LocalAnimeSource(private val entries: List<LocalLibraryEntry>) : UnifiedAnimeSource {
        override val descriptor = LOCAL_ANIME_DESCRIPTOR
        override suspend fun search(request: SourceSearchRequest): List<AnimeItem> = entries.mapNotNull { it.media as? AnimeItem }
            .filter { request.query.isBlank() || it.title.contains(request.query, true) }
        override suspend fun details(item: AnimeItem): AnimeItem = entries.first { it.media.id == item.id }.media as AnimeItem
        override suspend fun episodes(item: AnimeItem): List<EpisodeItem> = entries.first { it.media.id == item.id }.episodes
        override suspend fun streams(item: AnimeItem, episode: EpisodeItem): List<EpisodeStream> = listOf(EpisodeStream(episode.url))
    }
}

private fun stableContentId(sourceId: Long, url: String): Long = MessageDigest.getInstance("MD5")
    .digest("$sourceId:$url".toByteArray()).take(8).fold(0L) { result, byte -> (result shl 8) or (byte.toLong() and 0xff) }
