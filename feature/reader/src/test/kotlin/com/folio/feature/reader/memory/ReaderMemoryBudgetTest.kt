package com.folio.feature.reader.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderMemoryBudgetTest {
    @Test
    fun decodeResolutionCapsToViewportUnlessZoomDetailIsRequested() {
        val source = PixelSize(width = 4000, height = 3000)
        val viewport = PixelSize(width = 1000, height = 750)

        assertEquals(viewport, ReaderDecodeResolution.targetSize(source, viewport))
        assertEquals(
            source,
            ReaderDecodeResolution.targetSize(source, viewport, zoomDetailRequested = true),
        )
    }

    @Test
    fun zoomDetailStillRespectsTheDecodeByteBudget() {
        val target = ReaderDecodeResolution.targetSize(
            source = PixelSize(width = 4000, height = 3000),
            viewport = PixelSize(width = 100, height = 100),
            zoomDetailRequested = true,
            byteBudget = 4_000_000,
        )

        assertTrue(target.pixelCount * 4 <= 4_000_000)
        assertTrue(target.width > 100 || target.height > 100)
    }

    @Test
    fun retainEvictsLeastRecentlyUsedOffscreenEntry() {
        val budget = ReaderDecodeBudget(budgetBytes = 8)
        assertTrue(budget.retain("first", bytes = 4, isOnscreen = false))
        assertTrue(budget.retain("second", bytes = 4, isOnscreen = false))
        budget.touch("first")

        assertTrue(budget.retain("visible", bytes = 4, isOnscreen = true))

        assertTrue(budget.contains("first"))
        assertFalse(budget.contains("second"))
        assertTrue(budget.contains("visible"))
        assertEquals(8L, budget.retainedBytes)
    }

    @Test
    fun retainDoesNotEvictVisibleEntriesWhenBudgetCannotFit() {
        val budget = ReaderDecodeBudget(budgetBytes = 8)
        assertTrue(budget.retain("first", bytes = 4, isOnscreen = true))
        assertTrue(budget.retain("second", bytes = 4, isOnscreen = true))

        assertFalse(budget.retain("third", bytes = 1, isOnscreen = true))

        assertTrue(budget.contains("first"))
        assertTrue(budget.contains("second"))
        assertFalse(budget.contains("third"))
        assertEquals(8L, budget.retainedBytes)
    }

    @Test
    fun decodeHookIsCancelledWhenEntryGoesOffscreen() {
        val budget = ReaderDecodeBudget(budgetBytes = 8)
        assertTrue(budget.retain("page", bytes = 4, isOnscreen = true))
        var cancelled = false
        val token = ReaderDecodeCancellationToken { cancelled = true }
        budget.registerDecode("page", token, isOnscreen = true)

        budget.setOnscreen("page", isOnscreen = false)

        assertTrue(cancelled)
        assertTrue(token.isCancelled)
    }
}
