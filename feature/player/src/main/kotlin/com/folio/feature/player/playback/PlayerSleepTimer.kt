package com.folio.feature.player.playback

/** Linear final-30-second audio fade for the sleep timer. */
object PlayerSleepTimer {
    const val FADE_DURATION_MILLIS = 30_000L

    fun fadeMultiplier(remainingMillis: Long): Float =
        (remainingMillis.coerceAtLeast(0L).toFloat() / FADE_DURATION_MILLIS).coerceIn(0f, 1f)
}
