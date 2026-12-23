package com.folio.core.storage

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.coroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueueTest {
    @Test
    fun distinctSourcesAreCappedAtFiveAndEachSourceIsSerial() = runBlocking {
        val gate = SourceDownloadGate(maxActiveSources = 5)
        val activeSources = AtomicInteger()
        val maxActiveSources = AtomicInteger()
        val activeBySource = ConcurrentHashMap<Long, AtomicInteger>()
        val maxBySource = ConcurrentHashMap<Long, AtomicInteger>()

        coroutineScope {
            (0L until 12L).map { sourceId ->
                launch {
                    repeat(2) {
                        gate.run(sourceId) {
                            val active = activeSources.incrementAndGet()
                            maxActiveSources.updateAndGet { maximum -> maxOf(maximum, active) }
                            val sourceActive = activeBySource.computeIfAbsent(sourceId) { AtomicInteger() }.incrementAndGet()
                            maxBySource.computeIfAbsent(sourceId) { AtomicInteger() }
                                .updateAndGet { maximum -> maxOf(maximum, sourceActive) }
                            delay(10)
                            activeBySource.getValue(sourceId).decrementAndGet()
                            activeSources.decrementAndGet()
                        }
                    }
                }
            }.joinAll()
        }

        assertTrue(maxActiveSources.get() <= 5)
        assertEquals(1, maxBySource.values.maxOf(AtomicInteger::get))
    }

    @Test
    fun resumesByAppendingOnlyWhenServerReturnsPartialContent() {
        assertTrue(shouldAppendRange(offsetBytes = 128, responseCode = 206))
        assertFalse(shouldAppendRange(offsetBytes = 0, responseCode = 206))
        assertFalse(shouldAppendRange(offsetBytes = 128, responseCode = 200))
    }
}
