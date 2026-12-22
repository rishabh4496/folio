package com.folio.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolioThemePaletteTest {
    @Test
    fun everyPresetSelectsAStableDistinctLightPalette() {
        val palettes = FolioThemePreset.values().map { preset ->
            presetColorScheme(preset, darkTheme = false)
        }

        assertEquals(FolioThemePreset.values().size, palettes.map { it.primary }.toSet().size)
        assertNotEquals(palettes[0].background, palettes[1].background)
    }

    @Test
    fun eInkPaletteUsesMonochromeSurfacesInBothModes() {
        val light = presetColorScheme(FolioThemePreset.E_INK_MONO, darkTheme = false)
        val dark = presetColorScheme(FolioThemePreset.E_INK_MONO, darkTheme = true)

        assertEquals(Color.White, light.background)
        assertEquals(Color.Black, light.primary)
        assertEquals(Color.Black, dark.background)
        assertEquals(Color.White, dark.primary)
        val surfaces = listOf(
            light.background,
            light.surface,
            light.surfaceVariant,
            dark.background,
            dark.surface,
            dark.surfaceVariant,
        )
        assertTrue(surfaces.all { it.red == it.green && it.green == it.blue })
        assertFalse(themeMotionEnabled(FolioThemePreset.E_INK_MONO))
        assertEquals(0f, effectiveGlassDensity(FolioThemePreset.E_INK_MONO, 1f))
    }

    @Test
    fun obsidianOledUsesTrueBlackWithCobaltHighlights() {
        val dark = presetColorScheme(FolioThemePreset.OBSIDIAN_OLED, darkTheme = true)

        assertEquals(Color.Black, dark.background)
        assertEquals(Color(0xFFA9BFFF), dark.primary)
    }

    @Test
    fun materialDynamicHasAStaticFallbackPalette() {
        val light = presetColorScheme(FolioThemePreset.MATERIAL_DYNAMIC, darkTheme = false)
        val dark = presetColorScheme(FolioThemePreset.MATERIAL_DYNAMIC, darkTheme = true)

        assertNotEquals(light.primary, dark.primary)
        assertNotEquals(light.background, dark.background)
    }
}
