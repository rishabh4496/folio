package com.folio.feature.reader.memory

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

const val READER_DECODE_VRAM_BUDGET_BYTES = 256L * 1024L * 1024L
private const val RGBA_BYTES_PER_PIXEL = 4L

data class PixelSize(val width: Int, val height: Int) {
    init {
        require(width > 0) { "Pixel width must be positive" }
        require(height > 0) { "Pixel height must be positive" }
    }

    val pixelCount: Long get() = width.toLong() * height
}

/** Decode to the viewport size unless zoom detail is requested; either result stays within the byte budget. */
object ReaderDecodeResolution {
    fun targetSize(
        source: PixelSize,
        viewport: PixelSize,
        zoomDetailRequested: Boolean = false,
        byteBudget: Long = READER_DECODE_VRAM_BUDGET_BYTES,
    ): PixelSize {
        require(byteBudget >= RGBA_BYTES_PER_PIXEL) { "Decode budget must hold at least one RGBA pixel" }
        val viewportCapped = if (zoomDetailRequested) source else fitWithin(source, viewport)
        val maxPixels = byteBudget / RGBA_BYTES_PER_PIXEL
        return fitWithinPixelBudget(viewportCapped, maxPixels)
    }

    private fun fitWithin(source: PixelSize, viewport: PixelSize): PixelSize {
        val scale = min(
            1.0,
            min(viewport.width.toDouble() / source.width, viewport.height.toDouble() / source.height),
        )
        if (scale >= 1.0) return source
        return PixelSize(
            width = floor(source.width * scale).toInt().coerceAtLeast(1),
            height = floor(source.height * scale).toInt().coerceAtLeast(1),
        )
    }

    private fun fitWithinPixelBudget(size: PixelSize, maxPixels: Long): PixelSize {
        if (size.pixelCount <= maxPixels) return size
        val scale = sqrt(maxPixels.toDouble() / size.pixelCount)
        var width = floor(size.width * scale).toInt().coerceAtLeast(1)
        var height = floor(size.height * scale).toInt().coerceAtLeast(1)
        while (width.toLong() * height > maxPixels) {
            if (width.toLong() * size.height >= height.toLong() * size.width) width-- else height--
        }
        return PixelSize(width, height)
    }
}

/** A small bridge for a decode coroutine or platform job that needs cancellation when work goes offscreen. */
class ReaderDecodeCancellationToken(private val cancelWork: () -> Unit) {
    private val cancelled = AtomicBoolean(false)

    val isCancelled: Boolean get() = cancelled.get()

    fun cancel() {
        if (cancelled.compareAndSet(false, true)) runCatching(cancelWork)
    }
}

/** Tracks retained decode surfaces and evicts the least recently used offscreen entries first. */
class ReaderDecodeBudget(
    val budgetBytes: Long = READER_DECODE_VRAM_BUDGET_BYTES,
) {
    private data class Entry(val bytes: Long, var isOnscreen: Boolean, var lastAccess: Long)

    private val entries = linkedMapOf<String, Entry>()
    private val decodeTokens = mutableMapOf<String, ReaderDecodeCancellationToken>()
    private var accessSequence = 0L

    init {
        require(budgetBytes > 0) { "Decode budget must be positive" }
    }

    val retainedBytes: Long
        @Synchronized get() = entries.values.sumOf(Entry::bytes)

    @Synchronized
    fun contains(key: String): Boolean = key in entries

    @Synchronized
    fun touch(key: String) {
        entries[key]?.lastAccess = nextAccess()
    }

    /** Returns false when visible entries alone leave too little room or this entry exceeds the budget. */
    @Synchronized
    fun retain(key: String, bytes: Long, isOnscreen: Boolean): Boolean {
        require(bytes >= 0) { "Retained byte count must not be negative" }
        if (bytes > budgetBytes) return false

        val replacedBytes = entries[key]?.bytes ?: 0L
        var remainingBytes = retainedBytes - replacedBytes
        val victims = entries.asSequence()
            .filter { (entryKey, entry) -> entryKey != key && !entry.isOnscreen }
            .sortedBy { it.value.lastAccess }
            .map { it.key }
            .iterator()
        val evictedKeys = mutableListOf<String>()
        while (remainingBytes + bytes > budgetBytes && victims.hasNext()) {
            val victim = victims.next()
            remainingBytes -= entries.getValue(victim).bytes
            evictedKeys += victim
        }
        if (remainingBytes + bytes > budgetBytes) return false

        evictedKeys.forEach { victim ->
            entries.remove(victim)
            decodeTokens.remove(victim)?.cancel()
        }
        entries[key] = Entry(bytes, isOnscreen, nextAccess())
        return true
    }

    /** Register a decode hook; a decode already known to be offscreen is cancelled immediately. */
    @Synchronized
    fun registerDecode(key: String, token: ReaderDecodeCancellationToken, isOnscreen: Boolean) {
        decodeTokens.remove(key)?.cancel()
        if (isOnscreen) decodeTokens[key] = token else token.cancel()
    }

    @Synchronized
    fun completeDecode(key: String) {
        decodeTokens.remove(key)
    }

    @Synchronized
    fun setOnscreen(key: String, isOnscreen: Boolean) {
        entries[key]?.let { entry ->
            entry.isOnscreen = isOnscreen
            entry.lastAccess = nextAccess()
        }
        if (!isOnscreen) decodeTokens.remove(key)?.cancel()
    }

    @Synchronized
    fun remove(key: String) {
        entries.remove(key)
        decodeTokens.remove(key)?.cancel()
    }

    private fun nextAccess(): Long {
        accessSequence += 1
        return accessSequence
    }
}
