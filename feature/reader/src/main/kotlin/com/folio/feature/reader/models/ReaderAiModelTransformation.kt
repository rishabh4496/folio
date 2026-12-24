package com.folio.feature.reader.models

import android.graphics.Bitmap
import coil3.size.Size
import coil3.transform.Transformation
import com.folio.feature.reader.FolioSuperResEngine
import java.io.Closeable
import java.io.InputStream
import kotlinx.coroutines.sync.Mutex

/** Supplies the verified model weights only when an enhanced page is requested. */
interface ReaderAiModelSource {
    val modelName: String
    val paramSha256: String
    val binSha256: String

    suspend fun openParam(): InputStream
    suspend fun openBin(): InputStream
}

/** Coil bridge for verified on-demand ncnn models; a failed model load preserves the source page. */
class ReaderAiModelTransformation(
    private val modelManager: ReaderAiModelManager,
    private val modelSource: ReaderAiModelSource,
    private val gpuRenderer: String,
    private val scale: Int = DEFAULT_SCALE,
) : Transformation(), Closeable {
    private val transformMutex = Mutex()

    @Volatile
    private var engine: FolioSuperResEngine? = null
    private var installedModel: ReaderModelStatus.Ready? = null
    private var loadedModelPath: Pair<String, String>? = null
    @Volatile
    private var closed = false

    override val cacheKey: String =
        "folio-ncnn:${modelSource.modelName}:${modelSource.paramSha256}:${modelSource.binSha256}:$scale"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        if (scale !in MIN_SCALE..MAX_SCALE) return input
        transformMutex.lock()
        try {
            if (closed) return input
            // Create/verify the native engine before downloading model weights.
            val activeEngine = synchronized(this) {
                if (closed) null else engine ?: FolioSuperResEngine.create(gpuRenderer)?.also { engine = it }
            } ?: return input
            val model = synchronized(this) { installedModel } ?: (modelManager.install(
                modelName = modelSource.modelName,
                expectedParamSha256 = modelSource.paramSha256,
                expectedBinSha256 = modelSource.binSha256,
                paramStreamFactory = modelSource::openParam,
                binStreamFactory = modelSource::openBin,
            ) as? ReaderModelStatus.Ready)?.also {
                synchronized(this) { if (!closed) installedModel = it }
            } ?: return input
            val modelPath = model.paramFile.absolutePath to model.binFile.absolutePath
            val alreadyLoaded = synchronized(this) { loadedModelPath == modelPath }
            if (!alreadyLoaded) {
                if (!activeEngine.loadModel(model.paramFile, model.binFile)) return input
                synchronized(this) { if (!closed) loadedModelPath = modelPath }
            }
            return activeEngine.upscale(input, scale = scale) ?: input
        } finally {
            transformMutex.unlock()
        }
    }

    override fun close() {
        val engineToClose = synchronized(this) {
            closed = true
            installedModel = null
            loadedModelPath = null
            engine.also { engine = null }
        }
        // Close outside monitor lock so an in-flight transform cannot deadlock close().
        engineToClose?.close()
    }

    private companion object {
        const val MIN_SCALE = 2
        const val MAX_SCALE = 4
        const val DEFAULT_SCALE = 2
    }
}
