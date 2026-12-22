package com.folio.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.folio.core.designsystem.theme.FolioTheme
import com.folio.core.designsystem.theme.FolioThemePreset

private class FolioThemePresetPreviewProvider : PreviewParameterProvider<FolioThemePreset> {
    override val values: Sequence<FolioThemePreset> = FolioThemePreset.entries.asSequence()
}

@Preview(name = "Gallery • light • 360dp", widthDp = 360, heightDp = 780, uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
private fun FolioGallery360Light(@PreviewParameter(FolioThemePresetPreviewProvider::class) preset: FolioThemePreset) {
    FolioComponentGallery(preset, darkTheme = false)
}

@Preview(name = "Gallery • dark • 360dp", widthDp = 360, heightDp = 780, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun FolioGallery360Dark(@PreviewParameter(FolioThemePresetPreviewProvider::class) preset: FolioThemePreset) {
    FolioComponentGallery(preset, darkTheme = true)
}

@Preview(name = "Gallery • light • 900dp", widthDp = 900, heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
private fun FolioGallery900Light(@PreviewParameter(FolioThemePresetPreviewProvider::class) preset: FolioThemePreset) {
    FolioComponentGallery(preset, darkTheme = false)
}

@Preview(name = "Gallery • dark • 900dp", widthDp = 900, heightDp = 1100, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun FolioGallery900Dark(@PreviewParameter(FolioThemePresetPreviewProvider::class) preset: FolioThemePreset) {
    FolioComponentGallery(preset, darkTheme = true)
}

@Composable
private fun FolioComponentGallery(preset: FolioThemePreset, darkTheme: Boolean) {
    FolioTheme(preset = preset, darkTheme = darkTheme) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                FolioGlassTopBar(
                    title = "Folio",
                    navigationIcon = { Text("‹", style = MaterialTheme.typography.headlineMedium) },
                    actions = { Text("•••", modifier = Modifier.padding(horizontal = 8.dp)) },
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FolioMediaScopePill(label = "Manga", selected = true)
                        FolioMediaScopePill(label = "Anime", selected = false)
                    }
                    FolioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Continue reading", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Your library, ready when you are.",
                            modifier = Modifier.padding(top = 4.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FolioCoverPoster(
                            title = "The Wandering Library",
                            painter = ColorPainter(MaterialTheme.colorScheme.tertiaryContainer),
                            modifier = Modifier.weight(1f),
                            unreadCount = 12,
                            downloaded = true,
                        )
                        FolioCoverPoster(
                            title = "A Story Beyond the Clouds",
                            painter = ColorPainter(MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier.weight(1f),
                            is4k = true,
                        )
                    }
                    FolioEmptyState(
                        title = "Nothing here yet",
                        message = "Add a source to start filling your library.",
                        action = { Button(onClick = {}) { Text("Browse sources") } },
                    )
                }
            }
            FolioGlassBottomSheet(onDismissRequest = {}) {
                Text("Sort your library", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Choose how Folio orders this collection.",
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = {}) { Text("Recently updated") }
            }
        }
    }
}
