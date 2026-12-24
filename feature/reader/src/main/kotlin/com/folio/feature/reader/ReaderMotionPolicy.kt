package com.folio.feature.reader

private const val MIN_AUTO_SCROLL_SPEED_PX_PER_SECOND = 8f
private const val MAX_AUTO_SCROLL_SPEED_PX_PER_SECOND = 240f
private const val MAX_AUTO_SCROLL_FRAME_DELTA_NANOS = 50_000_000L
private const val NANOS_PER_SECOND = 1_000_000_000f

internal fun readerAutoScrollDistance(speedPxPerSecond: Float, frameDeltaNanos: Long): Float {
    if (!speedPxPerSecond.isFinite() || frameDeltaNanos <= 0L) return 0f
    val frameSeconds = frameDeltaNanos.coerceAtMost(MAX_AUTO_SCROLL_FRAME_DELTA_NANOS) / NANOS_PER_SECOND
    return speedPxPerSecond.coerceIn(MIN_AUTO_SCROLL_SPEED_PX_PER_SECOND, MAX_AUTO_SCROLL_SPEED_PX_PER_SECOND) * frameSeconds
}

internal fun readerPrefetchRange(firstVisiblePage: Int, lastVisiblePage: Int, pageCount: Int): IntRange {
    if (pageCount <= 0 || firstVisiblePage < 0 || lastVisiblePage < firstVisiblePage) return IntRange.EMPTY
    return (firstVisiblePage - 1).coerceAtLeast(0)..(lastVisiblePage + 1).coerceAtMost(pageCount - 1)
}
