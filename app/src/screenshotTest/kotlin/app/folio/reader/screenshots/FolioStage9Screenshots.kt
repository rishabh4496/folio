package app.folio.reader.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.folio.app.FolioLibraryDemoScreen
import com.folio.core.designsystem.component.FolioCoverPoster
import com.folio.core.designsystem.component.FolioGlassCard
import com.folio.core.designsystem.component.FolioGlassTopBar
import com.folio.core.designsystem.component.FolioMediaScopePill
import com.folio.core.designsystem.theme.FolioTheme
import com.folio.core.designsystem.theme.FolioThemePreset
import com.folio.feature.player.ui.Anime4KPreset
import com.folio.feature.player.ui.PlayerPosture
import com.folio.feature.player.ui.PlayerScreen
import com.folio.feature.player.ui.PlayerUiState

class FolioThemePresetProvider : PreviewParameterProvider<FolioThemePreset> {
    override val values = FolioThemePreset.entries.asSequence()
}

// Layoutlib renders stable flat surfaces here; AgslShaderRenderTest covers shader output on devices.
@PreviewTest
@Preview(
    name = "Library · phone · large text",
    widthDp = 360,
    heightDp = 800,
    fontScale = 2f,
    apiLevel = 35,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Preview(
    name = "Library · portrait tablet",
    widthDp = 700,
    heightDp = 1000,
    fontScale = 1f,
    apiLevel = 35,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Preview(
    name = "Library · landscape desktop",
    widthDp = 1280,
    heightDp = 800,
    fontScale = 1f,
    apiLevel = 35,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
fun LibraryResponsiveScreenshot(
    @PreviewParameter(FolioThemePresetProvider::class) preset: FolioThemePreset,
) {
    FolioTheme(preset = preset, darkTheme = true, glassDensity = 0f) {
        FolioLibraryDemoScreen(Modifier.fillMaxSize())
    }
}

@PreviewTest
@Preview(
    name = "Library · compact · light themes",
    widthDp = 360,
    heightDp = 800,
    fontScale = 1f,
    apiLevel = 35,
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    showBackground = true,
)
@Composable
fun LibraryLightThemeScreenshot(
    @PreviewParameter(FolioThemePresetProvider::class) preset: FolioThemePreset,
) {
    FolioTheme(preset = preset, darkTheme = false, glassDensity = 0f) {
        FolioLibraryDemoScreen(Modifier.fillMaxSize())
    }
}

@PreviewTest
@Preview(
    name = "Series detail · compact phone",
    widthDp = 360,
    heightDp = 800,
    apiLevel = 35,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Preview(
    name = "Series detail · master detail desktop",
    widthDp = 1280,
    heightDp = 800,
    apiLevel = 35,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
fun SeriesDetailLayoutScreenshot(
    @PreviewParameter(FolioThemePresetProvider::class) preset: FolioThemePreset,
) {
    FolioTheme(preset = preset, darkTheme = true, glassDensity = 0f) {
        SeriesDetailFixture()
    }
}

@Composable
private fun SeriesDetailFixture() {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val isMasterDetail = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize()) {
            if (isMasterDetail) {
                Column(
                    modifier = Modifier.weight(0.72f).fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Library · 142 series", style = MaterialTheme.typography.titleMedium)
                    listOf("The Apothecary Diaries", "Frieren", "Blue Period", "Witch Hat Atelier").forEachIndexed { index, title ->
                        FolioGlassCard(Modifier.fillMaxWidth()) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(if (index == 0) "Selected · 3 unread" else "Updated this week", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            Column(Modifier.weight(if (isMasterDetail) 1.7f else 1f).fillMaxSize()) {
                FolioGlassTopBar(title = "The Apothecary Diaries", navigationIcon = { Text("‹") })
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FolioCoverPoster(
                        title = "The Apothecary Diaries",
                        modifier = Modifier.weight(0.68f),
                        unreadCount = 3,
                        downloaded = true,
                    )
                    Column(Modifier.weight(1.32f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("The Apothecary Diaries", style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text("Historical mystery · drama · palace intrigue", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Maomao investigates strange events within the imperial court.",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = {}) { Text("Read") }
                    TextButton(onClick = {}) { Text("Favorite") }
                    TextButton(onClick = {}) { Text("Track") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FolioMediaScopePill(label = "Chapters", selected = true)
                    FolioMediaScopePill(label = "Volumes", selected = false)
                }
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("Volume 14", "Chapter 74 · The medicine maker", "Chapter 73 · A quiet afternoon").forEach { title ->
                        FolioGlassCard(Modifier.fillMaxWidth()) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Official release · 12 pages", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Reader · glass controls sheet",
    widthDp = 390,
    heightDp = 840,
    apiLevel = 35,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
fun ReaderGlassSheetScreenshot(
    @PreviewParameter(FolioThemePresetProvider::class) preset: FolioThemePreset,
) {
    FolioTheme(preset = preset, darkTheme = true, glassDensity = 0f) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.fillMaxSize()) {
                FolioGlassTopBar(title = "Chapter 74")
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("The medicine maker's quiet afternoon", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "A few pages remain in this chapter. Your reading position is saved locally.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    repeat(4) {
                        Text(
                            "The palace corridor was still, apart from a distant set of footsteps.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                    tonalElevation = 8.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            modifier = Modifier.align(Alignment.CenterHorizontally).height(4.dp).fillMaxWidth(0.12f),
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        ) {}
                        Text("Reader controls", style = MaterialTheme.typography.titleLarge)
                        Text("Page flow", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FolioMediaScopePill("Manga RTL", selected = true)
                            FolioMediaScopePill("Webtoon", selected = false)
                        }
                        Text("Visual preset", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FolioMediaScopePill("Auto boost", selected = true)
                            FolioMediaScopePill("Crisp 4K", selected = false)
                        }
                        Text("Brightness", style = MaterialTheme.typography.labelLarge)
                        Text("Tap zones · Left / Center / Right", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {}) { Text("Done") }
                    }
                }
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Player · foldable tabletop",
    widthDp = 840,
    heightDp = 640,
    apiLevel = 35,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
fun PlayerTabletopScreenshot() {
    FolioTheme(preset = FolioThemePreset.AURORA_LIQUID_GLASS, darkTheme = true, glassDensity = 0f) {
        PlayerScreen(
            player = null,
            state = PlayerUiState(
                title = "Frieren: Beyond Journey's End",
                subtitle = "Episode 18 · First-Class Mage Exam",
                positionMillis = 812_000,
                bufferedPositionMillis = 1_200_000,
                durationMillis = 1_440_000,
                playbackSpeed = 1f,
                qualityLabel = "1080p · HDR",
                hasHdr = true,
                anime4kPreset = Anime4KPreset.MODE_A,
                enhancementStatus = "Upscaled: Mode A",
                audioTracks = listOf(com.folio.feature.player.ui.PlayerTrackOption("ja", "Japanese")),
                selectedAudioTrackId = "ja",
                subtitleTracks = listOf(com.folio.feature.player.ui.PlayerTrackOption("en", "English · ASS")),
                selectedSubtitleTrackId = "en",
            ),
            callbacks = com.folio.feature.player.ui.PlayerCallbacks(),
            posture = PlayerPosture.TABLETOP,
        )
    }
}
