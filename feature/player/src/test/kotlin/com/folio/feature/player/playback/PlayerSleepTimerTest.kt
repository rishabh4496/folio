package com.folio.feature.player.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerSleepTimerTest {
    @Test
    fun fadeIsLinearAcrossTheFinalThirtySeconds() {
        assertEquals(1f, PlayerSleepTimer.fadeMultiplier(30_000L), 0f)
        assertEquals(0.5f, PlayerSleepTimer.fadeMultiplier(15_000L), 0f)
        assertEquals(0f, PlayerSleepTimer.fadeMultiplier(0L), 0f)
    }

    @Test
    fun remainingTimeIsClampedToTheFadeRange() {
        assertEquals(1f, PlayerSleepTimer.fadeMultiplier(90_000L), 0f)
        assertEquals(0f, PlayerSleepTimer.fadeMultiplier(-1L), 0f)
    }
}
