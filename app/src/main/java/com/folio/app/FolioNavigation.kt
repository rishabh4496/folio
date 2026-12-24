package com.folio.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.folio.app.widget.FolioWidgetResume
import com.folio.app.widget.FolioWidgetResumeStore
import com.folio.core.designsystem.glass.folioLiquidGlass
import com.folio.core.designsystem.theme.LocalAverageFrameTimeMillis
import com.folio.core.designsystem.theme.LocalEInkMode
import com.folio.core.designsystem.theme.LocalGlassDensity
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.SourceContentRating
import com.folio.core.domain.model.UnifiedAnimeSource
import com.folio.core.domain.model.UnifiedMangaSource
import com.folio.core.domain.model.UnifiedSourceDescriptor
import com.folio.core.domain.repository.ExtensionRepoRepository
import com.folio.core.domain.repository.LibraryRepository
import com.folio.feature.browse.ui.BrowseExtensionListing
import com.folio.feature.browse.ui.ExtensionActionState
import com.folio.feature.browse.search.GlobalSearchFilters
import com.folio.feature.browse.search.GlobalSearchHit
import com.folio.feature.browse.search.GlobalSourceSearch
import com.folio.source.bridge.ContentRating
import com.folio.source.bridge.ExtensionCandidate
import com.folio.source.bridge.ExtensionRepoRefreshState
import com.folio.feature.browse.ui.BrowseScreen
import com.folio.feature.library.HistoryScreen
import com.folio.feature.library.LibraryScreen
import com.folio.feature.library.SeriesDetailScreen
import com.folio.feature.library.UpdatesScreen
import com.folio.feature.settings.ContentFilter
import com.folio.feature.settings.FolioSettingsPreferences
import com.folio.feature.settings.SettingsScreen
import com.folio.source.bridge.UnifiedSourceManager
import com.folio.source.parsers.BuiltInParserRegistry
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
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
fun FolioNavigation(
    activity: MainActivity,
    sourceManager: UnifiedSourceManager,
    builtInParserRegistry: BuiltInParserRegistry,
    libraryRepository: LibraryRepository,
    extensionRepoRepository: ExtensionRepoRepository,
    extensionRepoRefreshState: kotlinx.coroutines.flow.StateFlow<ExtensionRepoRefreshState>,
    onSyncRepositories: () -> Unit,
    onImportParserPlugin: (android.net.Uri) -> Unit,
    onCheckParserUpdates: () -> Unit = {},
    initialMediaId: Long? = null,
    onWidgetMediaConsumed: () -> Unit = {},
) {
    val initialFamilyMode: Boolean = FolioSettingsPreferences.familyMode(activity)
    var familyMode by remember(activity) { mutableStateOf<Boolean>(initialFamilyMode) }
    val initialContentFilter: ContentFilter = FolioSettingsPreferences.contentFilter(activity)
    var contentFilter by remember(activity) { mutableStateOf(initialContentFilter) }
    var preferredLanguageCodes by remember(activity) {
        mutableStateOf(FolioSettingsPreferences.languages(activity))
    }
    val allowAdult = !familyMode && contentFilter == ContentFilter.ADULT
    val mangaSourcesFlow = remember(sourceManager, allowAdult) {
        sourceManager.observeMangaSources(includeAdult = allowAdult)
    }
    val mangaSources by mangaSourcesFlow.collectAsStateWithLifecycle(initialValue = emptyList<UnifiedMangaSource>())
    val animeSourcesFlow = remember(sourceManager) {
        sourceManager.observeAnimeSources()
    }
    val animeSources by animeSourcesFlow.collectAsStateWithLifecycle(initialValue = emptyList<UnifiedAnimeSource>())
    val visibleMangaSources = mangaSources.filter { contentFilter.allows(it.descriptor.contentRating, familyMode) }
    val visibleAnimeSources = animeSources.filter { contentFilter.allows(it.descriptor.contentRating, familyMode) }
    val sourceDescriptors: List<UnifiedSourceDescriptor> = remember(visibleMangaSources, visibleAnimeSources) {
        (visibleMangaSources.map { it.descriptor } + visibleAnimeSources.map { it.descriptor }).distinctBy { it.id }
    }
    var searchResults by remember { mutableStateOf(emptyList<GlobalSearchHit>()) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    val extensionRefresh by extensionRepoRefreshState.collectAsStateWithLifecycle()
    val extensionCandidates = remember(extensionRefresh.catalogs) {
        extensionRefresh.catalogs.values.flatMap { it.extensions }
            .groupBy(ExtensionCandidate::packageName)
            .values
            .map { candidates -> candidates.maxBy(ExtensionCandidate::versionCode) }
    }
    val extensionCandidateByPackage = remember(extensionCandidates) { extensionCandidates.associateBy(ExtensionCandidate::packageName) }
    val repositoriesByUrl = remember(extensionRefresh.catalogs) {
        extensionRefresh.catalogs.values.associate { it.repository.url to it.repository }
    }
    var installedExtensionVersions by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }
    LaunchedEffect(extensionCandidates, activity.extensionActionStates) {
        installedExtensionVersions = withContext(Dispatchers.IO) {
            extensionCandidates.associate { candidate ->
                candidate.packageName to activity.installedExtensionVersionCode(candidate.packageName)
            }
        }
    }
    val extensionListings = remember(extensionCandidates, installedExtensionVersions, repositoriesByUrl, activity.extensionActionStates, contentFilter, familyMode) {
        extensionCandidates.map { candidate ->
            val installedVersion = installedExtensionVersions[candidate.packageName]
            BrowseExtensionListing(
                packageName = candidate.packageName,
                name = candidate.name,
                versionName = candidate.versionName,
                versionCode = candidate.versionCode,
                language = candidate.language,
                contentRating = when (candidate.contentRating) {
                    ContentRating.SAFE -> SourceContentRating.SAFE
                    ContentRating.MIXED -> SourceContentRating.MIXED
                    ContentRating.ADULT -> SourceContentRating.ADULT
                },
                sourceCount = candidate.sources.size,
                signingFingerprint = candidate.signingKeyFingerprint,
                isInstalled = installedVersion != null,
                updateAvailable = installedVersion?.let { candidate.versionCode > it } == true,
                actionState = activity.extensionActionStates[candidate.packageName] ?: ExtensionActionState.READY,
                repositoryName = repositoriesByUrl[candidate.repositoryUrl]?.name,
            )
        }.filter { contentFilter.allows(it.contentRating, familyMode) }
    }
    val visibleSearchResults = searchResults.filter { hit ->
        val itemRating = hit.item.contentRating?.let { raw ->
            runCatching { SourceContentRating.valueOf(raw) }.getOrNull()
        }
        contentFilter.allows(hit.source.contentRating, familyMode) &&
            (itemRating == null || contentFilter.allows(itemRating, familyMode))
    }
    val coroutineScope = rememberCoroutineScope()
    val posture by rememberDevicePostureState(activity).collectAsStateWithLifecycle()
    val openExternalUrl: (String) -> Unit = { rawUrl ->
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        if (uri != null && (scheme == "https" || scheme == "http")) {
            runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        }
    }
    val shareSeries: (String, String) -> Unit = { title, rawUrl ->
        val shareText = if (rawUrl.isNotBlank()) "$title\n$rawUrl" else title
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        runCatching { activity.startActivity(Intent.createChooser(intent, "Share $title")) }
    }
    val backStack = rememberNavBackStack(FolioDestination.Library)
    var widgetMediaSelection by remember { mutableStateOf<Long?>(null) }
    val navigateToTab: (FolioDestination) -> Unit = { destination ->
        if (backStack.lastOrNull() != destination) {
            backStack.removeAll { it == destination }
            if (destination == FolioDestination.Library) {
                backStack.clear()
            }
            backStack.add(destination)
        }
    }
    LaunchedEffect(initialMediaId) {
        if (initialMediaId != null) {
            widgetMediaSelection = initialMediaId
            navigateToTab(FolioDestination.Library)
            onWidgetMediaConsumed()
        }
    }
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
                            onClick = { navigateToTab(item.destination) },
                        )
                    }
                }
            },
        ) {
            Box(Modifier.fillMaxSize().imePadding()) {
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
                                initialSelection = widgetMediaSelection?.toString(),
                                listContent = { onSelect ->
                                    LibraryScreen(
                                        onOpen = { media -> onSelect(media.id.toString()) },
                                        onDownload = { mediaIds ->
                                            mediaIds.forEach { mediaId ->
                                                coroutineScope.launch {
                                                    libraryRepository.observeMedia(mediaId).first()?.let(activity::downloadMedia)
                                                }
                                            }
                                        },
                                    )
                                },
                                detailContent = { selection, onBack ->
                                    selection.toLongOrNull()?.let { mediaId ->
                                        SeriesDetailScreen(
                                            mediaId = mediaId,
                                            onBack = onBack,
                                            onDownload = activity::downloadMedia,
                                            onOpenWebView = { media -> openExternalUrl(media.url) },
                                            onShare = { media -> shareSeries(media.title, media.url) },
                                        )
                                    }
                                },
                            )
                        }
                        entry<FolioDestination.Updates> { UpdatesScreen() }
                        entry<FolioDestination.History> {
                            AdaptiveListDetailDestination(
                                title = "History",
                                rows = emptyList(),
                                listContent = { onSelect ->
                                    HistoryScreen(onResume = { history ->
                                        coroutineScope.launch {
                                            libraryRepository.observeMedia(history.mediaId).first()?.let { media ->
                                                FolioWidgetResumeStore.publish(
                                                    activity,
                                                    FolioWidgetResume(
                                                        media.id,
                                                        media.title,
                                                        "${history.mediaType.name.lowercase()} · unit ${history.chapterOrEpisodeId}",
                                                        if (history.mediaType == MediaType.MANGA) "manga" else "anime",
                                                        media.thumbnailUrl,
                                                    ),
                                                )
                                            }
                                            onSelect(history.mediaId.toString())
                                        }
                                    })
                                },
                                detailContent = { selection, onBack ->
                                    selection.toLongOrNull()?.let { mediaId ->
                                        SeriesDetailScreen(
                                            mediaId = mediaId,
                                            onBack = onBack,
                                            onDownload = activity::downloadMedia,
                                            onOpenWebView = { media -> openExternalUrl(media.url) },
                                            onShare = { media -> shareSeries(media.title, media.url) },
                                        )
                                    }
                                },
                            )
                        }
                        entry<FolioDestination.Discover> {
                            BrowseScreen(
                                descriptors = sourceDescriptors,
                                preferredLanguageCodes = preferredLanguageCodes,
                                extensionRepoRepository = extensionRepoRepository,
                                extensionListings = extensionListings,
                                extensionLoading = extensionRefresh.isRefreshing,
                                extensionError = if (extensionRefresh.errors.isEmpty()) null else "One or more extension stores could not be loaded.",
                                searchResults = visibleSearchResults,
                                onRefreshExtensions = onSyncRepositories,
                                onInstallExtension = { listing ->
                                    extensionCandidateByPackage[listing.packageName]?.let { candidate ->
                                        repositoriesByUrl[candidate.repositoryUrl]?.let { repository -> activity.installExtension(candidate, repository, update = false) }
                                    }
                                },
                                onUpdateExtension = { listing ->
                                    extensionCandidateByPackage[listing.packageName]?.let { candidate ->
                                        repositoriesByUrl[candidate.repositoryUrl]?.let { repository -> activity.installExtension(candidate, repository, update = true) }
                                    }
                                },
                                onUninstallExtension = { listing -> activity.requestExtensionUninstall(listing.packageName) },
                                onSourceEnabled = { sourceId, enabled ->
                                    val origin = sourceDescriptors.firstOrNull { it.id == sourceId }?.origin.orEmpty()
                                    if (origin.startsWith("kotatsu:")) {
                                        runCatching { builtInParserRegistry.setEnabled(origin.removePrefix("kotatsu:"), enabled) }
                                    }
                                },
                                onSearch = { query, languages, ratings ->
                                    searchJob?.cancel()
                                    searchJob = coroutineScope.launch {
                                        searchResults = GlobalSourceSearch(visibleMangaSources, visibleAnimeSources).search(
                                            query,
                                            GlobalSearchFilters(languages = languages, ratings = ratings),
                                        )
                                    }
                                },
                                onSearchResultClick = { hit -> openExternalUrl(hit.item.url) },
                                onClearSearchResults = {
                                    searchJob?.cancel()
                                    searchResults = emptyList()
                                },
                            )
                        }
                        entry<FolioDestination.Settings> {
                            SettingsScreen(
                                onSyncRepositories = onSyncRepositories,
                                onCheckParserUpdates = onCheckParserUpdates,
                                onImportParserPlugin = onImportParserPlugin,
                                onThemeChanged = activity::updateTheme,
                                onColorModeChanged = activity::updateColorMode,
                                onGlassDensityChanged = activity::updateGlassDensity,
                                onLanguagesChanged = { preferredLanguageCodes = it },
                                onFamilyModeChanged = { familyMode = it },
                                onContentFilterChanged = { contentFilter = it },
                                onScreenCaptureProtectionChanged = activity::applySecureScreenFlag,
                            )
                        }
                    },
                )
                if (isCompact) {
                    FloatingGlassNavigationBar(
                        selectedDestination = backStack.lastOrNull(),
                        onSelectDestination = navigateToTab,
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
    val averageFrameTimeMillis = LocalAverageFrameTimeMillis.current
    val glassModifier = if (glassDensity > 0f && !isEInk) {
        Modifier.folioLiquidGlass(glassDensity, isEInk, averageFrameTimeMillis, RoundedCornerShape(30.dp))
    } else {
        Modifier
    }
    Surface(
        modifier = modifier
            .fillMaxWidth(0.96f)
            .padding(bottom = 10.dp)
            .then(glassModifier),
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
    initialSelection: String? = null,
    listContent: (@Composable (onSelect: (String) -> Unit) -> Unit)? = null,
    detailContent: (@Composable (selection: String, onBack: () -> Unit) -> Unit)? = null,
) {
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(initialSelection) {
        initialSelection?.let { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, it) }
    }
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
