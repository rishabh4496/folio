package com.folio.feature.settings

import com.folio.core.domain.model.TrackingRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TrackingProgressReconcilerTest {
    @Test
    fun furthestProgressAndLargestKnownTotalWin() {
        val result = TrackingProgressReconciler.merge(record(progress = 18f, total = 24), record(progress = 12f, total = 26))

        assertEquals(18f, result.lastProgress, 0f)
        assertEquals(26, result.totalUnits)
    }

    @Test
    fun validLocalScoreAndStatusAreKeptWhileDatesFallBackToRemote() {
        val local = record(score = 8f, status = 3, started = 0, finished = 0)
        val remote = record(score = 6f, status = 1, started = 100, finished = 200)

        val result = TrackingProgressReconciler.merge(local, remote)

        assertEquals(8f, result.score, 0f)
        assertEquals(3, result.status)
        assertEquals(100L, result.startedDate)
        assertEquals(200L, result.finishedDate)
    }

    @Test
    fun invalidLocalProgressAndScoreFallBackToValidRemoteValues() {
        val local = record(progress = Float.NaN, score = Float.POSITIVE_INFINITY, status = 0)
        val remote = record(progress = 4f, score = 7f, status = 2)

        val result = TrackingProgressReconciler.merge(local, remote)

        assertEquals(4f, result.lastProgress, 0f)
        assertEquals(7f, result.score, 0f)
        assertEquals(2, result.status)
    }

    @Test
    fun refusesToMergeDifferentTrackingRecords() {
        assertThrows(IllegalArgumentException::class.java) {
            TrackingProgressReconciler.merge(record(), record(syncId = 2))
        }
    }

    private fun record(
        syncId: Long = 1,
        progress: Float = 0f,
        total: Int = 0,
        score: Float = 0f,
        status: Int = 0,
        started: Long = 0,
        finished: Long = 0,
    ) = TrackingRecord(
        syncId = syncId,
        libraryId = 10,
        mediaId = 100,
        trackingUrl = "https://tracker.example/item/100",
        title = "Example",
        lastProgress = progress,
        totalUnits = total,
        score = score,
        status = status,
        startedDate = started,
        finishedDate = finished,
    )
}
