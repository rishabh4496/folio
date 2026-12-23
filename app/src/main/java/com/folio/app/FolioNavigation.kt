package com.folio.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import com.folio.app.posture.DevicePosture
import com.folio.app.posture.LocalDevicePosture
import com.folio.app.posture.rememberDevicePostureState
import com.folio.core.designsystem.glass.folioLiquidGlass
import com.folio.core.designsystem.glass.rememberFolioAverageFrameTimeMillis
import com.folio.core.designsystem.theme.LocalEInkMode
import com.folio.core.designsystem.theme.LocalGlassDensity
import com.folio.feature.reader.FolioReaderPage
import com.folio.feature.reader.FolioReaderScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
sealed interface FolioDestination : NavKey {
    @Serializable
    data object Library : FolioDestination

    @Serializable
    data object Updates : FolioDestination

    @Serializable
    data object History : FolioDestination

    @Serializable
    data object Discover : FolioDestination

    @Serializable
    data object Settings : FolioDestination
}

private data class NavigationItem(
    val destination: FolioDestination,
    val label: String,
    val icon: ImageVector,
)

private val navigationItems = listOf(
    NavigationItem(FolioDestination.Library, "Library", Icons.Filled.Book),
    NavigationItem(FolioDestination.Updates, "Updates", Icons.Filled.Update),
    NavigationItem(FolioDestination.History, "History", Icons.Filled.History),
    NavigationItem(FolioDestination.Discover, "Discover", Icons.Filled.Explore),
    NavigationItem(FolioDestination.Settings, "Settings", Icons.Filled.Settings),
)

@Suppress("DEPRECATION")
@Composable
fun FolioNavigation(activity: ComponentActivity) {
    val posture by rememberDevicePostureState(activity).collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(FolioDestination.Library)
    val windowAdaptiveInfo = currentWindowAdaptiveInfo(supportLargeAndXLargeWidth = true)
    val windowSizeClass = windowAdaptiveInfo.windowSizeClass
    val isCompact = !windowSizeClass.isAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND, 0)
    val isExpanded = windowSizeClass.isAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND, 0)
    val navigationSuiteType = when {
        isExpanded -> NavigationSuiteType.NavigationDrawer
        isCompact -> NavigationSuiteType.None
        else -> NavigationSuiteType.NavigationRail
    }

    CompositionLocalProvider(LocalDevicePosture provides posture) {
        NavigationSuiteScaffold(
            navigationSuiteType = navigationSuiteType,
            navigationItems = {
                if (!isCompact) {
                    navigationItems.forEach { item ->
                        NavigationSuiteItem(
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) },
                            selected = backStack.lastOrNull() == item.destination,
                            onClick = {
                                if (backStack.lastOrNull() != item.destination) backStack.add(item.destination)
                            },
                        )
                    }
                }
            },
        ) {
            Box(Modifier.fillMaxSize()) {
                NavDisplay(
                    modifier = if (isCompact) {
                        Modifier.fillMaxSize().padding(bottom = 88.dp)
                    } else {
                        Modifier.fillMaxSize()
                    },
                    backStack = backStack,
                    onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                    ),
                    entryProvider = entryProvider {
                        entry<FolioDestination.Library> {
                            AdaptiveListDetailDestination(
                                title = "Library",
                                rows = emptyList(),
                                listContent = { onSelect -> FolioLibraryDemoScreen(onTitleClick = onSelect) },
                                detailContent = { selection, onBack ->
                                    FolioReaderScreen(
                                        mediaTitle = selection,
                                        unitTitle = "Volume 4 · Chapter 42",
                                        pages = demoReaderPages,
                                        initialPage = 11,
                                        onBack = onBack,
                                    )
                                },
                            )
                        }
                        entry<FolioDestination.Updates> { PlaceholderDestination("Updates", "Recent source updates") }
                        entry<FolioDestination.History> { PlaceholderDestination("History", "Recently read") }
                        entry<FolioDestination.Discover> {
                            AdaptiveListDetailDestination("Discover", listOf("Sources", "Popular", "Latest"))
                        }
                        entry<FolioDestination.Settings> {
                            AdaptiveListDetailDestination("Settings", listOf("General", "Storage", "Backup", "Extensions"))
                        }
                    },
                )
                if (isCompact) {
                    FloatingGlassNavigationBar(
                        selectedDestination = backStack.lastOrNull(),
                        onSelectDestination = { destination ->
                            if (backStack.lastOrNull() != destination) backStack.add(destination)
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingGlassNavigationBar(
    selectedDestination: NavKey?,
    onSelectDestination: (FolioDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glassDensity = LocalGlassDensity.current
    val isEInk = LocalEInkMode.current
    val averageFrameTimeMillis = if (glassDensity > 0f && !isEInk) {
        rememberFolioAverageFrameTimeMillis()
    } else {
        0f
    }
    val glassModifier = if (glassDensity > 0f && !isEInk) {
        Modifier.folioLiquidGlass(glassDensity, isEInk, averageFrameTimeMillis, RoundedCornerShape(30.dp))
    } else {
        Modifier
    }
    Surface(
        modifier = modifier
            .then(glassModifier)
            .fillMaxWidth(0.96f)
            .navigationBarsPadding()
            .padding(bottom = 10.dp),
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surface.copy(
            alpha = if (isEInk) 1f else (1f - glassDensity * 0.65f).coerceIn(0.5f, 1f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        tonalElevation = 5.dp,
        shadowElevation = 10.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigationItems.forEach { item ->
                NavigationBarItem(
                    selected = selectedDestination == item.destination,
                    onClick = { onSelectDestination(item.destination) },
                    icon = { Icon(item.icon, contentDescription = item.label) },
                    label = { Text(item.label, maxLines = 1) },
                    alwaysShowLabel = false,
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun AdaptiveListDetailDestination(
    title: String,
    rows: List<String>,
    listContent: (@Composable (onSelect: (String) -> Unit) -> Unit)? = null,
    detailContent: (@Composable (selection: String, onBack: () -> Unit) -> Unit)? = null,
) {
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()
    val coroutineScope = rememberCoroutineScope()
    val postureLabel = when (LocalDevicePosture.current) {
        DevicePosture.Normal -> "Single screen"
        is DevicePosture.Book -> "Book posture"
        is DevicePosture.Tabletop -> "Tabletop posture"
    }

    NavigableListDetailPaneScaffold(
        navigator = navigator,
        listPane = {
            AnimatedPane {
                if (listContent != null) {
                    listContent { selection ->
                        coroutineScope.launch {
                            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, selection)
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = "$title · $postureLabel",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(16.dp),
                        )
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(rows) { row ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        coroutineScope.launch {
                                            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, row)
                                        }
                                    },
                                ) { Text(row) }
                            }
                        }
                    }
                }
            }
        },
        detailPane = {
            AnimatedPane {
                val selection = navigator.currentDestination?.contentKey
                if (selection != null && detailContent != null) {
                    detailContent(selection) {
                        coroutineScope.launch { navigator.navigateBack() }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                        Text(title, style = MaterialTheme.typography.headlineSmall)
                        Text(selection ?: "Choose an item from $title.", modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        },
    )
}

private val demoReaderPages = List(24) { index ->
    FolioReaderPage(key = "demo-page-${index + 1}", label = "Page ${index + 1}")
}

@Composable
private fun PlaceholderDestination(title: String, description: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(description, style = MaterialTheme.typography.bodyLarge)
    }
}
