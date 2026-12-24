package com.folio.feature.settings

import android.content.Context
import com.folio.core.designsystem.theme.FolioColorMode
import com.folio.core.designsystem.theme.FolioThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FolioSettingsPreferencesTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("folio_setup", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun persistsThemeColorModeGlassDensityAndLanguages() {
        val languages = setOf("en", "ja", "zh")

        FolioSettingsPreferences.setTheme(context, FolioThemePreset.CYBER_SLATE)
        FolioSettingsPreferences.setColorMode(context, FolioColorMode.DARK)
        FolioSettingsPreferences.setGlassDensity(context, 0.72f)
        FolioSettingsPreferences.setLanguages(context, languages)

        assertEquals(FolioThemePreset.CYBER_SLATE, FolioSettingsPreferences.theme(context))
        assertEquals(FolioColorMode.DARK, FolioSettingsPreferences.colorMode(context))
        assertEquals(0.72f, FolioSettingsPreferences.glassDensity(context), 0f)
        assertEquals(languages, FolioSettingsPreferences.languages(context))
    }

    @Test
    fun glassDensityClampsToSupportedRangeAndRejectsNan() {
        FolioSettingsPreferences.setGlassDensity(context, 2f)
        assertEquals(1f, FolioSettingsPreferences.glassDensity(context), 0f)

        assertThrows(IllegalArgumentException::class.java) {
            FolioSettingsPreferences.setGlassDensity(context, Float.NaN)
        }
    }

    @Test
    fun languagePreferenceCannotBeCleared() {
        assertThrows(IllegalArgumentException::class.java) {
            FolioSettingsPreferences.setLanguages(context, emptySet())
        }
        assertFalse(FolioSettingsPreferences.languages(context).isEmpty())
    }
}
