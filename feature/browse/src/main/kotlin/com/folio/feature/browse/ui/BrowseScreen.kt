package com.folio.feature.browse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.folio.core.designsystem.component.FolioGlassCard
import com.folio.core.designsystem.component.FolioGlassTopBar
import com.folio.core.domain.model.ExtensionRepo
import com.folio.core.domain.model.ExtensionRepoType
import com.folio.core.domain.model.SourceContentRating
import com.folio.core.domain.model.SourceKind
import com.folio.core.domain.model.UnifiedSourceDescriptor
import com.folio.core.domain.repository.ExtensionRepoRepository
import com.folio.feature.browse.search.GlobalSearchHit
import java.net.URI
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

private enum class BrowseTab(val label: String) {
    BuiltIn("Built-In Sources"),
    Extensions("Extensions"),
    Search("Global Search"),
    Migrate("Migrate"),
}

@Composable
fun BrowseScreen(
    descriptors: List<UnifiedSourceDescriptor> = emptyList(),
    extensionRepoRepository: ExtensionRepoRepository? = null,
    extensionListings: List<BrowseExtensionListing> = emptyList(),
    extensionLoading: Boolean = false,
    extensionError: String? = null,
    searchResults: List<GlobalSearchHit> = emptyList(),
    onSourceEnabled: (Long, Boolean) -> Unit = { _, _ -> },
    onRefreshExtensions: (() -> Unit)? = null,
    onInstallExtension: ((BrowseExtensionListing) -> Unit)? = null,
    onUpdateExtension: ((BrowseExtensionListing) -> Unit)? = null,
    onUninstallExtension: ((BrowseExtensionListing) -> Unit)? = null,
    onSearch: (String, Set<String>, Set<SourceContentRating>) -> Unit = { _, _, _ -> },
    onClearSearchResults: () -> Unit = {},
    onMigrate: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var selectedTab by rememberSaveable { mutableStateOf(BrowseTab.BuiltIn) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchLanguageNames by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var searchRatingNames by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var extensionQuery by rememberSaveable { mutableStateOf("") }
    var extensionLanguageNames by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var extensionRatingNames by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val rootFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }
    var focusSearchAfterSwitch by remember { mutableStateOf(false) }
    var repositories by remember { mutableStateOf(emptyList<ExtensionRepo>()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(extensionRepoRepository) {
        extensionRepoRepository?.observeRepositories()?.collect { repositories = it }
    }
    LaunchedEffect(Unit) {
        rootFocusRequester.requestFocus()
    }
    LaunchedEffect(selectedTab, focusSearchAfterSwitch) {
        if (selectedTab == BrowseTab.Search && focusSearchAfterSwitch) {
            searchFocusRequester.requestFocus()
            focusSearchAfterSwitch = false
        }
    }

    Column(
        modifier.fillMaxSize()
            .imePadding()
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.isCtrlPressed && event.key == Key.F -> {
                        selectedTab = BrowseTab.Search
                        focusSearchAfterSwitch = true
                        true
                    }
                    event.key == Key.Escape && selectedTab == BrowseTab.Search -> {
                        if (searchQuery.isNotEmpty()) {
                            searchQuery = ""
                            onClearSearchResults()
                        } else {
                            selectedTab = BrowseTab.BuiltIn
                            focusSearchAfterSwitch = false
                        }
                        true
                    }
                    else -> false
                }
            },
    ) {
        FolioGlassTopBar("Discover")
        PrimaryTabRow(selectedTabIndex = BrowseTab.entries.indexOf(selectedTab)) {
            BrowseTab.entries.forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    text = { Text(tab.label, maxLines = 1) },
                )
            }
        }
        when (selectedTab) {
            BrowseTab.BuiltIn -> BuiltInSourcesTab(descriptors, onSourceEnabled)
            BrowseTab.Extensions -> ExtensionStoresTab(
                repositories = repositories,
                repositoryAvailable = extensionRepoRepository != null,
                extensionListings = extensionListings,
                extensionLoading = extensionLoading,
                extensionError = extensionError,
                onRefresh = onRefreshExtensions,
                onInstall = onInstallExtension,
                onUpdate = onUpdateExtension,
                onUninstall = onUninstallExtension,
                onAdd = { repository -> scope.launch { extensionRepoRepository?.save(repository) } },
                onRemove = { id -> scope.launch { extensionRepoRepository?.delete(id) } },
                onReset = { scope.launch { extensionRepoRepository?.resetDefaults() } },
                query = extensionQuery,
                onQueryChange = { extensionQuery = it },
                selectedLanguages = extensionLanguageNames,
                onLanguagesChange = { extensionLanguageNames = it },
                selectedRatingNames = extensionRatingNames,
                onRatingNamesChange = { extensionRatingNames = it },
            )
            BrowseTab.Search -> GlobalSearchTab(
                descriptors = descriptors,
                results = searchResults,
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                selectedLanguageNames = searchLanguageNames,
                onLanguageNamesChange = { searchLanguageNames = it },
                selectedRatingNames = searchRatingNames,
                onRatingNamesChange = { searchRatingNames = it },
                focusRequester = searchFocusRequester,
                onSearch = onSearch,
            )
            BrowseTab.Migrate -> MigrationTab(onMigrate)
        }
    }
}

@Composable
private fun BuiltInSourcesTab(
    descriptors: List<UnifiedSourceDescriptor>,
    onSourceEnabled: (Long, Boolean) -> Unit,
) {
    val builtInSources = descriptors.filter { it.kind == SourceKind.BUILT_IN_MANGA || it.kind == SourceKind.BUILT_IN_ANIME }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(
                "Kotatsu and Kototoro parsers are supplied by the app. Pin a source by enabling it here.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        if (builtInSources.isEmpty()) {
            item { EmptyBrowseCard("Built-in sources are loading or not connected yet.") }
        }
        items(builtInSources, key = UnifiedSourceDescriptor::id) { source ->
            FolioGlassCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(source.name, style = MaterialTheme.typography.titleMedium)
                        Text("${source.language} · ${source.mediaType.name.lowercase()} · ${source.contentRating.name.lowercase()}")
                    }
                    FilterChip(
                        selected = source.enabled,
                        onClick = { onSourceEnabled(source.id, !source.enabled) },
                        label = { Text(if (source.enabled) "Enabled" else "Enable") },
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtensionStoresTab(
    repositories: List<ExtensionRepo>,
    repositoryAvailable: Boolean,
    extensionListings: List<BrowseExtensionListing>,
    extensionLoading: Boolean,
    extensionError: String?,
    onRefresh: (() -> Unit)?,
    onInstall: ((BrowseExtensionListing) -> Unit)?,
    onUpdate: ((BrowseExtensionListing) -> Unit)?,
    onUninstall: ((BrowseExtensionListing) -> Unit)?,
    onAdd: (ExtensionRepo) -> Unit,
    onRemove: (Long) -> Unit,
    onReset: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    selectedLanguages: List<String>,
    onLanguagesChange: (List<String>) -> Unit,
    selectedRatingNames: List<String>,
    onRatingNamesChange: (List<String>) -> Unit,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var removeId by remember { mutableStateOf<Long?>(null) }
    var uninstallTarget by remember { mutableStateOf<BrowseExtensionListing?>(null) }
    val languages = extensionListings.map(BrowseExtensionListing::language).distinct().sorted()
    val visibleListings = filterExtensionListings(
        extensionListings,
        query,
        selectedLanguages.toSet(),
        selectedRatingNames.toRatingSet(),
    )
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showAddDialog = true }, enabled = repositoryAvailable, modifier = Modifier.heightIn(min = 48.dp)) { Text("Add repository") }
                OutlinedButton(onClick = onReset, enabled = repositoryAvailable, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reset defaults") }
                OutlinedButton(onClick = { onRefresh?.invoke() }, enabled = onRefresh != null && !extensionLoading, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (extensionLoading) "Refreshing…" else "Refresh stores")
                }
            }
        }
        if (!repositoryAvailable) {
            item { EmptyBrowseCard("Repository storage is not connected by the app yet.") }
        } else if (repositories.isEmpty()) {
            item { EmptyBrowseCard("No extension stores configured.") }
        }
        items(repositories, key = { "repo:${it.id}" }) { repository ->
            FolioGlassCard(Modifier.fillMaxWidth()) {
                Text(repository.name, style = MaterialTheme.typography.titleMedium)
                Text(repository.url, style = MaterialTheme.typography.bodySmall)
                Text(
                    "${repository.type.name.lowercase().replace('_', ' ')} · " +
                        (repository.signingKeyFingerprint?.let { "fingerprint verified" } ?: "fingerprint not pinned"),
                    style = MaterialTheme.typography.labelMedium,
                )
                TextButton(onClick = { removeId = repository.id }) { Text("Remove repository") }
            }
        }
        item {
            Text("Extensions", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                label = { Text("Filter extensions") },
                singleLine = true,
            )
            if (languages.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    languages.take(5).forEach { language ->
                        FilterChip(language in selectedLanguages, {
                            onLanguagesChange(selectedLanguages.toggle(language))
                        }, label = { Text(language) })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SourceContentRating.entries.forEach { rating ->
                    FilterChip(rating.name in selectedRatingNames, {
                        onRatingNamesChange(selectedRatingNames.toggle(rating.name))
                    }, label = { Text(rating.name.lowercase()) })
                }
            }
            extensionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (extensionListings.isEmpty() && !extensionLoading) {
                EmptyBrowseCard("No extension listing loaded. Refresh a configured repository to check for updates.")
            } else if (visibleListings.isEmpty() && !extensionLoading) {
                EmptyBrowseCard("No extensions match these filters.")
            }
        }
        items(visibleListings, key = { "extension:${it.packageName}" }) { listing ->
            ExtensionListingCard(listing, onInstall, onUpdate) { uninstallTarget = it }
        }
    }
    if (showAddDialog) AddRepositoryDialog(onDismiss = { showAddDialog = false }, onAdd = onAdd)
    uninstallTarget?.let { listing ->
        AlertDialog(
            onDismissRequest = { uninstallTarget = null },
            title = { Text("Uninstall ${listing.name}?") },
            text = { Text("Android will ask you to confirm removing this extension package.") },
            confirmButton = {
                TextButton(onClick = { onUninstall?.invoke(listing); uninstallTarget = null }, enabled = onUninstall != null) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { uninstallTarget = null }) { Text("Cancel") } },
        )
    }
    removeId?.let { id ->
        AlertDialog(
            onDismissRequest = { removeId = null },
            title = { Text("Remove repository?") },
            text = { Text("Extensions from this store will no longer appear in Folio.") },
            confirmButton = {
                TextButton(onClick = { onRemove(id); removeId = null }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removeId = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ExtensionListingCard(
    listing: BrowseExtensionListing,
    onInstall: ((BrowseExtensionListing) -> Unit)?,
    onUpdate: ((BrowseExtensionListing) -> Unit)?,
    onUninstall: (BrowseExtensionListing) -> Unit,
) {
    val actions = extensionActions(listing)
    FolioGlassCard(Modifier.fillMaxWidth()) {
        Text(listing.name, style = MaterialTheme.typography.titleMedium)
        Text(listing.packageName, style = MaterialTheme.typography.labelSmall)
        listing.repositoryName?.let { Text("Repository · $it", style = MaterialTheme.typography.labelSmall) }
        Text("${listing.language} · ${listing.contentRating.name.lowercase()} · ${listing.sourceCount} sources")
        Text("Version ${listing.versionName} (${listing.versionCode})", style = MaterialTheme.typography.bodySmall)
        Text(
            listing.signingFingerprint?.let { "Signer SHA-256: $it" } ?: "Signer fingerprint unavailable",
            style = MaterialTheme.typography.labelSmall,
        )
        val stateLabel = when (listing.actionState) {
            ExtensionActionState.READY -> if (listing.updateAvailable) "Update available" else if (listing.isInstalled) "Installed" else "Available"
            ExtensionActionState.INSTALLING -> "Installing…"
            ExtensionActionState.UPDATING -> "Updating…"
            ExtensionActionState.UNINSTALLING -> "Removing…"
            ExtensionActionState.FAILED -> "Last package action failed"
        }
        Text(stateLabel, style = MaterialTheme.typography.labelMedium)
        if (actions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEach { action ->
                    val callback = when (action) {
                        ExtensionAction.INSTALL -> onInstall
                        ExtensionAction.UPDATE -> onUpdate
                        ExtensionAction.UNINSTALL -> onUninstall
                    }
                    val label = when (action) {
                        ExtensionAction.INSTALL -> "Install"
                        ExtensionAction.UPDATE -> "Update"
                        ExtensionAction.UNINSTALL -> "Uninstall"
                    }
                    if (action == ExtensionAction.UNINSTALL) {
                        TextButton(onClick = { onUninstall(listing) }) { Text(label) }
                    } else {
                        Button(onClick = { callback?.invoke(listing) }, enabled = callback != null) { Text(label) }
                    }
                }
            }
        }
        Text("Package install actions are handled by the app with Android system approval.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AddRepositoryDialog(onDismiss: () -> Unit, onAdd: (ExtensionRepo) -> Unit) {
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add extension repository") },
        text = {
            Column {
                OutlinedTextField(url, { url = it; error = null }, label = { Text("HTTPS index URL") }, singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = runCatching { URI(url.trim()) }.getOrNull()
                if (parsed?.scheme != "https" || parsed.host.isNullOrBlank()) {
                    error = "Enter a valid HTTPS repository URL."
                } else {
                    val normalized = parsed.toASCIIString().trimEnd('/')
                    onAdd(
                        ExtensionRepo(
                            id = normalized.hashCode().toLong(),
                            url = normalized,
                            name = parsed.host,
                            type = ExtensionRepoType.CUSTOM,
                        ),
                    )
                    onDismiss()
                }
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun GlobalSearchTab(
    descriptors: List<UnifiedSourceDescriptor>,
    results: List<GlobalSearchHit>,
    query: String,
    onQueryChange: (String) -> Unit,
    selectedLanguageNames: List<String>,
    onLanguageNamesChange: (List<String>) -> Unit,
    selectedRatingNames: List<String>,
    onRatingNamesChange: (List<String>) -> Unit,
    focusRequester: FocusRequester,
    onSearch: (String, Set<String>, Set<SourceContentRating>) -> Unit,
) {
    val languages = descriptors.map(UnifiedSourceDescriptor::language).distinct().take(8)
    val submitSearch = { onSearch(query, selectedLanguageNames.toSet(), selectedRatingNames.toRatingSet()) }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                label = { Text("Search all enabled sources") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
            )
            Button(
                onClick = submitSearch,
                enabled = query.isNotBlank(),
                modifier = Modifier.padding(top = 8.dp),
            ) { Text("Search sources") }
            if (languages.isNotEmpty()) {
                Text("Languages", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    languages.take(4).forEach { language ->
                        FilterChip(language in selectedLanguageNames, {
                            onLanguageNamesChange(selectedLanguageNames.toggle(language))
                        }, label = { Text(language) })
                    }
                }
                if (languages.size > 4) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    languages.drop(4).forEach { language ->
                        FilterChip(language in selectedLanguageNames, {
                            onLanguageNamesChange(selectedLanguageNames.toggle(language))
                        }, label = { Text(language) })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SourceContentRating.entries.forEach { rating ->
                    FilterChip(rating.name in selectedRatingNames, {
                        onRatingNamesChange(selectedRatingNames.toggle(rating.name))
                    }, label = { Text(rating.name.lowercase()) })
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        if (results.isEmpty()) item { EmptyBrowseCard("Search results from built-in, installed, and local sources appear here.") }
        items(results, key = { "${it.item.mediaType}:${it.item.id}" }) { result ->
            FolioGlassCard(Modifier.fillMaxWidth()) {
                Text(result.item.title, style = MaterialTheme.typography.titleMedium)
                Text("${result.source.name} · ${result.source.language} · ${result.item.mediaType.name.lowercase()}")
            }
        }
    }
}

@Composable
private fun MigrationTab(onMigrate: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        EmptyBrowseCard("Move a title to another source while keeping its saved progress, categories, and tracking links.")
        Button(onClick = onMigrate) { Text("Choose title to migrate") }
    }
}

@Composable
private fun EmptyBrowseCard(message: String) {
    FolioGlassCard(Modifier.fillMaxWidth()) { Text(message) }
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

private fun <T> List<T>.toggle(value: T): List<T> = if (value in this) this - value else this + value

private fun List<String>.toRatingSet(): Set<SourceContentRating> = mapNotNull { name ->
    SourceContentRating.entries.firstOrNull { it.name == name }
}.toSet()
