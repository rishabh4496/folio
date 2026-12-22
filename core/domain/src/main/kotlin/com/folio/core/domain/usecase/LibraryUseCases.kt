package com.folio.core.domain.usecase

import androidx.paging.PagingData
import com.folio.core.domain.model.*
import com.folio.core.domain.repository.*
import kotlinx.coroutines.flow.Flow

class ObserveLibraryUseCase(private val repository: LibraryRepository) {
    operator fun invoke(): Flow<PagingData<MediaItem>> = repository.observeLibrary()
}

class ToggleFavoriteUseCase(private val repository: LibraryRepository) {
    suspend operator fun invoke(mediaId: Long, modifiedAt: Long) = repository.toggleFavorite(mediaId, modifiedAt)
}

class UpdateProgressUseCase(
    private val chapters: ChapterRepository,
    private val episodes: EpisodeRepository,
) {
    suspend operator fun invoke(incoming: ChapterItem): ChapterItem {
        val current = chapters.getChapter(incoming.id)
        return chapters.updateProgress(if (current == null) incoming else mergeChapterProgress(current, incoming))
    }

    suspend operator fun invoke(incoming: EpisodeItem): EpisodeItem {
        val current = episodes.getEpisode(incoming.id)
        return episodes.updateProgress(if (current == null) incoming else mergeEpisodeProgress(current, incoming))
    }
}

class SearchLibraryUseCase(private val repository: LibraryRepository) {
    operator fun invoke(query: String): Flow<PagingData<MediaItem>> =
        sanitizeFtsQuery(query)?.let(repository::search) ?: repository.observeLibrary()
}

class ManageCategoriesUseCase(private val repository: CategoryRepository) {
    fun observe(): Flow<List<Category>> = repository.observeCategories()
    suspend fun save(category: Category) = repository.save(category)
    suspend fun delete(categoryId: Long) = repository.delete(categoryId)
    suspend fun assign(mediaId: Long, mediaType: MediaType, categoryId: Long, assigned: Boolean) =
        repository.assign(mediaId, mediaType, categoryId, assigned)
}

/** Turns user text into quoted FTS4 terms; operators and punctuation cannot alter the query grammar. */
fun sanitizeFtsQuery(input: String): String? =
    Regex("[\\p{L}\\p{N}_]+").findAll(input)
        .map { "\"${it.value.replace("\"", "\"\"")}\"" }
        .toList()
        .takeIf(List<String>::isNotEmpty)
        ?.joinToString(" ")
