package com.folio.feature.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import androidx.paging.compose.collectAsLazyPagingItems
import coil3.compose.rememberAsyncImagePainter
import com.folio.core.designsystem.component.FolioCoverPoster
import com.folio.core.designsystem.component.FolioEmptyState
import com.folio.core.designsystem.component.FolioGlassCard
import com.folio.core.designsystem.component.FolioGlassTopBar
import com.folio.core.designsystem.component.FolioMediaScopePill
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.Category
import com.folio.core.domain.model.MediaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.ReadingHistory
import com.folio.core.domain.model.ReadingUnit
import com.folio.core.domain.model.ReadingUnitSort
import com.folio.core.domain.repository.ChapterRepository
import com.folio.core.domain.repository.CategoryRepository
import com.folio.core.domain.repository.EpisodeRepository
import com.folio.core.domain.repository.HistoryRepository
import com.folio.core.domain.repository.LibraryRepository
import com.folio.core.domain.repository.TrackingRepository
import com.folio.core.domain.usecase.SearchLibraryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class LibraryFilter { ALL, MANGA, ANIME, FAVORITES, UNREAD, DOWNLOADED, COMPLETED, TRACKING }

private data class LibraryQueryState(
    val query: String,
    val filter: LibraryFilter,
    val categoryId: Long?,
    val trackedMediaIds: Set<Long>,
)

typealias ChapterSort = ReadingUnitSort

fun filterMedia(items: List<MediaItem>, filter: LibraryFilter, trackedMediaIds: Set<Long> = emptySet()): List<MediaItem> = when (filter) {
    LibraryFilter.ALL -> items
    LibraryFilter.MANGA -> items.filter { it.mediaType == MediaType.MANGA }
    LibraryFilter.ANIME -> items.filter { it.mediaType == MediaType.ANIME }
    LibraryFilter.FAVORITES -> items.filter(MediaItem::favorite)
    LibraryFilter.TRACKING -> items.filter { it.id in trackedMediaIds }
    LibraryFilter.UNREAD, LibraryFilter.DOWNLOADED, LibraryFilter.COMPLETED -> items
}

fun LibraryFilter.isAvailable(): Boolean = when (this) {
    LibraryFilter.ALL, LibraryFilter.MANGA, LibraryFilter.ANIME, LibraryFilter.FAVORITES,
    LibraryFilter.UNREAD, LibraryFilter.TRACKING -> true
    LibraryFilter.DOWNLOADED, LibraryFilter.COMPLETED -> false
}

internal fun restoreLibraryFilter(value: String?): LibraryFilter =
    value?.let { runCatching { LibraryFilter.valueOf(it) }.getOrNull() } ?: LibraryFilter.ALL

fun sortReadingUnits(items: List<ReadingUnit>, sort: ChapterSort): List<ReadingUnit> = when (sort) {
    ChapterSort.SOURCE_ORDER -> items.sortedByDescending(ReadingUnit::sourceOrder)
    ChapterSort.CHAPTER_NUMBER -> items.sortedWith(
        compareBy<ReadingUnit> { if (it.chapterNumber < 0f) 1 else 0 }.thenBy(ReadingUnit::chapterNumber),
    )
    ChapterSort.UPLOAD_DATE -> items.sortedByDescending(ReadingUnit::dateUpload)
}

fun mediaIdsByType(items: List<MediaItem>): Map<MediaType, List<Long>> =
    items.groupBy(MediaItem::mediaType).mapValues { (_, media) -> media.map(MediaItem::id) }

internal fun newCategoryId(): Long {
    val uuid = UUID.randomUUID()
    return (uuid.mostSignificantBits xor uuid.leastSignificantBits).ushr(1).coerceAtLeast(1L)
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val chapterRepository: ChapterRepository,
    private val episodeRepository: EpisodeRepository,
    private val historyRepository: HistoryRepository,
    private val categoryRepository: CategoryRepository,
    private val trackingRepository: TrackingRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val query: StateFlow<String> = savedStateHandle.getStateFlow(KEY_QUERY, "")
    private val filterName: StateFlow<String> = savedStateHandle.getStateFlow(KEY_FILTER, LibraryFilter.ALL.name)
    val filter: StateFlow<LibraryFilter> = filterName
        .map(::restoreLibraryFilter)
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryFilter.ALL)
    val categoryId: StateFlow<Long?> = savedStateHandle.getStateFlow(KEY_CATEGORY_ID, null)

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val media: Flow<PagingData<MediaItem>> = combine(
        query.debounce(150).distinctUntilChanged(),
        filter,
        categoryId,
        trackingRepository.observeTrackedMediaIds(),
    ) { query, filter, categoryId, trackedMediaIds -> LibraryQueryState(query, filter, categoryId, trackedMediaIds) }
        .flatMapLatest { (query, filter, categoryId, trackedMediaIds) ->
        val library = SearchLibraryUseCase(libraryRepository)(query)
        val categoryMembership = categoryId?.let(categoryRepository::observeMediaIds)
        if (categoryMembership == null) {
            library.map { page ->
                page.filter { item -> filterMedia(listOf(item), filter, trackedMediaIds).isNotEmpty() }
            }
        } else {
            categoryMembership.flatMapLatest { mediaIds ->
                library.map { page ->
                    page.filter { item -> item.id in mediaIds && filterMedia(listOf(item), filter, trackedMediaIds).isNotEmpty() }
                }
            }
        }
    }.cachedIn(viewModelScope)

    val chapters: ChapterRepository get() = chapterRepository
    val episodes: EpisodeRepository get() = episodeRepository
    val recentHistory: Flow<List<ReadingHistory>> get() = historyRepository.observeRecentHistory()
    val categories: Flow<List<Category>> get() = categoryRepository.observeCategories()

    fun categoryMediaIds(categoryId: Long?): Flow<Set<Long>?> =
        categoryId?.let { id -> categoryRepository.observeMediaIds(id).map { it } } ?: flowOf(null)

    fun setQuery(value: String) { savedStateHandle[KEY_QUERY] = value }
    fun setFilter(value: LibraryFilter) { savedStateHandle[KEY_FILTER] = value.name }
    fun setCategory(categoryId: Long?) { savedStateHandle[KEY_CATEGORY_ID] = categoryId }
    fun createCategory(name: String) {
        viewModelScope.launch {
            val cleanName = name.trim()
            if (cleanName.isNotEmpty()) categoryRepository.save(Category(newCategoryId(), cleanName))
        }
    }
    fun assignToCategory(items: List<MediaItem>, categoryId: Long) {
        viewModelScope.launch {
            items.forEach { item -> categoryRepository.assign(item.id, item.mediaType, categoryId, true) }
        }
    }
    fun markRead(items: List<MediaItem>) {
        viewModelScope.launch {
            val idsByType = mediaIdsByType(items)
            idsByType[MediaType.MANGA].orEmpty().forEach { id -> chapterRepository.markAllRead(id) }
            idsByType[MediaType.ANIME].orEmpty().forEach { id -> episodeRepository.markAllSeen(id) }
        }
    }
    fun toggleFavorite(mediaId: Long) {
        viewModelScope.launch { libraryRepository.toggleFavorite(mediaId, System.currentTimeMillis()) }
    }
    fun remove(mediaId: Long) {
        viewModelScope.launch { libraryRepository.remove(mediaId) }
    }
    fun removeHistory(history: ReadingHistory) {
        viewModelScope.launch { historyRepository.remove(history) }
    }
    fun media(mediaId: Long): Flow<MediaItem?> = libraryRepository.observeMedia(mediaId)

    private companion object {
        const val KEY_QUERY = "library.query"
        const val KEY_FILTER = "library.filter"
        const val KEY_CATEGORY_ID = "library.category"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    onOpen: ((MediaItem) -> Unit)? = null,
    onMarkRead: ((List<Long>) -> Unit)? = null,
    onDownload: ((List<Long>) -> Unit)? = null,
    onChangeCategories: ((List<Long>) -> Unit)? = null,
    onMigrate: ((List<Long>) -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val categoryId by viewModel.categoryId.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle(emptyList())
    val media = viewModel.media.collectAsLazyPagingItems()
    var minPosterWidth by rememberSaveable { mutableIntStateOf(148) }
    val selected = remember { mutableStateOf<Set<Long>>(emptySet()) }
    val selectedMedia = remember { mutableStateOf<Map<Long, MediaItem>>(emptyMap()) }
    var confirmRemove by remember { mutableStateOf(false) }
    var showCategoryPicker by remember { mutableStateOf(false) }
    var showCreateCategory by rememberSaveable { mutableStateOf(false) }
    var newCategoryName by rememberSaveable { mutableStateOf("") }

    Scaffold(
        modifier = modifier.fillMaxSize().imePadding(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            FolioGlassTopBar(
                title = if (selected.value.isEmpty()) "Library" else "${selected.value.size} selected",
                actions = {
                    if (selected.value.isNotEmpty()) {
                        TextButton(onClick = { confirmRemove = true }) { Text("Remove") }
                    } else {
                        IconButton(onClick = { minPosterWidth = (minPosterWidth - 12).coerceAtLeast(124) }) {
                            Icon(Icons.Filled.Remove, contentDescription = "Decrease cover size")
                        }
                        IconButton(onClick = { minPosterWidth = (minPosterWidth + 12).coerceAtMost(196) }) {
                            Icon(Icons.Filled.Add, contentDescription = "Increase cover size")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::setQuery,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search your library") },
                singleLine = true,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LibraryFilter.entries.forEach { option ->
                    FilterChip(
                        selected = option == filter,
                        enabled = option.isAvailable(),
                        onClick = { viewModel.setFilter(option) },
                        label = { Text(option.label) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(selected = categoryId == null, onClick = { viewModel.setCategory(null) }, label = { Text("All categories") })
                categories.forEach { category ->
                    FilterChip(
                        selected = categoryId == category.id,
                        onClick = { viewModel.setCategory(category.id) },
                        label = { Text(category.name) },
                    )
                }
                TextButton(onClick = { showCreateCategory = true }) { Text("+ Category") }
            }
            if (selected.value.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = {
                        viewModel.markRead(selectedMedia.value.values.toList())
                        onMarkRead?.invoke(selected.value.toList())
                    }) { Text("Mark read") }
                    TextButton(enabled = onDownload != null, onClick = { onDownload?.invoke(selected.value.toList()) }) { Text("Download") }
                    TextButton(onClick = { showCategoryPicker = true }) { Text("Categories") }
                    TextButton(enabled = onMigrate != null, onClick = { onMigrate?.invoke(selected.value.toList()) }) { Text("Migrate") }
                }
            }
            if (filter == LibraryFilter.UNREAD) {
                UnreadLibraryPane(viewModel, query, categoryId, onOpen)
            } else if (media.itemCount == 0 && media.loadState.refresh is androidx.paging.LoadState.NotLoading) {
                FolioEmptyState("Your library is clear", "Add a manga or anime source in Discover.")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = minPosterWidth.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(media.itemCount, key = { index -> media[index]?.id ?: "loading-$index" }) { index ->
                        val item = media[index] ?: return@items
                        val isSelected = item.id in selected.value
                        FolioGlassCard(
                            modifier = Modifier
                                .combinedClickable(
                                    onClick = {
                                        if (selected.value.isEmpty()) onOpen?.invoke(item)
                                        else {
                                            selected.value = if (isSelected) selected.value - item.id else selected.value + item.id
                                            selectedMedia.value = if (isSelected) selectedMedia.value - item.id else selectedMedia.value + (item.id to item)
                                        }
                                    },
                                    onLongClick = {
                                        selected.value = selected.value + item.id
                                        selectedMedia.value = selectedMedia.value + (item.id to item)
                                    },
                                )
                                .semantics { this.selected = isSelected },
                        ) {
                            Box(Modifier.fillMaxWidth()) {
                                FolioCoverPoster(
                                    title = item.title,
                                    modifier = Modifier.fillMaxWidth(),
                                    painter = item.thumbnailUrl?.let { rememberAsyncImagePainter(it) },
                                )
                                if (isSelected) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Text(
                                text = item.title,
                                modifier = Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (item.mediaType == MediaType.MANGA) "Manga" else "Anime",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove from library?") },
            text = { Text("${selected.value.size} selected items will be removed from your library.") },
            confirmButton = {
                TextButton(onClick = {
                    selected.value.forEach(viewModel::remove)
                    selected.value = emptySet()
                    selectedMedia.value = emptyMap()
                    confirmRemove = false
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }

    if (showCategoryPicker) {
        AlertDialog(
            onDismissRequest = { showCategoryPicker = false },
            title = { Text("Add to category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (categories.isEmpty()) Text("Create a category first.")
                    categories.forEach { category ->
                        TextButton(onClick = {
                            val items = selectedMedia.value.values.toList()
                            viewModel.assignToCategory(items, category.id)
                            onChangeCategories?.invoke(items.map(MediaItem::id))
                            selected.value = emptySet()
                            selectedMedia.value = emptyMap()
                            showCategoryPicker = false
                        }) { Text(category.name) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCategoryPicker = false }) { Text("Done") } },
        )
    }

    if (showCreateCategory) {
        AlertDialog(
            onDismissRequest = { showCreateCategory = false },
            title = { Text("Create category") },
            text = {
                OutlinedTextField(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    label = { Text("Category name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.createCategory(newCategoryName)
                    newCategoryName = ""
                    showCreateCategory = false
                }, enabled = newCategoryName.isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateCategory = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun UnreadLibraryPane(
    viewModel: LibraryViewModel,
    query: String,
    categoryId: Long?,
    onOpen: ((MediaItem) -> Unit)?,
) {
    val unreadChapters = viewModel.chapters.observeUnread().collectAsLazyPagingItems()
    val unseenEpisodes = viewModel.episodes.observeUnseen().collectAsLazyPagingItems()
    val categoryMediaIds by viewModel.categoryMediaIds(categoryId).collectAsStateWithLifecycle(null)
    if (unreadChapters.itemCount + unseenEpisodes.itemCount == 0) {
        FolioEmptyState("Nothing unread", "Finished series stay out of this filter.")
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Unread chapters", modifier = Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium) }
        items(unreadChapters.itemCount, key = { index -> unreadChapters[index]?.let { "chapter-${it.id}" } ?: "chapter-placeholder-$index" }) { index ->
            val unit = unreadChapters[index] ?: return@items
            if (categoryMediaIds?.contains(unit.mediaId) != false &&
                (query.isBlank() || unit.name.contains(query, true) || unit.mediaId.toString().contains(query))) {
                UnreadLibraryRow(viewModel, unit.mediaId, unit.name, "Chapter", onOpen)
            }
        }
        item { Text("Unseen episodes", modifier = Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium) }
        items(unseenEpisodes.itemCount, key = { index -> unseenEpisodes[index]?.let { "episode-${it.id}" } ?: "episode-placeholder-$index" }) { index ->
            val unit = unseenEpisodes[index] ?: return@items
            if (categoryMediaIds?.contains(unit.mediaId) != false &&
                (query.isBlank() || unit.name.contains(query, true) || unit.mediaId.toString().contains(query))) {
                UnreadLibraryRow(viewModel, unit.mediaId, unit.name, "Episode", onOpen)
            }
        }
    }
}

@Composable
private fun UnreadLibraryRow(
    viewModel: LibraryViewModel,
    mediaId: Long,
    unitName: String,
    unitType: String,
    onOpen: ((MediaItem) -> Unit)?,
) {
    val media by viewModel.media(mediaId).collectAsStateWithLifecycle(null)
    FolioGlassCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        onClick = onOpen?.let { callback -> { media?.let(callback) } },
    ) {
        Text(media?.title ?: "Series $mediaId", style = MaterialTheme.typography.titleSmall)
        Text("$unitType · $unitName", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun UpdatesScreen(viewModel: LibraryViewModel = hiltViewModel()) {
    val unreadChapters = viewModel.chapters.observeUnread().collectAsLazyPagingItems()
    val unseenEpisodes = viewModel.episodes.observeUnseen().collectAsLazyPagingItems()
    var showAnime by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        FolioGlassTopBar("Updates")
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FolioMediaScopePill("Manga", !showAnime, modifier = Modifier.heightIn(min = 48.dp), onClick = { showAnime = false })
            FolioMediaScopePill("Anime", showAnime, modifier = Modifier.heightIn(min = 48.dp), onClick = { showAnime = true })
        }
        if (showAnime) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                items(unseenEpisodes.itemCount) { index ->
                    unseenEpisodes[index]?.let { UpdateRow(it.mediaId, it.name, "Episode", it.dateUpload) }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                items(unreadChapters.itemCount) { index ->
                    unreadChapters[index]?.let { UpdateRow(it.mediaId, it.name, "Chapter", it.dateUpload) }
                }
            }
        }
    }
}

@Composable
private fun UpdateRow(mediaId: Long, unitName: String, unitType: String, dateUpload: Long) {
    FolioGlassCard(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Text("$unitType · $unitName", style = MaterialTheme.typography.titleMedium)
        Text("Series $mediaId · ${dateUpload.dateLabel()}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun HistoryScreen(
    onResume: ((ReadingHistory) -> Unit)? = null,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val history by viewModel.recentHistory.collectAsStateWithLifecycle(emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    val visibleHistory = remember(history, query) {
        history.filter { item ->
            query.isBlank() || item.mediaId.toString().contains(query, true) ||
                item.chapterOrEpisodeId.toString().contains(query, true)
        }
    }
    val groupedHistory = remember(visibleHistory) {
        val dateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        visibleHistory.groupBy { dateFormat.format(Date(it.lastReadEpochMs)) }
    }
    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { FolioGlassTopBar("History") },
        floatingActionButton = {
            visibleHistory.firstOrNull()?.takeIf { onResume != null }?.let { item ->
                Button(onClick = { onResume?.invoke(item) }) { Text("Quick resume") }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (history.isNotEmpty() || query.isNotBlank()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Search history") },
                    singleLine = true,
                )
            }
            if (visibleHistory.isEmpty()) {
                FolioEmptyState(
                    if (query.isBlank()) "No reading history yet" else "No matches",
                    if (query.isBlank()) "Your recently read chapters and episodes will appear here." else "Try a series or chapter ID.",
                    modifier = Modifier.weight(1f),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    groupedHistory.forEach { (date, entries) ->
                        item(key = "header-$date") { Text(date, modifier = Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall) }
                        items(entries, key = { "${it.mediaId}:${it.chapterOrEpisodeId}" }) { item ->
                            FolioGlassCard(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Series ${item.mediaId}", style = MaterialTheme.typography.titleMedium)
                                        Text("${item.mediaType.name.lowercase()} · ${item.readDurationMs / 60_000} min", style = MaterialTheme.typography.bodySmall)
                                    }
                                    TextButton(enabled = onResume != null, onClick = { onResume?.invoke(item) }) { Text("Resume") }
                                    TextButton(onClick = { viewModel.removeHistory(item) }) { Text("Remove") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SeriesDetailScreen(
    mediaId: Long,
    onBack: () -> Unit = {},
    onReadOrWatch: ((MediaItem) -> Unit)? = null,
    onDownload: ((MediaItem) -> Unit)? = null,
    onTrack: ((MediaItem) -> Unit)? = null,
    onOpenWebView: ((MediaItem) -> Unit)? = null,
    onShare: ((MediaItem) -> Unit)? = null,
    viewModel: LibraryViewModel = hiltViewModel(key = "series-$mediaId"),
) {
    val media by viewModel.media(mediaId).collectAsStateWithLifecycle(null)
    var sort by rememberSaveable(mediaId) { mutableStateOf(ChapterSort.SOURCE_ORDER) }
    val chapterFlow = remember(mediaId, sort, media?.excludedScanlators) {
        viewModel.chapters.observeChapters(mediaId, sort).map { page ->
            page.filter { unit -> unit.scanlator?.let(media?.excludedScanlators.orEmpty()::contains) != true }
        }
    }
    val episodeFlow = remember(mediaId, sort, media?.excludedScanlators) {
        viewModel.episodes.observeEpisodes(mediaId, sort).map { page ->
            page.filter { unit -> unit.scanlator?.let(media?.excludedScanlators.orEmpty()::contains) != true }
        }
    }
    val chapters = if (media?.mediaType == MediaType.MANGA) chapterFlow.collectAsLazyPagingItems() else null
    val episodes = if (media?.mediaType == MediaType.ANIME) episodeFlow.collectAsLazyPagingItems() else null
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        FolioGlassTopBar(
            title = media?.title ?: "Series",
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
            actions = {
                IconButton(onClick = { viewModel.toggleFavorite(mediaId) }) {
                    Icon(Icons.Filled.Favorite, contentDescription = "Toggle favorite", tint = if (media?.favorite == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
        val item = media
        if (item == null) {
            FolioEmptyState("Series unavailable", "It may have been removed from your library.")
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FolioCoverPoster(
                title = item.title,
                modifier = Modifier.weight(0.7f),
                painter = item.thumbnailUrl?.let { rememberAsyncImagePainter(it) },
            )
            Column(Modifier.weight(1.3f)) {
                Text(item.title, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(item.genres.take(3).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                item.description?.takeIf(String::isNotBlank)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(enabled = onReadOrWatch != null, onClick = { onReadOrWatch?.invoke(item) }) { Text(if (item.mediaType == MediaType.MANGA) "Read" else "Watch") }
            TextButton(enabled = onDownload != null, onClick = { onDownload?.invoke(item) }) { Text("Download all") }
            TextButton(onClick = { viewModel.toggleFavorite(mediaId) }) { Text(if (item.favorite) "Favorited" else "Favorite") }
            TextButton(enabled = onTrack != null, onClick = { onTrack?.invoke(item) }) { Text("Track") }
            TextButton(enabled = onOpenWebView != null, onClick = { onOpenWebView?.invoke(item) }) { Text("WebView") }
            TextButton(enabled = onShare != null, onClick = { onShare?.invoke(item) }) { Text("Share") }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChapterSort.entries.forEach { option ->
                FilterChip(selected = sort == option, onClick = { sort = option }, label = { Text(option.label) })
            }
        }
        if (chapters != null) {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chapters.itemCount, key = { index -> chapters.peek(index)?.id ?: "chapter-$index" }) { index ->
                    val unit = chapters[index]
                    if (unit != null) ReadingUnitRow(unit, onClick = onReadOrWatch?.let { cb -> { cb(item) } })
                }
            }
        } else if (episodes != null) {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(episodes.itemCount, key = { index -> episodes.peek(index)?.id ?: "episode-$index" }) { index ->
                    val unit = episodes[index]
                    if (unit != null) ReadingUnitRow(unit, onClick = onReadOrWatch?.let { cb -> { cb(item) } })
                }
            }
        }
    }
}

@Composable
private fun ReadingUnitRow(unit: ReadingUnit, onClick: (() -> Unit)? = null) {
    val statusLabel = when (unit) {
        is EpisodeItem -> if (unit.seen || unit.read) "Watched" else "Unwatched"
        else -> if (unit.read) "Read" else "Unread"
    }
    FolioGlassCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        onClick = onClick,
    ) {
        Text(unit.name, style = MaterialTheme.typography.titleSmall)
        val metadata = listOfNotNull(unit.scanlator, unit.chapterNumber.takeIf { it >= 0f }?.let { "#${it}" }).joinToString(" · ")
        if (metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.bodySmall)
        Text(statusLabel, style = MaterialTheme.typography.labelSmall)
    }
}

private val LibraryFilter.label: String get() = when (this) {
    LibraryFilter.ALL -> "All"
    LibraryFilter.MANGA -> "Manga"
    LibraryFilter.ANIME -> "Anime"
    LibraryFilter.FAVORITES -> "Favorites"
    LibraryFilter.UNREAD -> "Unread"
    LibraryFilter.DOWNLOADED -> "Downloaded"
    LibraryFilter.COMPLETED -> "Completed"
    LibraryFilter.TRACKING -> "Tracking"
}

private val ChapterSort.label: String get() = when (this) {
    ChapterSort.SOURCE_ORDER -> "Source order"
    ChapterSort.CHAPTER_NUMBER -> "Number"
    ChapterSort.UPLOAD_DATE -> "Upload date"
}

private fun Long.dateLabel(): String = if (this <= 0L) "Date unavailable" else {
    SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(this))
}
