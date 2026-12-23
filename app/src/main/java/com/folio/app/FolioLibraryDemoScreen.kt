package com.folio.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.folio.core.designsystem.component.FolioCoverPoster
import com.folio.core.designsystem.component.FolioEmptyState
import com.folio.core.designsystem.component.FolioGlassCard
import com.folio.core.designsystem.component.FolioGlassTopBar
import com.folio.core.designsystem.component.FolioMediaScopePill

private enum class LibraryScope(val label: String) {
    MANGA("Manga"),
    ANIME("Anime"),
}

private data class DemoLibraryTitle(
    val title: String,
    val detail: String,
    val scope: LibraryScope,
    val unreadCount: Int = 0,
    val downloaded: Boolean = false,
    val is4k: Boolean = false,
    val favorite: Boolean = false,
    val artwork: List<Color>,
)

private val demoLibraryTitles = listOf(
    DemoLibraryTitle(
        title = "The Apothecary Diaries",
        detail = "Historical mystery · 42 chapters",
        scope = LibraryScope.MANGA,
        unreadCount = 3,
        favorite = true,
        artwork = listOf(Color(0xFF283C55), Color(0xFF9A6B75), Color(0xFFE4BD88)),
    ),
    DemoLibraryTitle(
        title = "Witch Hat Atelier",
        detail = "Fantasy · 68 chapters",
        scope = LibraryScope.MANGA,
        unreadCount = 8,
        downloaded = true,
        favorite = true,
        artwork = listOf(Color(0xFF353A61), Color(0xFF817AA4), Color(0xFFE8C98F)),
    ),
    DemoLibraryTitle(
        title = "Blue Period",
        detail = "Coming of age · 55 chapters",
        scope = LibraryScope.MANGA,
        downloaded = true,
        artwork = listOf(Color(0xFF2B5367), Color(0xFF53869A), Color(0xFFE6A16F)),
    ),
    DemoLibraryTitle(
        title = "Frieren: Beyond Journey's End",
        detail = "Adventure · 139 chapters",
        scope = LibraryScope.MANGA,
        unreadCount = 5,
        artwork = listOf(Color(0xFF3E5B69), Color(0xFF89A79A), Color(0xFFE7D3A3)),
    ),
    DemoLibraryTitle(
        title = "Skip and Loafer",
        detail = "Slice of life · 62 chapters",
        scope = LibraryScope.MANGA,
        favorite = true,
        artwork = listOf(Color(0xFF5D536E), Color(0xFFA98A90), Color(0xFFF0D8A8)),
    ),
    DemoLibraryTitle(
        title = "A Place Further Than the Universe",
        detail = "Adventure · 13 episodes",
        scope = LibraryScope.ANIME,
        unreadCount = 2,
        downloaded = true,
        is4k = true,
        favorite = true,
        artwork = listOf(Color(0xFF234F70), Color(0xFF45A2B2), Color(0xFFE8B56C)),
    ),
    DemoLibraryTitle(
        title = "Violet Evergarden",
        detail = "Drama · 14 episodes",
        scope = LibraryScope.ANIME,
        downloaded = true,
        is4k = true,
        artwork = listOf(Color(0xFF405A76), Color(0xFF8798B3), Color(0xFFE9C9B7)),
    ),
    DemoLibraryTitle(
        title = "Keep Your Hands Off Eizouken!",
        detail = "Comedy · 12 episodes",
        scope = LibraryScope.ANIME,
        unreadCount = 4,
        artwork = listOf(Color(0xFF244C3D), Color(0xFF85A36A), Color(0xFFE7B968)),
    ),
)

/** A small, interactive library showcase used until the real library data flow is connected. */
@Composable
fun FolioLibraryDemoScreen(
    modifier: Modifier = Modifier,
    onTitleClick: (String) -> Unit = {},
) {
    var scope by remember { mutableStateOf(LibraryScope.MANGA) }
    var filter by remember { mutableStateOf("All") }
    var searchExpanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val visibleTitles = remember(scope, filter, query) {
        demoLibraryTitles.filter { title ->
            title.scope == scope &&
                title.title.contains(query, ignoreCase = true) &&
                when (filter) {
                    "Favorites" -> title.favorite
                    "Downloaded" -> title.downloaded
                    else -> true
                }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        FolioGlassTopBar(
            title = "Library",
            actions = {
                IconButton(onClick = { searchExpanded = !searchExpanded }) {
                    Icon(Icons.Outlined.Search, contentDescription = "Search library")
                }
                IconButton(
                    onClick = {
                        filter = if (filter == "All") "Favorites" else if (filter == "Favorites") "Downloaded" else "All"
                    },
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = "Change library filter")
                }
            },
        )

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 156.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LibraryScope.entries.forEach { item ->
                            FolioMediaScopePill(
                                label = item.label,
                                selected = scope == item,
                                onClick = { scope = item },
                            )
                        }
                    }
                    if (searchExpanded) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Search your ${scope.label.lowercase()} shelf") },
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("All", "Favorites", "Downloaded").forEach { item ->
                            FolioMediaScopePill(
                                label = item,
                                selected = filter == item,
                                onClick = { filter = item },
                            )
                        }
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                ContinueReadingCard(scope, onClick = { onTitleClick(continueReadingTitle(scope).title) })
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("On your shelf", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${visibleTitles.size} ${if (visibleTitles.size == 1) "title" else "titles"} ready for later",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "Recently added",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (visibleTitles.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FolioEmptyState(
                        title = "No titles match",
                        message = "Try another filter or search term to explore your shelf.",
                    )
                }
            } else {
                items(visibleTitles, key = { it.title }) { title ->
                    ShelfTitleCard(title, onClick = { onTitleClick(title.title) })
                }
            }
        }
    }
}

private fun continueReadingTitle(scope: LibraryScope): DemoLibraryTitle = if (scope == LibraryScope.MANGA) {
    demoLibraryTitles.first()
} else {
    demoLibraryTitles.first { it.scope == LibraryScope.ANIME }
}

@Composable
private fun ContinueReadingCard(scope: LibraryScope, onClick: () -> Unit) {
    val continueTitle = continueReadingTitle(scope)
    val chapterLabel = if (scope == LibraryScope.MANGA) "Volume 4 · Chapter 42" else "Season 1 · Episode 8"
    val kicker = if (scope == LibraryScope.MANGA) "PICK UP WHERE YOU LEFT OFF" else "CONTINUE WATCHING"
    val painter = remember(continueTitle) { FolioCoverPainter(continueTitle.artwork) }

    FolioGlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FolioCoverPoster(
                title = continueTitle.title,
                painter = painter,
                modifier = Modifier.width(82.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    kicker,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    continueTitle.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    chapterLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(4.dp)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                    Button(onClick = onClick) {
                    Text(if (scope == LibraryScope.MANGA) "Continue reading" else "Resume episode")
                }
            }
        }
    }
}

@Composable
private fun ShelfTitleCard(title: DemoLibraryTitle, onClick: () -> Unit) {
    val painter = remember(title) { FolioCoverPainter(title.artwork) }
    FolioGlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        FolioCoverPoster(
            title = title.title,
            painter = painter,
            modifier = Modifier.fillMaxWidth(),
            unreadCount = title.unreadCount,
            downloaded = title.downloaded,
            is4k = title.is4k,
            contentDescription = "${title.title} cover",
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = title.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = title.detail,
            modifier = Modifier.padding(top = 3.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private class FolioCoverPainter(private val colors: List<Color>) : Painter() {
    override val intrinsicSize: Size = Size.Unspecified

    override fun DrawScope.onDraw() {
        val first = colors[0]
        val second = colors[1]
        val accent = colors[2]
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(first, second, accent.copy(alpha = 0.88f)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
        )
        drawCircle(
            color = accent.copy(alpha = 0.28f),
            radius = size.minDimension * 0.38f,
            center = Offset(size.width * 0.83f, size.height * 0.26f),
        )
        drawRect(
            color = Color.Black.copy(alpha = 0.11f),
            topLeft = Offset(size.width * 0.08f, size.height * 0.58f),
            size = Size(size.width * 0.72f, size.height * 0.012f),
        )
    }
}
