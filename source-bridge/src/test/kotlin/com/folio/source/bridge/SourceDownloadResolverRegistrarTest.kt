package com.folio.source.bridge

import androidx.paging.PagingData
import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.MediaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.ReadingUnitSort
import com.folio.core.domain.model.SourceKind
import com.folio.core.domain.model.SourceSearchRequest
import com.folio.core.domain.model.UnifiedAnimeSource
import com.folio.core.domain.model.UnifiedSourceDescriptor
import com.folio.core.domain.model.EpisodeStream
import com.folio.core.domain.repository.ChapterRepository
import com.folio.core.domain.repository.EpisodeRepository
import com.folio.core.domain.repository.LibraryRepository
import com.folio.core.storage.DownloadContentKey
import dagger.Lazy
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SourceDownloadResolverRegistrarTest {
    @Test
    fun animeResolverRebuildsRangedRequestFromOnlyDatabaseIds() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .addHeader("Content-Range", "bytes 3-6/7")
                    .addHeader("ETag", "v1")
                    .setBody("tail"),
            )
            val media = AnimeItem(id = 10, sourceId = 20, url = "anime/10", title = "Anime")
            val episode = EpisodeItem(id = 11, mediaId = 10, url = "episode/11", name = "Episode 1")
            val source = TestAnimeSource(20, EpisodeStream(server.url("/video.mp4").toString()))
            val resolver = registrar(media, episode).register(source)

            val payload = resolver.open(DownloadContentKey.anime(media.id, episode.id), 3, "v1")
            val request = server.takeRequest(1, TimeUnit.SECONDS) ?: error("The source request was not made.")

            assertEquals("bytes=3-", request.getHeader("Range"))
            assertEquals("v1", request.getHeader("If-Range"))
            assertEquals(206, payload.statusCode)
            assertEquals(7L, payload.totalBytes)
            assertEquals("tail", payload.body.bufferedReader().use { it.readText() })
        }
    }

    @Test
    fun animeResolverRejectsHlsUntilItsSegmentsCanBePackaged() {
        runBlocking {
            val media = AnimeItem(id = 10, sourceId = 20, url = "anime/10", title = "Anime")
            val episode = EpisodeItem(id = 11, mediaId = 10, url = "episode/11", name = "Episode 1")
            val source = TestAnimeSource(20, EpisodeStream("https://example.org/video.m3u8"))
            val resolver = registrar(media, episode).register(source)

            assertThrows(IOException::class.java) {
                runBlocking { resolver.open(DownloadContentKey.anime(media.id, episode.id), 0, null) }
            }
        }
    }

    @Test
    fun localVideoDescriptorCannotRegisterAnHttpDownloadResolver() {
        val localVideo = TestAnimeSource(
            sourceId = 1,
            stream = EpisodeStream("content://local/video.mp4"),
            sourceKind = SourceKind.LOCAL,
        )
        val media = AnimeItem(id = 10, sourceId = 1, url = "local/10", title = "Local video")
        val episode = EpisodeItem(id = 11, mediaId = 10, url = "content://local/video.mp4", name = "Episode 1")

        assertThrows(IllegalArgumentException::class.java) {
            registrar(media, episode).register(localVideo)
        }
    }

    private fun registrar(media: AnimeItem, episode: EpisodeItem): SourceDownloadResolverRegistrar {
        val client = OkHttpClient()
        return SourceDownloadResolverRegistrar(
            libraryRepository = TestLibraryRepository(media),
            chapterRepository = TestChapterRepository(),
            episodeRepository = TestEpisodeRepository(episode),
            client = object : Lazy<OkHttpClient> {
                override fun get() = client
            },
        )
    }
}
private class TestAnimeSource(
    private val sourceId: Long,
    private val stream: EpisodeStream,
    private val sourceKind: SourceKind = SourceKind.ANIYOMI_ANIME,
) : UnifiedAnimeSource {
    override val descriptor = UnifiedSourceDescriptor(
        id = sourceId,
        name = "Test source",
        language = "en",
        mediaType = MediaType.ANIME,
        kind = sourceKind,
    )

    override suspend fun search(request: SourceSearchRequest) = emptyList<AnimeItem>()
    override suspend fun details(item: AnimeItem) = item
    override suspend fun episodes(item: AnimeItem) = emptyList<EpisodeItem>()
    override suspend fun streams(item: AnimeItem, episode: EpisodeItem) = listOf(stream)
}

private class TestLibraryRepository(private val item: MediaItem) : LibraryRepository {
    override fun observeLibrary(): Flow<PagingData<MediaItem>> = emptyFlow()
    override fun observeMedia(mediaId: Long): Flow<MediaItem?> = flowOf(item.takeIf { it.id == mediaId })
    override fun search(query: String): Flow<PagingData<MediaItem>> = emptyFlow()
    override suspend fun toggleFavorite(mediaId: Long, modifiedAt: Long) = Unit
    override suspend fun remove(mediaId: Long) = Unit
}

private class TestChapterRepository : ChapterRepository {
    override fun observeChapters(mediaId: Long, sort: ReadingUnitSort): Flow<PagingData<ChapterItem>> = emptyFlow()
    override fun observeUnread(): Flow<PagingData<ChapterItem>> = emptyFlow()
    override suspend fun markAllRead(mediaId: Long) = Unit
    override suspend fun getChapter(id: Long): ChapterItem? = null
    override suspend fun updateProgress(chapter: ChapterItem) = chapter
}

private class TestEpisodeRepository(private val episode: EpisodeItem) : EpisodeRepository {
    override fun observeEpisodes(mediaId: Long, sort: ReadingUnitSort): Flow<PagingData<EpisodeItem>> = emptyFlow()
    override fun observeUnseen(): Flow<PagingData<EpisodeItem>> = emptyFlow()
    override suspend fun markAllSeen(mediaId: Long) = Unit
    override suspend fun getEpisode(id: Long): EpisodeItem? = episode.takeIf { it.id == id }
    override suspend fun updateProgress(episode: EpisodeItem) = episode
}
