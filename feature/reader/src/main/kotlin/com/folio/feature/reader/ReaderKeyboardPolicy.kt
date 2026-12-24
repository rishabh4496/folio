package com.folio.feature.reader

import androidx.compose.ui.input.key.Key

internal enum class ReaderKeyboardAction {
    FIND,
    CLOSE_SETTINGS,
    SHOW_HUD,
    BACK,
    PREVIOUS_PAGE,
    NEXT_PAGE,
}

/** Returns null for keys that should continue to focused reader controls or text inputs. */
internal fun readerKeyboardAction(
    key: Key,
    controlPressed: Boolean,
    settingsVisible: Boolean,
    hudVisible: Boolean,
    rightToLeft: Boolean,
    shiftPressed: Boolean = false,
    altPressed: Boolean = false,
): ReaderKeyboardAction? {
    if (key == Key.Escape) {
        return when {
            settingsVisible -> ReaderKeyboardAction.CLOSE_SETTINGS
            !hudVisible -> ReaderKeyboardAction.SHOW_HUD
            else -> ReaderKeyboardAction.BACK
        }
    }
    if (settingsVisible || altPressed) return null
    if (controlPressed) {
        return if (key == Key.F) ReaderKeyboardAction.FIND else null
    }

    return when (key) {
        Key.DirectionLeft -> if (rightToLeft) ReaderKeyboardAction.NEXT_PAGE else ReaderKeyboardAction.PREVIOUS_PAGE
        Key.DirectionRight -> if (rightToLeft) ReaderKeyboardAction.PREVIOUS_PAGE else ReaderKeyboardAction.NEXT_PAGE
        Key.DirectionUp -> ReaderKeyboardAction.PREVIOUS_PAGE
        Key.DirectionDown -> ReaderKeyboardAction.NEXT_PAGE
        Key.PageUp -> ReaderKeyboardAction.PREVIOUS_PAGE
        Key.PageDown -> ReaderKeyboardAction.NEXT_PAGE
        Key.Spacebar -> if (shiftPressed) ReaderKeyboardAction.PREVIOUS_PAGE else ReaderKeyboardAction.NEXT_PAGE
        else -> null
    }
}
