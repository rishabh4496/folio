package com.folio.feature.library

import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.MangaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFilterSortTest {
    @Test
    fun categoryIdsArePositiveAndCollisionResistant() {
        val ids = List(1_000) { newCategoryId() }
        assertTrue(ids.all { it > 0L })
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun unknownSavedFilterFallsBackToAll() {
        assertEquals(LibraryFilter.TRACKING, restoreLibraryFilter("TRACKING"))
        assertEquals(LibraryFilter.ALL, restoreLibraryFilter("REMOVED_FILTER"))
        assertEquals(LibraryFilter.ALL, restoreLibraryFilter(null))
    }

    @Test
    fun filtersByMediaAndFavoriteAndSortsUnits() {
        val manga = MangaItem(1, 1, "manga", "Manga", favorite = true)
        val anime = com.folio.core.domain.model.AnimeItem(2, 2, "anime", "Anime")
        assertEquals(listOf(manga), filterMedia(listOf(manga, anime), LibraryFilter.FAVORITES))
        assertEquals(listOf(anime), filterMedia(listOf(manga, anime), LibraryFilter.ANIME))
        assertEquals(listOf(anime), filterMedia(listOf(manga, anime), LibraryFilter.TRACKING, setOf(anime.id)))
        assertEquals(false, LibraryFilter.DOWNLOADED.isAvailable())
        assertEquals(true, LibraryFilter.UNREAD.isAvailable())
        assertEquals(mapOf(com.folio.core.domain.model.MediaType.MANGA to listOf(manga.id), com.folio.core.domain.model.MediaType.ANIME to listOf(anime.id)), mediaIdsByType(listOf(manga, anime)))

        val chapters = listOf(
            ChapterItem(1, 1, "1", "One", chapterNumber = 1f, sourceOrder = 9, dateUpload = 10),
            ChapterItem(2, 1, "2", "Two", chapterNumber = 2f, sourceOrder = 8, dateUpload = 20),
            ChapterItem(3, 1, "unknown", "Unknown", chapterNumber = -1f),
        )
        assertEquals(listOf(2L, 1L, 3L), sortReadingUnits(chapters, ChapterSort.UPLOAD_DATE).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), sortReadingUnits(chapters, ChapterSort.CHAPTER_NUMBER).map { it.id })
    }
}
