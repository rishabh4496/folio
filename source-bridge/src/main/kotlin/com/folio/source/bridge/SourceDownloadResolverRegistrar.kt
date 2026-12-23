package com.folio.source.bridge

import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.SourceKind
import com.folio.core.domain.model.UnifiedAnimeSource
import com.folio.core.domain.model.UnifiedMangaSource
import com.folio.core.domain.repository.ChapterRepository
import com.folio.core.domain.repository.EpisodeRepository
import com.folio.core.domain.repository.LibraryRepository
import com.folio.core.storage.DownloadPayload
import com.folio.core.storage.DownloadPayloadResolver
import com.folio.core.storage.DownloadResolverRegistry
import com.folio.core.storage.ComicInfo
import com.folio.core.storage.ComicInfoParser
import dagger.Lazy
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Response
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Rebuilds source URLs at run time from domain IDs, so WorkManager never persists headers or source URLs. */
@Singleton
class SourceDownloadResolverRegistrar @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val chapterRepository: ChapterRepository,
    private val episodeRepository: EpisodeRepository,
    private val client: Lazy<OkHttpClient>,
) {
    fun register(source: UnifiedMangaSource): DownloadPayloadResolver {
        require(source.descriptor.kind != SourceKind.LOCAL) { "Local sources do not use remote download resolvers." }
        val resolver = DownloadPayloadResolver { contentKey, _, _ ->
            val (mediaId, chapterId) = parseContentKey(contentKey, "m")
            val media = libraryRepository.observeMedia(mediaId).first() as? MangaItem
                ?: throw IOException("Manga is no longer in the library.")
            val chapter = chapterRepository.getChapter(chapterId)
                ?.takeIf { it.mediaId == media.id }
                ?: throw IOException("Chapter is no longer available.")
            if (media.sourceId != source.descriptor.id) throw IOException("Manga source changed.")
            val pages = source.pages(media, chapter)
            if (pages.isEmpty()) throw IOException("Source returned no chapter pages.")
            DownloadPayload(statusCode = 200, body = zipPages(media, chapter, pages))
        }
        DownloadResolverRegistry.register(source.descriptor.id, resolver)
        return resolver
    }

    fun register(source: UnifiedAnimeSource): DownloadPayloadResolver {
        require(source.descriptor.kind != SourceKind.LOCAL) { "Local sources do not use remote download resolvers." }
        val resolver = DownloadPayloadResolver { contentKey, offsetBytes, etag ->
            val (mediaId, episodeId) = parseContentKey(contentKey, "a")
            val media = libraryRepository.observeMedia(mediaId).first() as? AnimeItem
                ?: throw IOException("Anime is no longer in the library.")
            val episode = episodeRepository.getEpisode(episodeId)
                ?.takeIf { it.mediaId == media.id }
                ?: throw IOException("Episode is no longer available.")
            if (media.sourceId != source.descriptor.id) throw IOException("Anime source changed.")
            val stream = source.streams(media, episode).firstOrNull() ?: throw IOException("Source returned no video stream.")
            val url = stream.url.toHttpUrlOrNull() ?: throw IOException("Source returned an invalid video URL.")
            if (url.encodedPath.endsWith(".m3u8", true) || stream.mimeType?.contains("mpegurl", true) == true) {
                throw IOException("Offline HLS packaging is not available for this source yet.")
            }
            val request = Request.Builder().url(url).apply {
                stream.headers.forEach { (name, value) -> header(name, value) }
                stream.referer?.let { header("Referer", it) }
                if (offsetBytes > 0) {
                    header("Range", "bytes=$offsetBytes-")
                    etag?.let { header("If-Range", it) }
                }
            }.build()
            val response = client.get().newCall(request).execute()
            val responseBody = response.body
            if (!response.isSuccessful) {
                response.close()
                throw IOException("Video source request failed.")
            }
            if (response.header("Content-Type").orEmpty().contains("mpegurl", true)) {
                response.close()
                throw IOException("Offline HLS packaging is not available for this source yet.")
            }
            val totalBytes = response.header("Content-Range")
                ?.substringAfterLast('/')
                ?.toLongOrNull()
                ?: responseBody.contentLength().takeIf { it >= 0 }?.let { it + if (response.code == 206) offsetBytes else 0L }
                ?: -1L
            DownloadPayload(
                statusCode = response.code,
                body = ResponseInputStream(response, responseBody.byteStream()),
                etag = response.header("ETag"),
                totalBytes = totalBytes,
            )
        }
        DownloadResolverRegistry.register(source.descriptor.id, resolver)
        return resolver
    }

    private fun zipPages(media: MangaItem, chapter: com.folio.core.domain.model.ChapterItem, pages: List<com.folio.core.domain.model.SourcePage>): InputStream {
        val pipe = PipedInputStream(64 * 1024)
        val output = PipedOutputStream(pipe)
        val failure = AtomicReference<Throwable?>()
        val activeCall = AtomicReference<Call?>()
        val producer = Thread({
            try {
                ZipOutputStream(output).use { zip ->
                    pages.forEachIndexed { index, page ->
                        val request = Request.Builder().url(page.url).apply {
                            page.headers.forEach { (name, value) -> header(name, value) }
                        }.build()
                        val call = client.get().newCall(request)
                        activeCall.set(call)
                        try {
                            val response = call.execute()
                            response.use {
                                if (!response.isSuccessful) throw IOException("Chapter page request failed.")
                                val extension = page.url.toHttpUrlOrNull()?.encodedPath?.substringAfterLast('.', "jpg")
                                    ?.takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) } ?: "jpg"
                                zip.putNextEntry(ZipEntry("%04d.%s".format(index + 1, extension)))
                                response.body.byteStream().use { it.copyTo(zip) }
                                zip.closeEntry()
                            }
                        } finally {
                            activeCall.compareAndSet(call, null)
                        }
                    }
                    val number = chapter.chapterNumber.takeIf { it >= 0 }?.toString()
                    val xml = ComicInfoParser.write(
                        ComicInfo(
                            series = media.title,
                            title = chapter.name,
                            number = number,
                            summary = media.description,
                            writer = media.author,
                            genre = media.genres.takeIf(List<String>::isNotEmpty)?.joinToString(", "),
                        ),
                    )
                    zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                    zip.write(xml.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
            } catch (error: Throwable) {
                failure.set(error)
                runCatching { output.close() }
            }
        }, "folio-chapter-archive").apply { isDaemon = true }
        producer.start()
        return object : FilterInputStream(pipe) {
            private fun checkProducer() {
                try {
                    producer.join()
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("Chapter archive was interrupted.")
                }
                if (failure.get() != null) throw IOException("Chapter archive creation failed.")
            }

            override fun read(): Int = super.read().also { if (it == -1) checkProducer() }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = super.read(buffer, offset, length)
                .also { if (it == -1) checkProducer() }

            override fun close() {
                super.close()
                activeCall.getAndSet(null)?.cancel()
                producer.interrupt()
            }
        }
    }

    private fun parseContentKey(value: String, prefix: String): Pair<Long, Long> {
        val segments = value.split(':')
        if (segments.size != 3 || segments[0] != prefix) throw IOException("Invalid source download item key.")
        val mediaId = segments[1].toLongOrNull() ?: throw IOException("Invalid source download item key.")
        val unitId = segments[2].toLongOrNull() ?: throw IOException("Invalid source download item key.")
        return mediaId to unitId
    }
}

private class ResponseInputStream(private val response: Response, input: InputStream) : FilterInputStream(input) {
    override fun close() {
        try {
            super.close()
        } finally {
            response.close()
        }
    }
}
