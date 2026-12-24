package com.folio.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.folio.core.designsystem.glass.rememberFolioAverageFrameTimeMillis
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode

enum class FolioThemePreset {
    OBSIDIAN_OLED,
    AURORA_LIQUID_GLASS,
    CYBER_SLATE,
    ARCHIVAL_SEPIA,
    E_INK_MONO,
    MATERIAL_DYNAMIC,
}

enum class FolioColorMode {
    SYSTEM,
    LIGHT,
    DARK,
}

val LocalEInkMode = staticCompositionLocalOf { false }
val LocalMotionEnabled = staticCompositionLocalOf { true }
val LocalGlassEnabled = staticCompositionLocalOf { false }
val LocalGlassDensity = staticCompositionLocalOf { 0f }
val LocalAverageFrameTimeMillis = compositionLocalOf { 0f }

@Composable
fun FolioTheme(
    preset: FolioThemePreset = FolioThemePreset.OBSIDIAN_OLED,
    darkTheme: Boolean? = null,
    colorMode: FolioColorMode = FolioColorMode.SYSTEM,
    glassDensity: Float = 0.35f,
    content: @Composable () -> Unit,
) {
    val useDarkTheme = darkTheme ?: defaultDarkTheme(preset, isSystemInDarkTheme(), colorMode)
    val context = LocalContext.current
    val useDynamicColors = preset == FolioThemePreset.MATERIAL_DYNAMIC &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !LocalInspectionMode.current
    val colorScheme = if (useDynamicColors) {
        if (useDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        presetColorScheme(preset, useDarkTheme)
    }
    val isEInk = isEInkPreset(preset)
    val effectiveGlassDensity = effectiveGlassDensity(preset, glassDensity)
    // Register a single FrameMetrics listener per theme tree instead of one per glass widget.
    val averageFrameTimeMillis = if (effectiveGlassDensity > 0f && !isEInk && !LocalInspectionMode.current) {
        rememberFolioAverageFrameTimeMillis()
    } else {
        0f
    }

    CompositionLocalProvider(
        LocalEInkMode provides isEInk,
        LocalMotionEnabled provides themeMotionEnabled(preset),
        LocalGlassEnabled provides (effectiveGlassDensity > 0f),
        LocalGlassDensity provides effectiveGlassDensity,
        LocalAverageFrameTimeMillis provides averageFrameTimeMillis,
    ) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}

/** Public helper so activities can align system bar icon contrast with the active theme preset. */
fun isDarkFolioTheme(
    preset: FolioThemePreset,
    systemDarkTheme: Boolean,
    colorMode: FolioColorMode = FolioColorMode.SYSTEM,
): Boolean = defaultDarkTheme(preset, systemDarkTheme, colorMode)

internal fun isEInkPreset(preset: FolioThemePreset): Boolean = preset == FolioThemePreset.E_INK_MONO

internal fun defaultDarkTheme(
    preset: FolioThemePreset,
    systemDarkTheme: Boolean,
    colorMode: FolioColorMode = FolioColorMode.SYSTEM,
): Boolean =
    when (preset) {
        FolioThemePreset.OBSIDIAN_OLED,
        FolioThemePreset.AURORA_LIQUID_GLASS,
        FolioThemePreset.CYBER_SLATE,
        -> true
        FolioThemePreset.ARCHIVAL_SEPIA, FolioThemePreset.E_INK_MONO -> false
        FolioThemePreset.MATERIAL_DYNAMIC ->
            when (colorMode) {
                FolioColorMode.SYSTEM -> systemDarkTheme
                FolioColorMode.LIGHT -> false
                FolioColorMode.DARK -> true
            }
    }

internal fun themeMotionEnabled(preset: FolioThemePreset): Boolean = !isEInkPreset(preset)

internal fun effectiveGlassDensity(preset: FolioThemePreset, requestedDensity: Float): Float =
    if (isEInkPreset(preset)) 0f else requestedDensity.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f

internal fun presetColorScheme(preset: FolioThemePreset, darkTheme: Boolean): ColorScheme {
    val palette = when (preset) {
        FolioThemePreset.OBSIDIAN_OLED -> if (darkTheme) {
            Palette(
                primary = Color(0xFFA9BFFF), onPrimary = Color(0xFF102653),
                primaryContainer = Color(0xFF1B356D), onPrimaryContainer = Color(0xFFD9E2FF),
                secondary = Color(0xFFB9C5E0), secondaryContainer = Color(0xFF252D40),
                tertiary = Color(0xFFC5CADB), tertiaryContainer = Color(0xFF2D3342),
                background = Color.Black, surface = Color(0xFF101014),
                surfaceVariant = Color(0xFF20242D), outline = Color(0xFF8992A5),
            )
        } else {
            Palette(
                primary = Color(0xFF34559E), onPrimary = Color.White,
                primaryContainer = Color(0xFFDCE5FF), onPrimaryContainer = Color(0xFF0B1D49),
                secondary = Color(0xFF58627A), secondaryContainer = Color(0xFFE0E5F4),
                tertiary = Color(0xFF555E70), tertiaryContainer = Color(0xFFE1E5F0),
                background = Color(0xFFFAF8FF), surface = Color(0xFFF7F3FB),
                surfaceVariant = Color(0xFFE6E8F0), outline = Color(0xFF767B89),
            )
        }

        FolioThemePreset.AURORA_LIQUID_GLASS -> if (darkTheme) {
            Palette(
                primary = Color(0xFF8CEFF2), onPrimary = Color(0xFF00363A),
                primaryContainer = Color(0xFF005056), onPrimaryContainer = Color(0xFFA7F4F6),
                secondary = Color(0xFFB7C9E2), secondaryContainer = Color(0xFF34485D),
                tertiary = Color(0xFFE1B9FF), tertiaryContainer = Color(0xFF4A3560),
                background = Color(0xFF071316), surface = Color(0xFF101D21),
                surfaceVariant = Color(0xFF25363B), outline = Color(0xFF819397),
            )
        } else {
            Palette(
                primary = Color(0xFF006A70), onPrimary = Color.White,
                primaryContainer = Color(0xFFA6F1F1), onPrimaryContainer = Color(0xFF002F32),
                secondary = Color(0xFF526174), secondaryContainer = Color(0xFFD6E3F7),
                tertiary = Color(0xFF72558C), tertiaryContainer = Color(0xFFF1DAFF),
                background = Color(0xFFF5FAFB), surface = Color(0xFFEFF7F8),
                surfaceVariant = Color(0xFFDCE7E8), outline = Color(0xFF6F797A),
            )
        }

        FolioThemePreset.CYBER_SLATE -> if (darkTheme) {
            Palette(
                primary = Color(0xFF8BD0FF), onPrimary = Color(0xFF00344F),
                primaryContainer = Color(0xFF004B6F), onPrimaryContainer = Color(0xFFC7E7FF),
                secondary = Color(0xFFB8C9D8), secondaryContainer = Color(0xFF364957),
                tertiary = Color(0xFFC7C0FF), tertiaryContainer = Color(0xFF3F3A66),
                background = Color(0xFF0B1118), surface = Color(0xFF131D26),
                surfaceVariant = Color(0xFF28343F), outline = Color(0xFF87949E),
            )
        } else {
            Palette(
                primary = Color(0xFF005F88), onPrimary = Color.White,
                primaryContainer = Color(0xFFC7E7FF), onPrimaryContainer = Color(0xFF001E2D),
                secondary = Color(0xFF53616D), secondaryContainer = Color(0xFFD7E4EF),
                tertiary = Color(0xFF5C568A), tertiaryContainer = Color(0xFFE5DFFF),
                background = Color(0xFFF7F9FC), surface = Color(0xFFF0F4F8),
                surfaceVariant = Color(0xFFDDE3EA), outline = Color(0xFF707982),
            )
        }

        FolioThemePreset.ARCHIVAL_SEPIA -> if (darkTheme) {
            Palette(
                primary = Color(0xFFE9BD82), onPrimary = Color(0xFF422B0E),
                primaryContainer = Color(0xFF5B411F), onPrimaryContainer = Color(0xFFFFDDB1),
                secondary = Color(0xFFD5C2A5), secondaryContainer = Color(0xFF4A4031),
                tertiary = Color(0xFFE4B7A6), tertiaryContainer = Color(0xFF563A32),
                background = Color(0xFF19140F), surface = Color(0xFF241D16),
                surfaceVariant = Color(0xFF3A3025), outline = Color(0xFF998A75),
            )
        } else {
            Palette(
                primary = Color(0xFF76501E), onPrimary = Color.White,
                primaryContainer = Color(0xFFFFDDB1), onPrimaryContainer = Color(0xFF281805),
                secondary = Color(0xFF665B4A), secondaryContainer = Color(0xFFEFE1CA),
                tertiary = Color(0xFF805447), tertiaryContainer = Color(0xFFFFDBCE),
                background = Color(0xFFFBF5E9), surface = Color(0xFFF4EBDD),
                surfaceVariant = Color(0xFFE7DCCB), outline = Color(0xFF817666),
            )
        }

        FolioThemePreset.E_INK_MONO -> if (darkTheme) {
            Palette(
                primary = Color.White, onPrimary = Color.Black,
                primaryContainer = Color(0xFF343434), onPrimaryContainer = Color.White,
                secondary = Color(0xFFD2D2D2), secondaryContainer = Color(0xFF292929),
                tertiary = Color(0xFFBDBDBD), tertiaryContainer = Color(0xFF252525),
                background = Color.Black, surface = Color(0xFF080808),
                surfaceVariant = Color(0xFF1C1C1C), outline = Color(0xFF888888),
            )
        } else {
            Palette(
                primary = Color.Black, onPrimary = Color.White,
                primaryContainer = Color(0xFFE0E0E0), onPrimaryContainer = Color.Black,
                secondary = Color(0xFF333333), secondaryContainer = Color(0xFFE5E5E5),
                tertiary = Color(0xFF4A4A4A), tertiaryContainer = Color(0xFFEEEEEE),
                background = Color.White, surface = Color(0xFFFAFAFA),
                surfaceVariant = Color(0xFFE8E8E8), outline = Color(0xFF666666),
            )
        }

        FolioThemePreset.MATERIAL_DYNAMIC -> if (darkTheme) {
            Palette(
                primary = Color(0xFFB8C8FF), onPrimary = Color(0xFF1E2E60),
                primaryContainer = Color(0xFF35467A), onPrimaryContainer = Color(0xFFDEE1FF),
                secondary = Color(0xFFC2C6DD), secondaryContainer = Color(0xFF3B4057),
                tertiary = Color(0xFFE1BBDD), tertiaryContainer = Color(0xFF513B52),
                background = Color(0xFF111318), surface = Color(0xFF191B22),
                surfaceVariant = Color(0xFF444650), outline = Color(0xFF8E909B),
            )
        } else {
            Palette(
                primary = Color(0xFF4B5F99), onPrimary = Color.White,
                primaryContainer = Color(0xFFDEE1FF), onPrimaryContainer = Color(0xFF061944),
                secondary = Color(0xFF5B5F73), secondaryContainer = Color(0xFFE0E2F9),
                tertiary = Color(0xFF76536F), tertiaryContainer = Color(0xFFFDD7F5),
                background = Color(0xFFFAF9FF), surface = Color(0xFFF2F0F7),
                surfaceVariant = Color(0xFFE3E1EC), outline = Color(0xFF777783),
            )
        }
    }

    return palette.toColorScheme(darkTheme)
}

private data class Palette(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val secondaryContainer: Color,
    val tertiary: Color,
    val tertiaryContainer: Color,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val outline: Color,
)

private fun Palette.toColorScheme(darkTheme: Boolean): ColorScheme {
    val onSurface = if (darkTheme) Color(0xFFE4E1E9) else Color(0xFF1B1B1F)
    val onSurfaceVariant = if (darkTheme) Color(0xFFC7C5D0) else Color(0xFF494650)
    val onSecondary = if (darkTheme) Color(0xFF26313A) else Color.White
    val onTertiary = if (darkTheme) Color(0xFF32243A) else Color.White
    return if (darkTheme) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSurface,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onSurface,
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSurface,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onSurface,
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
        )
    }
}
