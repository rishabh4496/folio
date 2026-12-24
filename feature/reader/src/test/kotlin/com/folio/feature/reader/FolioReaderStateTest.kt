package com.folio.feature.reader

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun keyboardPagingRespectsReadingDirectionAndHardwarePageKeys() {
        assertEquals(ReaderKeyboardAction.PREVIOUS_PAGE, keyAction(Key.DirectionLeft))
        assertEquals(ReaderKeyboardAction.NEXT_PAGE, keyAction(Key.DirectionRight))
        assertEquals(ReaderKeyboardAction.NEXT_PAGE, keyAction(Key.DirectionLeft, rightToLeft = true))
        assertEquals(ReaderKeyboardAction.PREVIOUS_PAGE, keyAction(Key.DirectionRight, rightToLeft = true))
        assertEquals(ReaderKeyboardAction.PREVIOUS_PAGE, keyAction(Key.PageUp))
        assertEquals(ReaderKeyboardAction.NEXT_PAGE, keyAction(Key.PageDown))
        assertEquals(ReaderKeyboardAction.NEXT_PAGE, keyAction(Key.Spacebar))
        assertEquals(ReaderKeyboardAction.PREVIOUS_PAGE, keyAction(Key.DirectionUp))
        assertEquals(ReaderKeyboardAction.NEXT_PAGE, keyAction(Key.DirectionDown))
    }

    @Test
    fun keyboardEscapeClosesSettingsThenRevealsHudThenNavigatesBack() {
        assertEquals(
            ReaderKeyboardAction.CLOSE_SETTINGS,
            readerKeyboardAction(Key.Escape, controlPressed = false, settingsVisible = true, hudVisible = true, rightToLeft = false),
        )
        assertEquals(
            ReaderKeyboardAction.SHOW_HUD,
            readerKeyboardAction(Key.Escape, controlPressed = false, settingsVisible = false, hudVisible = false, rightToLeft = false),
        )
        assertEquals(
            ReaderKeyboardAction.BACK,
            readerKeyboardAction(Key.Escape, controlPressed = false, settingsVisible = false, hudVisible = true, rightToLeft = false),
        )
    }

    @Test
    fun settingsPassNavigationKeysThroughToFocusedControls() {
        assertNull(keyAction(Key.DirectionLeft, settingsVisible = true))
        assertNull(keyAction(Key.PageDown, settingsVisible = true))
        assertNull(keyAction(Key.Spacebar, settingsVisible = true))
        assertEquals(ReaderKeyboardAction.FIND, keyAction(Key.F, controlPressed = true))
        assertNull(keyAction(Key.F, controlPressed = true, settingsVisible = true))
    }

    @Test
    fun keyboardModifiersHandleShiftSpaceAndPassThroughAltOrCtrlChords() {
        assertEquals(
            ReaderKeyboardAction.PREVIOUS_PAGE,
            readerKeyboardAction(Key.Spacebar, controlPressed = false, shiftPressed = true, altPressed = false, settingsVisible = false, hudVisible = true, rightToLeft = false),
        )
        assertNull(
            readerKeyboardAction(Key.DirectionLeft, controlPressed = false, shiftPressed = false, altPressed = true, settingsVisible = false, hudVisible = true, rightToLeft = false),
        )
        assertNull(
            readerKeyboardAction(Key.DirectionRight, controlPressed = true, shiftPressed = false, altPressed = false, settingsVisible = false, hudVisible = true, rightToLeft = false),
        )
    }

    @Test
    fun readerAutoScrollUsesElapsedFrameTimeAndCapsLongFrames() {
        assertEquals(4f, readerAutoScrollDistance(240f, 16_666_667L), 0.01f)
        assertEquals(2f, readerAutoScrollDistance(240f, 8_333_333L), 0.01f)
        assertEquals(12f, readerAutoScrollDistance(240f, 200_000_000L), 0.01f)
        assertEquals(0f, readerAutoScrollDistance(48f, 0L), 0f)
        assertEquals(0f, readerAutoScrollDistance(Float.NaN, 16_666_667L), 0f)
    }

    @Test
    fun readerPrefetchRangeIncludesOnlyOnePageAroundVisibleContent() {
        assertEquals(0..2, readerPrefetchRange(1, 1, 5))
        assertEquals(7..9, readerPrefetchRange(8, 9, 10))
        assertEquals(IntRange.EMPTY, readerPrefetchRange(0, 0, 0))
    }

    private fun keyAction(
        key: Key,
        controlPressed: Boolean = false,
        settingsVisible: Boolean = false,
        hudVisible: Boolean = true,
        rightToLeft: Boolean = false,
    ) = readerKeyboardAction(key, controlPressed, settingsVisible, hudVisible, rightToLeft)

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
