package com.folio.feature.reader

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Test

class FolioReaderStateTest {
    @Test
    fun restoredPageIndexClampsToCurrentPageList() {
        assertEquals(3, 8.coerceInPageIndex(4))
        assertEquals(0, 8.coerceInPageIndex(0))
        assertEquals(2, 2.coerceInPageIndex(4))
    }

    @Test
    fun readerSettingsSaverRestoresAllAdjustments() {
        val settings = FolioReaderSettings(
            layout = FolioReaderLayout.DUAL_PAGE_SPREAD,
            spreadDirection = FolioReaderDirection.LEFT_TO_RIGHT,
            visualPreset = FolioReaderVisualPreset.CUSTOM,
            brightness = -0.25f,
            contrast = 1.35f,
            gamma = 1.2f,
            blackLevel = 0.15f,
            sepia = 0.4f,
            inverted = true,
            customRgba = FolioReaderRgba(0.2f, 0.3f, 0.4f, 0.5f),
            eInkMode = true,
            autoScroll = true,
            autoScrollSpeed = 72f,
            borderCrop = true,
            preloadOnlyOnWifi = false,
        )

        assertEquals(settings, roundTrip(folioReaderSettingsSaver, settings))
    }

    @Test
    fun readerChromeSaverRestoresHiddenHudAndOpenSettingsSheet() {
        val state = ReaderChromeState(hudVisible = false, settingsVisible = true, findUnavailable = true)

        assertEquals(state, roundTrip(readerChromeStateSaver, state))
    }

    private fun <Original, Saveable : Any> roundTrip(saver: Saver<Original, Saveable>, value: Original): Original {
        val saved = with(saver) { testSaverScope.save(value) } ?: error("Saver returned no state")
        return requireNotNull(saver.restore(saved))
    }

    private companion object {
        val testSaverScope = object : SaverScope {
            override fun canBeSaved(value: Any): Boolean = true
        }
    }
}
