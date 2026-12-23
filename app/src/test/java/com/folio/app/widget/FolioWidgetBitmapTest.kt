package com.folio.app.widget

import android.app.Application
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = FolioWidgetTestApplication::class, sdk = [35])
class FolioWidgetBitmapTest {
    @Test
    fun decodedCoverRespectsRemoteViewsBitmapBound() {
        val source = Bitmap.createBitmap(1024, 768, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().use { output ->
            source.compress(Bitmap.CompressFormat.PNG, 100, output)
            output.toByteArray()
        }

        val decoded = FolioWidgetBitmap.decode(bytes, maxBytes = 64 * 1024)

        assertNotNull(decoded)
        assertTrue(requireNotNull(decoded).byteCount <= 64 * 1024)
    }

    @Test
    fun extremeImageDimensionsDoNotOverflowSampleSize() {
        assertEquals(1 shl 30, FolioWidgetBitmap.sampleSizeForBounds(Int.MAX_VALUE, Int.MAX_VALUE, 1))
    }
}

class FolioWidgetTestApplication : Application()
