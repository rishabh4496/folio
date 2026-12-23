package com.folio.app

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.ui.platform.ComposeView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.folio.core.designsystem.glass.folioLiquidGlass
import com.folio.feature.reader.graphics.folioReaderCas
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgslShaderRenderTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun runtimeShadersKeepColoredSurfacesVisible() {
        renderAndAssertVisibleColors()
    }

    @Test
    @SdkSuppress(maxSdkVersion = 32)
    fun legacyGlassAndReaderFallbackKeepColoredSurfacesVisible() {
        renderAndAssertVisibleColors()
    }

    private fun renderAndAssertVisibleColors() {
        composeRule.runOnUiThread {
            composeRule.activity.setContentView(
                ComposeView(composeRule.activity).apply { setContent { ColoredShaderSurfaces() } },
            )
        }
        composeRule.waitForIdle()

        val bitmap = captureWindow(composeRule.activity)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)

        assertTrue("Glass surface did not render visible red pixels", pixels.any(::isRedPixel))
        assertTrue("Reader surface did not render visible blue pixels", pixels.any(::isBluePixel))
        assertTrue("Captured output was entirely black", pixels.any(::isVisiblePixel))
    }

    private fun captureWindow(activity: MainActivity): Bitmap {
        val decor = activity.window.decorView
        val width = decor.width.coerceAtLeast(1)
        val height = decor.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val result = AtomicInteger(-1)
        val copied = CountDownLatch(1)
        PixelCopy.request(
            activity.window,
            bitmap,
            { copyResult ->
                result.set(copyResult)
                copied.countDown()
            },
            Handler(Looper.getMainLooper()),
        )

        assertTrue("Timed out while capturing the rendered Compose window", copied.await(5, TimeUnit.SECONDS))
        assertTrue("PixelCopy failed with result ${result.get()}", result.get() == PixelCopy.SUCCESS)
        return bitmap
    }
}

@Composable
private fun ColoredShaderSurfaces() {
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(144.dp)
                    .background(Color(0xFFE83C55))
                    .folioLiquidGlass(glassDensity = 0.78f, isEInk = false, averageFrameTimeMillis = 0f),
            )
            Box(
                Modifier
                    .size(144.dp)
                    .background(Color(0xFF2D68E8))
                    .folioReaderCas(sharpness = 0.4f, inkBoost = 0.2f, deband = 0.1f),
            )
        }
    }
}

private fun isRedPixel(pixel: Int): Boolean =
    AndroidColor.red(pixel) > 90 && AndroidColor.red(pixel) > AndroidColor.green(pixel) * 1.25

private fun isBluePixel(pixel: Int): Boolean =
    AndroidColor.blue(pixel) > 90 && AndroidColor.blue(pixel) > AndroidColor.red(pixel) * 1.25

private fun isVisiblePixel(pixel: Int): Boolean =
    AndroidColor.red(pixel) > 24 || AndroidColor.green(pixel) > 24 || AndroidColor.blue(pixel) > 24
