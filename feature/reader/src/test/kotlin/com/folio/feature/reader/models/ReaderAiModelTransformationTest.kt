package com.folio.feature.reader.models

import android.graphics.Bitmap
import coil3.size.Size
import java.io.ByteArrayInputStream
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReaderAiModelTransformationTest {
    @Test
    fun invalidModelFallsBackToTheOriginalPageBitmap() = runBlocking {
        val directory = Files.createTempDirectory("folio-reader-transform").toFile()
        val bitmap = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
        val transformation = ReaderAiModelTransformation(
            modelManager = ReaderAiModelManager(directory),
            modelSource = InvalidModelSource,
            gpuRenderer = "Adreno 740",
        )
        try {
            assertSame(bitmap, transformation.transform(bitmap, Size(12, 12)))
        } finally {
            transformation.close()
            bitmap.recycle()
            directory.deleteRecursively()
        }
    }

    private data object InvalidModelSource : ReaderAiModelSource {
        override val modelName = "cugan-x2"
        override val paramSha256 = "invalid"
        override val binSha256 = "invalid"

        override suspend fun openParam() = ByteArrayInputStream(byteArrayOf(1))
        override suspend fun openBin() = ByteArrayInputStream(byteArrayOf(2))
    }
}
