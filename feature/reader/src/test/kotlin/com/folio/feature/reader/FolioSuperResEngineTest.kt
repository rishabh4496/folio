package com.folio.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class FolioSuperResEngineTest {
    @Test
    fun peakMemoryEstimateIncludesSourceAndOutputCopies() {
        assertEquals(
            20_800L,
            FolioSuperResEngine.estimatePeakBytes(sourceWidth = 10, sourceHeight = 10, outputWidth = 40, outputHeight = 40),
        )
    }

    @Test
    fun invalidOrOverflowingDimensionsAreRejectedAsOverBudget() {
        assertEquals(Long.MAX_VALUE, FolioSuperResEngine.estimatePeakBytes(0, 10, 20, 20))
        assertEquals(Long.MAX_VALUE, FolioSuperResEngine.estimatePeakBytes(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE))
    }
}
