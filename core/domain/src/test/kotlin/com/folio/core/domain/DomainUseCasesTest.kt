package com.folio.core.domain

import androidx.paging.PagingData
import com.folio.core.domain.model.*
import com.folio.core.domain.repository.*
import com.folio.core.domain.usecase.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DomainUseCasesTest {
    @Test
    fun searchUseCaseSanitizesBeforeCallingRepository() = runBlocking {
        val repository = FakeLibraryRepository()
        SearchLibraryUseCase(repository)("one OR piece:*")
        assertEquals("\"one\" \"OR\" \"piece\"", repository.lastQuery)
        assertNull(sanitizeFtsQuery("   ** :()"))
    }

    @Test
    fun observeLibraryDelegatesToRepository() = runBlocking {
        assertNotNull(ObserveLibraryUseCase(FakeLibraryRepository())().first())
    }

    @Test
    fun toggleFavoriteDelegatesWithTimestamp() = runBlocking {
        val repository = FakeLibraryRepository()
        ToggleFavoriteUseCase(repository)(7L, 1234L)
        assertEquals(7L to 1234L, repository.toggled)
    }

    @Test
    fun updateProgressMergesConcurrentChapterAndEpisodeUpdates() = runBlocking {
        val chapterRepository = FakeChapterRepository(ChapterItem(1, 10, "c", "chapter", read = true, lastPageRead = 23, lastModifiedAt = 50))
        val episodeRepository = FakeEpisodeRepository(EpisodeItem(2, 20, "e", "episode", seen = true, lastSecondSeen = 80, totalSeconds = 100, lastModifiedAt = 50))
        val useCase = UpdateProgressUseCase(chapterRepository, episodeRepository)

        val chapter = useCase(ChapterItem(1, 10, "c", "chapter", lastPageRead = 12, lastModifiedAt = 70))
        val episode = useCase(EpisodeItem(2, 20, "e", "episode", lastSecondSeen = 30, totalSeconds = 90, lastModifiedAt = 70))

        assertTrue(chapter.read)
        assertEquals(23, chapter.lastPageRead)
        assertEquals(70L, chapter.lastModifiedAt)
        assertTrue(episode.seen)
        assertEquals(80L, episode.lastSecondSeen)
        assertEquals(100L, episode.totalSeconds)
        assertEquals(70L, episode.lastModifiedAt)
    }

    @Test
    fun progressMergeIsCommutativeIdempotentAndAssociative() {
        val a = ChapterItem(1, 2, "u", "a", lastPageRead = 3, lastModifiedAt = 8)
        val b = a.copy(read = true, lastPageRead = 10, lastModifiedAt = 4)
        val c = a.copy(lastPageRead = 7, lastModifiedAt = 20)
        assertEquals(mergeChapterProgress(a, b), mergeChapterProgress(b, a))
        assertEquals(a.copy(lastPageRead = 3), mergeChapterProgress(a, a))
        assertEquals(mergeChapterProgress(mergeChapterProgress(a, b), c), mergeChapterProgress(a, mergeChapterProgress(b, c)))
    }
}

private class FakeLibraryRepository : LibraryRepository {
    var lastQuery: String? = null
    var toggled: Pair<Long, Long>? = null
    override fun observeLibrary(): Flow<PagingData<MediaItem>> = flowOf(PagingData.empty())
    override fun observeMedia(mediaId: Long): Flow<MediaItem?> = flowOf(null)
    override fun search(query: String): Flow<PagingData<MediaItem>> {
        lastQuery = query
        return flowOf(PagingData.empty())
    }
    override suspend fun toggleFavorite(mediaId: Long, modifiedAt: Long) { toggled = mediaId to modifiedAt }
    override suspend fun remove(mediaId: Long) = Unit
}

private class FakeChapterRepository(private val current: ChapterItem) : ChapterRepository {
    override fun observeChapters(mediaId: Long, sort: ReadingUnitSort): Flow<PagingData<ChapterItem>> = flowOf(PagingData.empty())
    override fun observeUnread(): Flow<PagingData<ChapterItem>> = flowOf(PagingData.empty())
    override suspend fun markAllRead(mediaId: Long) = Unit
    override suspend fun getChapter(id: Long) = current.takeIf { it.id == id }
    override suspend fun updateProgress(chapter: ChapterItem) = chapter
}

private class FakeEpisodeRepository(private val current: EpisodeItem) : EpisodeRepository {
    override fun observeEpisodes(mediaId: Long, sort: ReadingUnitSort): Flow<PagingData<EpisodeItem>> = flowOf(PagingData.empty())
    override fun observeUnseen(): Flow<PagingData<EpisodeItem>> = flowOf(PagingData.empty())
    override suspend fun markAllSeen(mediaId: Long) = Unit
    override suspend fun getEpisode(id: Long) = current.takeIf { it.id == id }
    override suspend fun updateProgress(episode: EpisodeItem) = episode
}
