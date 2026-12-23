package com.folio.feature.browse.search

import com.folio.core.domain.model.MediaItem
import com.folio.core.domain.model.SourceContentRating
import com.folio.core.domain.model.SourceSearchRequest
import com.folio.core.domain.model.UnifiedAnimeSource
import com.folio.core.domain.model.UnifiedMangaSource
import com.folio.core.domain.model.UnifiedSourceDescriptor
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class GlobalSearchFilters(
    val languages: Set<String> = emptySet(),
    val ratings: Set<SourceContentRating> = emptySet(),
    val sourceIds: Set<Long> = emptySet(),
)

data class GlobalSearchHit(val source: UnifiedSourceDescriptor, val item: MediaItem)

class GlobalSourceSearch(
    private val mangaSources: List<UnifiedMangaSource>,
    private val animeSources: List<UnifiedAnimeSource> = emptyList(),
    private val maxConcurrentSources: Int = DEFAULT_MAX_CONCURRENT_SOURCES,
) {
    init {
        require(maxConcurrentSources > 0)
    }

    suspend fun search(query: String, filters: GlobalSearchFilters = GlobalSearchFilters()): List<GlobalSearchHit> = coroutineScope {
        val manga = mangaSources.filter { it.descriptor.enabled && filters.allows(it.descriptor) }
        val anime = animeSources.filter { it.descriptor.enabled && filters.allows(it.descriptor) }
        val permits = Semaphore(maxConcurrentSources)
        val results = (manga.map { source ->
            async {
                try {
                    permits.withPermit {
                        source.search(SourceSearchRequest(query)).map { GlobalSearchHit(source.descriptor, it) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
        } + anime.map { source ->
            async {
                try {
                    permits.withPermit {
                        source.search(SourceSearchRequest(query)).map { GlobalSearchHit(source.descriptor, it) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }).awaitAll()
        results.flatten().distinctBy { hit -> "${hit.item.mediaType}:${normalizeTitle(hit.item.title)}" }
    }

    private fun GlobalSearchFilters.allows(descriptor: UnifiedSourceDescriptor): Boolean =
        (languages.isEmpty() || descriptor.language in languages) &&
            (ratings.isEmpty() || descriptor.contentRating in ratings) &&
            (sourceIds.isEmpty() || descriptor.id in sourceIds)

    private companion object {
        const val DEFAULT_MAX_CONCURRENT_SOURCES = 5

        fun normalizeTitle(title: String): String = Normalizer.normalize(title, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .filter(Char::isLetterOrDigit)
    }
}
