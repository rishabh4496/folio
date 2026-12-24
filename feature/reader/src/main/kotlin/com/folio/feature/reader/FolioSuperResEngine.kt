package com.folio.feature.reader

import android.graphics.Bitmap
import java.io.Closeable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/** Optional native enhancer. A null result leaves the caller's original page untouched. */
class FolioSuperResEngine private constructor(
    private val peakMemoryBudgetBytes: Long,
    private val gpuRenderer: String,
) : Closeable {
    @Volatile
    private var handle = 0L

    val usesFp16: Boolean
        get() = handle != 0L && runCatching { nativeUsesFp16(gpuRenderer) }.getOrDefault(false)

    fun tileHeight(outputWidth: Int, outputHeight: Int): Int {
        val currentHandle = handle
        return if (currentHandle == 0L) 0 else {
            runCatching { nativeTileSize(outputWidth, outputHeight, peakMemoryBudgetBytes) }.getOrDefault(0)
        }
    }

    fun loadModel(paramFile: java.io.File, binFile: java.io.File): Boolean {
        val currentHandle = handle
        if (currentHandle == 0L || !paramFile.isFile || !binFile.isFile) return false
        return runCatching { nativeLoadModel(currentHandle, paramFile.absolutePath, binFile.absolutePath) }
            .getOrDefault(false)
    }

    /** Run bicubic/Lanczos fallback or a loaded ncnn model off the main thread. */
    @OptIn(InternalCoroutinesApi::class)
    suspend fun upscale(source: Bitmap, scale: Int = 2, lanczos: Boolean = true): Bitmap? =
        withContext(Dispatchers.Default) {
            val currentHandle = handle
            if (currentHandle == 0L || source.isRecycled || scale !in MIN_SCALE..MAX_SCALE) return@withContext null
            val outputWidth = runCatching { Math.multiplyExact(source.width, scale) }.getOrNull() ?: return@withContext null
            val outputHeight = runCatching { Math.multiplyExact(source.height, scale) }.getOrNull() ?: return@withContext null
            val estimate = estimatePeakBytes(source.width, source.height, outputWidth, outputHeight)
            if (estimate > peakMemoryBudgetBytes) return@withContext null

            val context = currentCoroutineContext()
            context.ensureActive()
            val cancellation = context.job.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
                if (cause is CancellationException) runCatching { nativeCancel(currentHandle) }
            }
            var output: Bitmap? = null
            try {
                val sourcePixels = IntArray(Math.multiplyExact(source.width, source.height))
                source.getPixels(sourcePixels, 0, source.width, 0, 0, source.width, source.height)
                val input = ByteArray(Math.multiplyExact(sourcePixels.size, RGBA_BYTES_PER_PIXEL))
                sourcePixels.forEachIndexed { index, pixel ->
                    val offset = index * RGBA_BYTES_PER_PIXEL
                    input[offset] = (pixel ushr 16).toByte()
                    input[offset + 1] = (pixel ushr 8).toByte()
                    input[offset + 2] = pixel.toByte()
                    input[offset + 3] = (pixel ushr 24).toByte()
                }
                context.ensureActive()
                val resized = nativeUpscale(
                    currentHandle,
                    input,
                    source.width,
                    source.height,
                    outputWidth,
                    outputHeight,
                    if (lanczos) FILTER_LANCZOS3 else FILTER_BICUBIC,
                )
                context.ensureActive()
                val expectedSize = Math.multiplyExact(Math.multiplyExact(outputWidth, outputHeight), RGBA_BYTES_PER_PIXEL)
                if (resized.size != expectedSize) return@withContext null
                val pixels = IntArray(Math.multiplyExact(outputWidth, outputHeight))
                for (index in pixels.indices) {
                    val offset = index * RGBA_BYTES_PER_PIXEL
                    pixels[index] =
                        ((resized[offset + 3].toInt() and 0xff) shl 24) or
                        ((resized[offset].toInt() and 0xff) shl 16) or
                        ((resized[offset + 1].toInt() and 0xff) shl 8) or
                        (resized[offset + 2].toInt() and 0xff)
                }
                output = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
                output.setPixels(pixels, 0, outputWidth, 0, 0, outputWidth, outputHeight)
                context.ensureActive()
                output
            } catch (cancelled: CancellationException) {
                output?.recycle()
                throw cancelled
            } catch (_: OutOfMemoryError) {
                output?.recycle()
                null
            } catch (_: Exception) {
                output?.recycle()
                null
            } finally {
                cancellation.dispose()
            }
        }

    override fun close() {
        val currentHandle = synchronized(this) {
            handle.also { handle = 0L }
        }
        if (currentHandle != 0L) runCatching { nativeRelease(currentHandle) }
    }

    private external fun nativeInitialize(peakMemoryBudgetBytes: Long, gpuName: String): Long
    private external fun nativeUpscale(
        handle: Long,
        input: ByteArray,
        sourceWidth: Int,
        sourceHeight: Int,
        outputWidth: Int,
        outputHeight: Int,
        filter: Int,
    ): ByteArray
    private external fun nativeCancel(handle: Long)
    private external fun nativeRelease(handle: Long)
    private external fun nativeTileSize(width: Int, height: Int, peakMemoryBudgetBytes: Long): Int
    private external fun nativeUsesFp16(gpuName: String): Boolean
    private external fun nativeLoadModel(handle: Long, paramPath: String, binPath: String): Boolean

    companion object {
        private const val MIN_SCALE = 2
        private const val MAX_SCALE = 4
        private const val RGBA_BYTES_PER_PIXEL = 4
        private const val FILTER_BICUBIC = 0
        private const val FILTER_LANCZOS3 = 1

        /** Returns null when the native library is unavailable or initialization fails. */
        fun create(gpuRenderer: String, peakMemoryBudgetBytes: Long = DEFAULT_PEAK_MEMORY_BUDGET_BYTES): FolioSuperResEngine? {
            if (peakMemoryBudgetBytes <= 0L || !loadNativeLibrary()) return null
            return runCatching {
                FolioSuperResEngine(peakMemoryBudgetBytes, gpuRenderer).also { engine ->
                    engine.handle = engine.nativeInitialize(peakMemoryBudgetBytes, gpuRenderer)
                    check(engine.handle != 0L)
                }
            }.getOrNull()
        }

        fun estimatePeakBytes(sourceWidth: Int, sourceHeight: Int, outputWidth: Int, outputHeight: Int): Long {
            if (sourceWidth <= 0 || sourceHeight <= 0 || outputWidth <= 0 || outputHeight <= 0) return Long.MAX_VALUE
            return try {
                val sourceBytes = Math.multiplyExact(
                    Math.multiplyExact(sourceWidth.toLong(), sourceHeight.toLong()),
                    RGBA_BYTES_PER_PIXEL.toLong(),
                )
                val outputBytes = Math.multiplyExact(
                    Math.multiplyExact(outputWidth.toLong(), outputHeight.toLong()),
                    RGBA_BYTES_PER_PIXEL.toLong(),
                )
                Math.addExact(Math.multiplyExact(sourceBytes, 4L), Math.multiplyExact(outputBytes, 3L))
            } catch (_: ArithmeticException) {
                Long.MAX_VALUE
            }
        }

        @Volatile
        private var nativeLibraryLoaded: Boolean? = null

        private fun loadNativeLibrary(): Boolean = nativeLibraryLoaded ?: synchronized(this) {
            nativeLibraryLoaded ?: runCatching { System.loadLibrary("folio_super_res") }
                .isSuccess
                .also { nativeLibraryLoaded = it }
        }

        private const val DEFAULT_PEAK_MEMORY_BUDGET_BYTES = 256L * 1024L * 1024L
    }
}
