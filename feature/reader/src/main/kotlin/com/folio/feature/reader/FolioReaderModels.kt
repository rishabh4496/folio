package com.folio.feature.reader

import com.folio.feature.reader.memory.PixelSize
import com.folio.feature.reader.memory.ReaderDecodeBudget

/** Reading direction and paging behavior used by the reader shell. */
enum class FolioReaderLayout(val label: String) {
    MANGA_RTL("Manga RTL"),
    COMIC_LTR("Comic LTR"),
    VERTICAL_PAGED("Vertical"),
    CONTINUOUS_WEBTOON("Webtoon"),
    DUAL_PAGE_SPREAD("Auto spread"),
}

enum class FolioReaderDirection(val label: String) {
    RIGHT_TO_LEFT("Right to left"),
    LEFT_TO_RIGHT("Left to right"),
}

enum class FolioReaderVisualPreset(val label: String) {
    AUTO_HARDWARE_BOOST("Auto boost"),
    CRISP_MANGA_4K("Crisp manga 4K"),
    VIBRANT_MANHWA("Vibrant manhwa"),
    OLED_NIGHT("OLED night"),
    E_INK("E-Ink"),
    CUSTOM("Custom"),
}

enum class FolioReaderTapZone { LEFT, CENTER, RIGHT }

/** Stable key and readable label for a page supplied by the feature or source adapter. */
data class FolioReaderPage(
    val key: String,
    val label: String,
    /** Coil-compatible model such as a URL, Uri, File, or custom Coil model. */
    val imageModel: Any? = null,
    /** Optional source dimensions let the screen bound decode requests to the viewport budget. */
    val sourcePixelSize: PixelSize? = null,
)

data class FolioReaderRgba(
    val red: Float = 0.28f,
    val green: Float = 0.13f,
    val blue: Float = 0.04f,
    val alpha: Float = 0.18f,
) {
    fun normalized(): FolioReaderRgba = copy(
        red = red.coerceIn(0f, 1f),
        green = green.coerceIn(0f, 1f),
        blue = blue.coerceIn(0f, 1f),
        alpha = alpha.coerceIn(0f, 1f),
    )
}

/** Values are renderer-neutral so the image implementation can be supplied independently. */
data class FolioReaderSettings(
    val layout: FolioReaderLayout = FolioReaderLayout.MANGA_RTL,
    val spreadDirection: FolioReaderDirection = FolioReaderDirection.RIGHT_TO_LEFT,
    val visualPreset: FolioReaderVisualPreset = FolioReaderVisualPreset.AUTO_HARDWARE_BOOST,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val gamma: Float = 1f,
    val blackLevel: Float = 0f,
    val sepia: Float = 0f,
    val inverted: Boolean = false,
    val customRgba: FolioReaderRgba = FolioReaderRgba(),
    val eInkMode: Boolean = false,
    val autoScroll: Boolean = false,
    val autoScrollSpeed: Float = 48f,
    val borderCrop: Boolean = false,
    val preloadOnlyOnWifi: Boolean = true,
)

/** Information provided to an injected renderer for decode sizing and cancellation decisions. */
data class FolioReaderRenderContext(
    val settings: FolioReaderSettings,
    val viewportSize: PixelSize,
    val targetDecodeSize: PixelSize?,
    val isOnscreen: Boolean,
    val decodeBudget: ReaderDecodeBudget,
    val onTapZone: (FolioReaderTapZone) -> Unit,
)
