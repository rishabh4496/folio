package com.folio.feature.browse.search

import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.SourceContentRating
import com.folio.core.domain.model.SourceKind
import com.folio.core.domain.model.SourcePage
import com.folio.core.domain.model.SourceSearchRequest
import com.folio.core.domain.model.UnifiedMangaSource
import com.folio.core.domain.model.UnifiedSourceDescriptor
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalSourceSearchTest {
    @Test
    fun capsConcurrentSourcesAndDeduplicatesTitles() = runBlocking {
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        val sources = (1L..9L).map { id ->
            FakeMangaSource(
                descriptor = UnifiedSourceDescriptor(
                    id = id,
                    name = "Source $id",
                    language = if (id <= 7L) "en" else "ja",
                    mediaType = MediaType.MANGA,
                    kind = SourceKind.BUILT_IN_MANGA,
                    contentRating = if (id <= 7L) SourceContentRating.SAFE else SourceContentRating.ADULT,
                ),
                active = active,
                maximum = maximum,
            )
        }

        val results = GlobalSourceSearch(sources).search(
            "shared title",
            GlobalSearchFilters(languages = setOf("en"), ratings = setOf(SourceContentRating.SAFE)),
        )

        assertTrue(maximum.get() in 2..5)
        assertEquals(1, results.size)
        assertEquals("Shared Title", results.single().item.title)
    }

    private class FakeMangaSource(
        override val descriptor: UnifiedSourceDescriptor,
        private val active: AtomicInteger,
        private val maximum: AtomicInteger,
    ) : UnifiedMangaSource {
        override suspend fun search(request: SourceSearchRequest): List<MangaItem> {
            val now = active.incrementAndGet()
            maximum.updateAndGet { maxOf(it, now) }
            try {
                delay(40)
                return listOf(MangaItem(descriptor.id, descriptor.id, "shared", "Shared Title"))
            } finally {
                active.decrementAndGet()
            }
        }

        override suspend fun details(item: MangaItem): MangaItem = item
        override suspend fun chapters(item: MangaItem): List<ChapterItem> = emptyList()
        override suspend fun pages(item: MangaItem, chapter: ChapterItem): List<SourcePage> = emptyList()
    }
}
