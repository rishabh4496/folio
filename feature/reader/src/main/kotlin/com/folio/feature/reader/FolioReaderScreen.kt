package com.folio.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.request.ImageRequest
import coil3.request.transformations
import com.folio.core.designsystem.component.FolioGlassBottomSheet
import com.folio.core.designsystem.component.FolioGlassCard
import com.folio.core.designsystem.component.FolioGlassTopBar
import com.folio.core.designsystem.component.FolioMediaScopePill
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.SourceVisualPreset
import com.folio.core.domain.repository.VisualPresetRepository
import com.folio.feature.reader.memory.PixelSize
import com.folio.feature.reader.memory.READER_DECODE_VRAM_BUDGET_BYTES
import com.folio.feature.reader.memory.ReaderDecodeBudget
import com.folio.feature.reader.memory.ReaderDecodeResolution
import com.folio.feature.reader.graphics.folioReaderCas
import com.folio.feature.reader.models.ReaderAiModelTransformation
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import kotlin.math.pow

/**
 * Reader shell and settings UI. Page resolution is injectable; a caller can provide an image
 * model or override [pageContent] to route SAF/archive pages through its own decoder.
 *
 * [hingeBounds] is framework folding geometry in pixels relative to the reader viewport. The
 * app can pass `FoldingFeature.bounds` after mapping it to this viewport without making this
 * feature depend on Activity or WindowManager APIs.
 */
@Composable
fun FolioReaderScreen(
    mediaTitle: String,
    unitTitle: String,
    pages: List<FolioReaderPage>,
    modifier: Modifier = Modifier,
    initialPage: Int = 0,
    initialSettings: FolioReaderSettings = FolioReaderSettings(),
    sourceId: Long? = null,
    mediaType: MediaType? = null,
    visualPresetRepository: VisualPresetRepository? = null,
    readerAiTransformation: ReaderAiModelTransformation? = null,
    hingeBounds: Rect? = null,
    autoDualPageSpread: Boolean = false,
    isBookPosture: Boolean = false,
    onFindRequested: (() -> Unit)? = null,
    onBack: () -> Unit = {},
    onPageChanged: (Int) -> Unit = {},
    onSettingsChanged: (FolioReaderSettings) -> Unit = {},
    onOcrRequested: (FolioReaderPage) -> Unit = {},
    pageContent: @Composable (FolioReaderPage, Modifier, FolioReaderRenderContext) -> Unit = { page, pageModifier, context ->
        DefaultFolioReaderPage(page, pageModifier, context, readerAiTransformation)
    },
) {
    val pageKeys = remember(pages) { pages.map(FolioReaderPage::key) }
    var settings by rememberSaveable(initialSettings, stateSaver = folioReaderSettingsSaver) {
        mutableStateOf(initialSettings)
    }
    var currentPage by rememberSaveable(pageKeys, initialPage) {
        mutableIntStateOf(initialPage.coerceInPageIndex(pages.size))
    }
    var chromeState by rememberSaveable(stateSaver = readerChromeStateSaver) {
        mutableStateOf(ReaderChromeState())
    }
    val hudVisible = chromeState.hudVisible
    val settingsVisible = chromeState.settingsVisible
    val findUnavailable = chromeState.findUnavailable
    var visualSettingsDirty by rememberSaveable { mutableStateOf(false) }
    val decodeBudget = remember { ReaderDecodeBudget() }
    val latestOnPageChanged by rememberUpdatedState(onPageChanged)

    fun updateSettings(next: FolioReaderSettings, persistVisualSettings: Boolean = false) {
        settings = next
        onSettingsChanged(next)
        if (persistVisualSettings) visualSettingsDirty = true
    }

    LaunchedEffect(visualPresetRepository, sourceId, mediaType) {
        val repository = visualPresetRepository ?: return@LaunchedEffect
        val repositorySourceId = sourceId ?: return@LaunchedEffect
        val repositoryMediaType = mediaType ?: return@LaunchedEffect
        repository.observePreset(repositorySourceId, repositoryMediaType).collect { preset ->
            if (preset != null && !visualSettingsDirty) {
                settings = preset.settingsJson.applyVisualSettings(settings)
            }
        }
    }

    LaunchedEffect(
        visualSettingsDirty,
        visualPresetRepository,
        sourceId,
        mediaType,
        settings.visualPreset,
        settings.spreadDirection,
        settings.brightness,
        settings.contrast,
        settings.gamma,
        settings.blackLevel,
        settings.sepia,
        settings.inverted,
        settings.eInkMode,
        settings.customRgba,
    ) {
        val repository = visualPresetRepository ?: return@LaunchedEffect
        val repositorySourceId = sourceId ?: return@LaunchedEffect
        val repositoryMediaType = mediaType ?: return@LaunchedEffect
        if (!visualSettingsDirty) return@LaunchedEffect
        delay(300)
        repository.save(
            SourceVisualPreset(
                sourceId = repositorySourceId,
                mediaType = repositoryMediaType,
                settingsJson = settings.toVisualSettingsJson(),
            ),
        )
        visualSettingsDirty = false
    }

    val hasVerticalHinge = hingeBounds?.let { it.height > it.width } == true
    val spreadActive = settings.layout == FolioReaderLayout.DUAL_PAGE_SPREAD &&
        (autoDualPageSpread || isBookPosture || hasVerticalHinge)
    val rightToLeft = settings.layout == FolioReaderLayout.MANGA_RTL ||
        (settings.layout == FolioReaderLayout.DUAL_PAGE_SPREAD &&
            settings.spreadDirection == FolioReaderDirection.RIGHT_TO_LEFT)
    val spreadSlots = if (spreadActive) 2 else 1
    val activePageIndex = currentPage.coerceInPageIndex(pages.size)
    val navigateBy: (Int) -> Unit = { delta ->
        val destination = (activePageIndex + delta * spreadSlots).coerceInPageIndex(pages.size)
        currentPage = destination
        latestOnPageChanged(destination)
    }
    val handleTapZone: (FolioReaderTapZone) -> Unit = { zone ->
        when (zone) {
            FolioReaderTapZone.CENTER -> chromeState = chromeState.copy(hudVisible = !hudVisible)
            FolioReaderTapZone.LEFT -> navigateBy(if (rightToLeft) 1 else -1)
            FolioReaderTapZone.RIGHT -> navigateBy(if (rightToLeft) -1 else 1)
        }
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequester, settingsVisible, findUnavailable) {
        if (!settingsVisible && !findUnavailable) focusRequester.requestFocus()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (
                    readerKeyboardAction(
                        key = event.key,
                        controlPressed = event.isCtrlPressed,
                        shiftPressed = event.isShiftPressed,
                        altPressed = event.isAltPressed,
                        settingsVisible = settingsVisible,
                        hudVisible = hudVisible,
                        rightToLeft = rightToLeft,
                    ) ?: return@onKeyEvent false
                ) {
                    ReaderKeyboardAction.FIND -> {
                        onFindRequested?.invoke() ?: run { chromeState = chromeState.copy(findUnavailable = true) }
                    }
                    ReaderKeyboardAction.CLOSE_SETTINGS -> chromeState = chromeState.copy(settingsVisible = false)
                    ReaderKeyboardAction.SHOW_HUD -> chromeState = chromeState.copy(hudVisible = true)
                    ReaderKeyboardAction.BACK -> onBack()
                    ReaderKeyboardAction.PREVIOUS_PAGE -> navigateBy(-1)
                    ReaderKeyboardAction.NEXT_PAGE -> navigateBy(1)
                }
                true
            }
            .focusable(),
    ) {
        val visiblePageKeys = remember(pages, activePageIndex, spreadSlots) {
            if (pages.isEmpty()) {
                emptySet()
            } else {
                val first = (activePageIndex / spreadSlots) * spreadSlots
                (first until (first + spreadSlots).coerceAtMost(pages.size)).map { pages[it].key }.toSet()
            }
        }
        var previousVisibleKeys by remember { mutableStateOf(emptySet<String>()) }
        LaunchedEffect(visiblePageKeys) {
            (previousVisibleKeys - visiblePageKeys).forEach { decodeBudget.setOnscreen(it, false) }
            visiblePageKeys.forEach {
                decodeBudget.setOnscreen(it, true)
                decodeBudget.touch(it)
            }
            previousVisibleKeys = visiblePageKeys
        }

        ReaderViewport(
            pages = pages,
            layout = settings.layout,
            rightToLeft = rightToLeft,
            targetPage = activePageIndex,
            spreadActive = spreadActive,
            settings = settings,
            decodeBudget = decodeBudget,
            hingeBounds = hingeBounds,
            onTapZone = handleTapZone,
            onPageChanged = { pageIndex ->
                val safePage = pageIndex.coerceInPageIndex(pages.size)
                currentPage = safePage
                latestOnPageChanged(safePage)
            },
            pageContent = pageContent,
        )

        if (hudVisible) {
            FolioGlassTopBar(
                title = mediaTitle,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
                navigationIcon = {
                    ReaderActionButton("Back", "Back from reader", onBack)
                },
                actions = {
                    ReaderActionButton(
                        "Find",
                        if (onFindRequested == null) "Find unavailable: this reader has no text search provider" else "Find in reader",
                        onClick = {
                            onFindRequested?.invoke() ?: run { chromeState = chromeState.copy(findUnavailable = true) }
                        },
                    )
                    ReaderActionButton(
                        "Reader settings",
                        "Open reader settings",
                        onClick = { chromeState = chromeState.copy(settingsVisible = true) },
                    )
                },
            )
            FolioGlassCard(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (pages.size > 1) {
                        var isScrubbing by remember { mutableStateOf(false) }
                        val sliderState = remember(pages.size) {
                            SliderState(
                                value = activePageIndex.toFloat(),
                                trackRange = 0f..pages.lastIndex.toFloat(),
                            )
                        }
                        LaunchedEffect(activePageIndex, isScrubbing, sliderState) {
                            if (!isScrubbing) sliderState.value = activePageIndex.toFloat()
                        }
                        val shownIndex = sliderState.value.toInt().coerceInPageIndex(pages.size)
                        Slider(
                            state = sliderState,
                            onValueChange = { value ->
                                isScrubbing = true
                                sliderState.value = value
                            },
                            onValueChangeFinished = {
                                val target = sliderState.value.toInt().coerceInPageIndex(pages.size)
                                isScrubbing = false
                                currentPage = target
                                latestOnPageChanged(target)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "Page scrubber, page ${shownIndex + 1} of ${pages.size}" },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ReaderActionButton(
                            "‹",
                            "Previous page",
                            onClick = { navigateBy(-1) },
                            enabled = activePageIndex > 0,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = unitTitle,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (pages.isEmpty()) "No pages" else "${activePageIndex + 1} of ${pages.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ReaderActionButton(
                            "›",
                            "Next page",
                            onClick = { navigateBy(1) },
                            enabled = activePageIndex < pages.lastIndex,
                        )
                        ReaderActionButton(
                            "Aa",
                            "Open reading settings",
                            onClick = { chromeState = chromeState.copy(settingsVisible = true) },
                        )
                    }
                }
            }
        }

        if (settingsVisible) {
            FolioReaderSettingsSheet(
                settings = settings,
                currentPage = pages.getOrNull(activePageIndex),
                onDismiss = { chromeState = chromeState.copy(settingsVisible = false) },
                onSettingsChange = { next, persistVisual -> updateSettings(next, persistVisual) },
                onOcrRequested = onOcrRequested,
            )
        }
        if (findUnavailable) {
            AlertDialog(
                onDismissRequest = { chromeState = chromeState.copy(findUnavailable = false) },
                title = { Text("Find in reader") },
                text = { Text("Page text search is unavailable because this reader session has no search provider.") },
                confirmButton = {
                    ReaderActionButton(
                        "OK",
                        "Close find information",
                        onClick = { chromeState = chromeState.copy(findUnavailable = false) },
                    )
                },
            )
        }
    }
}

@Composable
private fun ReaderViewport(
    pages: List<FolioReaderPage>,
    layout: FolioReaderLayout,
    rightToLeft: Boolean,
    targetPage: Int,
    spreadActive: Boolean,
    settings: FolioReaderSettings,
    decodeBudget: ReaderDecodeBudget,
    hingeBounds: Rect?,
    onTapZone: (FolioReaderTapZone) -> Unit,
    onPageChanged: (Int) -> Unit,
    pageContent: @Composable (FolioReaderPage, Modifier, FolioReaderRenderContext) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
        if (pages.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No pages available", color = Color.White)
            }
        } else when (layout) {
        FolioReaderLayout.MANGA_RTL,
        FolioReaderLayout.COMIC_LTR,
        -> {
            val pagerState = rememberPagerState(
                initialPage = targetPage.coerceInPageIndex(pages.size),
                pageCount = { pages.size },
            )
            val latestTargetPage by rememberUpdatedState(targetPage)
            LaunchedEffect(pagerState, targetPage, settings.eInkMode) {
                val safeTarget = targetPage.coerceInPageIndex(pages.size)
                if (pagerState.settledPage != safeTarget) {
                    if (settings.eInkMode) pagerState.scrollToPage(safeTarget)
                    else pagerState.animateScrollToPage(safeTarget)
                }
            }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { settled ->
                    if (settled != latestTargetPage) onPageChanged(settled)
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                reverseLayout = rightToLeft,
                beyondViewportPageCount = 1,
                key = { pages[it].key },
            ) { index ->
                ReaderPageCanvas(
                    page = pages[index],
                    modifier = Modifier.fillMaxSize(),
                    settings = settings,
                    isOnscreen = pagerState.currentPage == index,
                    shouldDecode = index in (pagerState.currentPage - 1)..(pagerState.currentPage + 1),
                    decodeBudget = decodeBudget,
                    onTapZone = onTapZone,
                    pageContent = pageContent,
                )
            }
        }

        FolioReaderLayout.VERTICAL_PAGED -> {
            val pagerState = rememberPagerState(
                initialPage = targetPage.coerceInPageIndex(pages.size),
                pageCount = { pages.size },
            )
            val latestTargetPage by rememberUpdatedState(targetPage)
            LaunchedEffect(pagerState, targetPage, settings.eInkMode) {
                val safeTarget = targetPage.coerceInPageIndex(pages.size)
                if (pagerState.settledPage != safeTarget) {
                    if (settings.eInkMode) pagerState.scrollToPage(safeTarget)
                    else pagerState.animateScrollToPage(safeTarget)
                }
            }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { settled ->
                    if (settled != latestTargetPage) onPageChanged(settled)
                }
            }
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
                key = { pages[it].key },
            ) { index ->
                ReaderPageCanvas(
                    page = pages[index],
                    modifier = Modifier.fillMaxSize(),
                    settings = settings,
                    isOnscreen = pagerState.currentPage == index,
                    shouldDecode = index in (pagerState.currentPage - 1)..(pagerState.currentPage + 1),
                    decodeBudget = decodeBudget,
                    onTapZone = onTapZone,
                    pageContent = pageContent,
                )
            }
        }

        FolioReaderLayout.DUAL_PAGE_SPREAD -> {
            val slots = if (spreadActive) 2 else 1
            val spreadCount = (pages.size + slots - 1) / slots
            val initialSpread = (targetPage / slots).coerceIn(0, spreadCount - 1)
            val pagerState = rememberPagerState(initialPage = initialSpread, pageCount = { spreadCount })
            val latestTargetPage by rememberUpdatedState(targetPage)
            LaunchedEffect(pagerState, targetPage, slots, settings.eInkMode) {
                val targetSpread = (targetPage / slots).coerceIn(0, spreadCount - 1)
                if (pagerState.settledPage != targetSpread) {
                    if (settings.eInkMode) pagerState.scrollToPage(targetSpread)
                    else pagerState.animateScrollToPage(targetSpread)
                }
            }
            LaunchedEffect(pagerState, slots) {
                snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { spread ->
                    // Preserve an odd initialPage belonging to the currently displayed spread.
                    if (latestTargetPage / slots != spread) onPageChanged(spread * slots)
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                reverseLayout = rightToLeft,
                beyondViewportPageCount = 1,
                key = { spread -> pages[spread * slots].key },
            ) { spread ->
                val firstIndex = spread * slots
                val secondIndex = firstIndex + 1
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    if (slots == 1) {
                        ReaderPageCanvas(
                            page = pages[firstIndex],
                            modifier = Modifier.fillMaxSize(),
                            settings = settings,
                            isOnscreen = pagerState.currentPage == spread,
                            shouldDecode = spread in (pagerState.currentPage - 1)..(pagerState.currentPage + 1),
                            decodeBudget = decodeBudget,
                            onTapZone = onTapZone,
                            pageContent = pageContent,
                        )
                    } else {
                        val verticalHinge = hingeBounds?.takeIf {
                            it.height > it.width && it.left >= 0f && it.right <= viewportWidthPx
                        }
                        val hingeGap = verticalHinge?.width?.let { with(LocalDensity.current) { it.toDp() } } ?: 0.dp
                        val leftPageWeight = verticalHinge?.left?.coerceAtLeast(1f) ?: 1f
                        val rightPageWeight = verticalHinge
                            ?.let { (viewportWidthPx - it.right).coerceAtLeast(1f) }
                            ?: 1f
                        val leftIndex = if (rightToLeft) secondIndex else firstIndex
                        val rightIndex = if (rightToLeft) firstIndex else secondIndex
                        if (leftIndex < pages.size) {
                            ReaderPageCanvas(
                                page = pages[leftIndex],
                                modifier = Modifier.weight(leftPageWeight).fillMaxSize(),
                                settings = settings,
                                isOnscreen = pagerState.currentPage == spread,
                                shouldDecode = spread in (pagerState.currentPage - 1)..(pagerState.currentPage + 1),
                                decodeBudget = decodeBudget,
                                onTapZone = onTapZone,
                                pageContent = pageContent,
                            )
                        } else {
                            Spacer(Modifier.weight(leftPageWeight).fillMaxSize())
                        }
                        Spacer(Modifier.width(hingeGap.coerceAtLeast(0.dp)))
                        if (rightIndex < pages.size) {
                            ReaderPageCanvas(
                                page = pages[rightIndex],
                                modifier = Modifier.weight(rightPageWeight).fillMaxSize(),
                                settings = settings,
                                isOnscreen = pagerState.currentPage == spread,
                                shouldDecode = spread in (pagerState.currentPage - 1)..(pagerState.currentPage + 1),
                                decodeBudget = decodeBudget,
                                onTapZone = onTapZone,
                                pageContent = pageContent,
                            )
                        } else {
                            Spacer(Modifier.weight(rightPageWeight).fillMaxSize())
                        }
                    }
                }
            }
        }

        FolioReaderLayout.CONTINUOUS_WEBTOON -> {
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = targetPage.coerceInPageIndex(pages.size))
            val visibleRanges by remember(listState, pages.size) {
                derivedStateOf {
                    val items = listState.layoutInfo.visibleItemsInfo
                    if (items.isEmpty()) {
                        IntRange.EMPTY to IntRange.EMPTY
                    } else {
                        val first = items.first().index
                        val last = items.last().index
                        (first..last) to readerPrefetchRange(first, last, pages.size)
                    }
                }
            }
            LaunchedEffect(listState, targetPage, settings.eInkMode) {
                val safeTarget = targetPage.coerceInPageIndex(pages.size)
                if (listState.firstVisibleItemIndex != safeTarget) {
                    if (settings.eInkMode) listState.scrollToItem(safeTarget)
                    else listState.animateScrollToItem(safeTarget)
                }
            }
            LaunchedEffect(listState) {
                snapshotFlow { listState.firstVisibleItemIndex }.distinctUntilChanged().collect(onPageChanged)
            }
            LaunchedEffect(listState, settings.autoScroll, settings.autoScrollSpeed) {
                if (settings.autoScroll) {
                    var previousFrameNanos = 0L
                    while (isActive && listState.canScrollForward) {
                        val frameNanos = withFrameNanos { it }
                        if (previousFrameNanos != 0L) {
                            val distance = readerAutoScrollDistance(settings.autoScrollSpeed, frameNanos - previousFrameNanos)
                            val consumed = listState.scrollBy(distance)
                            if (distance > 0f && consumed == 0f && !listState.canScrollForward) break
                        }
                        previousFrameNanos = frameNanos
                    }
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 0.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                itemsIndexed(pages, key = { _, page -> page.key }) { index, page ->
                    val aspectRatio = page.sourcePixelSize?.let { it.width.toFloat() / it.height } ?: 0.68f
                    ReaderPageCanvas(
                        page = page,
                        modifier = Modifier.fillMaxWidth().aspectRatio(aspectRatio.coerceIn(0.12f, 1.2f)),
                        settings = settings,
                        isOnscreen = index in visibleRanges.first,
                        shouldDecode = index in visibleRanges.second,
                        decodeBudget = decodeBudget,
                        onTapZone = onTapZone,
                        pageContent = pageContent,
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ReaderPageCanvas(
    page: FolioReaderPage,
    settings: FolioReaderSettings,
    isOnscreen: Boolean,
    shouldDecode: Boolean = isOnscreen,
    decodeBudget: ReaderDecodeBudget,
    onTapZone: (FolioReaderTapZone) -> Unit,
    pageContent: @Composable (FolioReaderPage, Modifier, FolioReaderRenderContext) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val viewportSize = with(LocalDensity.current) {
            PixelSize(
                width = maxWidth.roundToPx().coerceAtLeast(1),
                height = maxHeight.roundToPx().coerceAtLeast(1),
            )
        }
        val targetDecodeSize = ReaderDecodeResolution.targetSize(
            source = page.sourcePixelSize ?: viewportSize,
            viewport = viewportSize,
            byteBudget = READER_DECODE_VRAM_BUDGET_BYTES / MAX_ACTIVE_PAGE_DECODES,
        )
        val pageMemoryBytes = targetDecodeSize.pixelCount * RGBA_BYTES_PER_PIXEL
        val hasDecodeBudget = remember(page.key, targetDecodeSize, isOnscreen, shouldDecode, decodeBudget) {
            shouldDecode && decodeBudget.retain(page.key, pageMemoryBytes, isOnscreen)
        }
        val context = FolioReaderRenderContext(
            settings = settings,
            viewportSize = viewportSize,
            targetDecodeSize = targetDecodeSize,
            isOnscreen = isOnscreen,
            decodeBudget = decodeBudget,
            onTapZone = onTapZone,
        )
        DisposableEffect(page.key, isOnscreen, shouldDecode, hasDecodeBudget, decodeBudget) {
            if (hasDecodeBudget) decodeBudget.setOnscreen(page.key, isOnscreen)
            onDispose {
                if (hasDecodeBudget) decodeBudget.setOnscreen(page.key, false)
            }
        }
        val pageColorFilter = remember(
            settings.visualPreset,
            settings.eInkMode,
            settings.inverted,
            settings.contrast,
            settings.gamma,
            settings.brightness,
            settings.blackLevel,
            settings.sepia,
        ) { readerColorFilter(settings) }
        val imageEnhancementModifier = when {
            settings.eInkMode || settings.visualPreset == FolioReaderVisualPreset.E_INK -> Modifier
            settings.visualPreset == FolioReaderVisualPreset.CRISP_MANGA_4K ->
                Modifier.folioReaderCas(sharpness = 0.42f, inkBoost = 0.28f, deband = 0.12f)
            settings.visualPreset == FolioReaderVisualPreset.AUTO_HARDWARE_BOOST -> Modifier.folioReaderCas()
            else -> Modifier
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { colorFilter = pageColorFilter }
                .then(imageEnhancementModifier),
        ) {
            val cropScale = if (settings.borderCrop) 1.035f else 1f
            if (hasDecodeBudget) {
                pageContent(
                    page,
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = cropScale
                            scaleY = cropScale
                        },
                    context,
                )
            }
            when (settings.visualPreset) {
                FolioReaderVisualPreset.CUSTOM -> {
                    val overlay = settings.customRgba.normalized()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(overlay.red, overlay.green, overlay.blue, overlay.alpha)),
                    )
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun DefaultFolioReaderPage(
    page: FolioReaderPage,
    modifier: Modifier,
    context: FolioReaderRenderContext,
    readerAiTransformation: ReaderAiModelTransformation?,
) {
    val model = page.imageModel
    if (model != null) {
        val androidContext = LocalContext.current
        val decodeSize = context.targetDecodeSize ?: context.viewportSize
        val enhance = readerAiTransformation != null && !context.settings.eInkMode &&
            (context.settings.visualPreset == FolioReaderVisualPreset.AUTO_HARDWARE_BOOST ||
                context.settings.visualPreset == FolioReaderVisualPreset.CRISP_MANGA_4K)
        val imageTransformation = readerAiTransformation.takeIf { enhance }
        val imageRequest = remember(model, decodeSize, imageTransformation) {
            ImageRequest.Builder(androidContext)
                .data(model)
                .size(decodeSize.width, decodeSize.height)
                .apply {
                    if (imageTransformation != null) transformations(imageTransformation)
                }
                .build()
        }
        ZoomableAsyncImage(
            model = imageRequest,
            contentDescription = page.label,
            modifier = modifier,
            contentScale = ContentScale.Fit,
            onClick = { offset ->
                val zone = when {
                    offset.x < context.viewportSize.width / 3f -> FolioReaderTapZone.LEFT
                    offset.x > context.viewportSize.width * 2f / 3f -> FolioReaderTapZone.RIGHT
                    else -> FolioReaderTapZone.CENTER
                }
                context.onTapZone(zone)
            },
        )
    } else {
        ReaderPagePlaceholder(page, modifier, context)
    }
}

private const val RGBA_BYTES_PER_PIXEL = 4L
private const val MAX_ACTIVE_PAGE_DECODES = 4L

@Composable
private fun ReaderPagePlaceholder(page: FolioReaderPage, modifier: Modifier, context: FolioReaderRenderContext) {
    val coverColor = if (context.settings.eInkMode) Color(0xFFEAEAEA) else MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier = modifier.background(coverColor),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("FOLIO READER", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(page.label, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "${context.targetDecodeSize?.width ?: context.viewportSize.width} × " +
                    "${context.targetDecodeSize?.height ?: context.viewportSize.height} px",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxSize().clickable(
                    role = Role.Button,
                    onClickLabel = "Activate left page zone",
                ) { context.onTapZone(FolioReaderTapZone.LEFT) }
                    .semantics { contentDescription = "Left page navigation zone" },
            )
            Box(
                modifier = Modifier.weight(1f).fillMaxSize().clickable(
                    role = Role.Button,
                    onClickLabel = "Toggle reader controls",
                ) { context.onTapZone(FolioReaderTapZone.CENTER) }
                    .semantics { contentDescription = "Reader controls toggle zone" },
            )
            Box(
                modifier = Modifier.weight(1f).fillMaxSize().clickable(
                    role = Role.Button,
                    onClickLabel = "Activate right page zone",
                ) { context.onTapZone(FolioReaderTapZone.RIGHT) }
                    .semantics { contentDescription = "Right page navigation zone" },
            )
        }
    }
}

@Composable
private fun FolioReaderSettingsSheet(
    settings: FolioReaderSettings,
    currentPage: FolioReaderPage?,
    onDismiss: () -> Unit,
    onSettingsChange: (FolioReaderSettings, Boolean) -> Unit,
    onOcrRequested: (FolioReaderPage) -> Unit,
) {
    FolioGlassBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .heightIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Reader controls", style = MaterialTheme.typography.titleLarge)
                ReaderActionButton("Done", "Close reader settings", onDismiss)
            }
            Text("Page flow", style = MaterialTheme.typography.titleMedium)
            ReaderPillRow(
                labels = FolioReaderLayout.entries,
                selected = settings.layout,
                onSelected = {
                    val nextDirection = when (it) {
                        FolioReaderLayout.MANGA_RTL -> FolioReaderDirection.RIGHT_TO_LEFT
                        FolioReaderLayout.COMIC_LTR -> FolioReaderDirection.LEFT_TO_RIGHT
                        else -> settings.spreadDirection
                    }
                    onSettingsChange(settings.copy(layout = it, spreadDirection = nextDirection), false)
                },
            )
            if (settings.layout == FolioReaderLayout.DUAL_PAGE_SPREAD) {
                Text("Spread direction", style = MaterialTheme.typography.titleSmall)
                ReaderPillRow(
                    labels = FolioReaderDirection.entries,
                    selected = settings.spreadDirection,
                    onSelected = { onSettingsChange(settings.copy(spreadDirection = it), false) },
                )
            }
            HorizontalDivider()
            Text("Visual preset", style = MaterialTheme.typography.titleMedium)
            ReaderPillRow(
                labels = FolioReaderVisualPreset.entries,
                selected = settings.visualPreset,
                onSelected = { preset ->
                    val next = when (preset) {
                        FolioReaderVisualPreset.AUTO_HARDWARE_BOOST -> settings.copy(
                            visualPreset = preset,
                            eInkMode = false,
                            inverted = false,
                        )
                        FolioReaderVisualPreset.CRISP_MANGA_4K -> settings.copy(
                            visualPreset = preset,
                            eInkMode = false,
                            inverted = false,
                            contrast = maxOf(settings.contrast, 1.18f),
                        )
                        FolioReaderVisualPreset.VIBRANT_MANHWA -> settings.copy(
                            visualPreset = preset,
                            eInkMode = false,
                            inverted = false,
                        )
                        FolioReaderVisualPreset.OLED_NIGHT -> settings.copy(
                            visualPreset = preset,
                            eInkMode = false,
                            inverted = false,
                            brightness = minOf(settings.brightness, -0.08f),
                        )
                        FolioReaderVisualPreset.E_INK -> settings.copy(
                            visualPreset = preset,
                            eInkMode = true,
                            inverted = false,
                        )
                        FolioReaderVisualPreset.CUSTOM -> settings.copy(visualPreset = preset, eInkMode = false)
                    }
                    onSettingsChange(next, true)
                },
            )
            ReaderSlider("Brightness", settings.brightness, -1f..1f, percent = true) {
                onSettingsChange(settings.copy(brightness = it), true)
            }
            ReaderSlider("Contrast", settings.contrast, 0.5f..2f, percent = true) {
                onSettingsChange(settings.copy(contrast = it), true)
            }
            ReaderSlider("Gamma", settings.gamma, 0.5f..2.5f, percent = false) {
                onSettingsChange(settings.copy(gamma = it), true)
            }
            ReaderSlider("Black level", settings.blackLevel, 0f..1f, percent = true) {
                onSettingsChange(settings.copy(blackLevel = it), true)
            }
            ReaderSlider("Sepia", settings.sepia, 0f..1f, percent = true) {
                onSettingsChange(settings.copy(sepia = it), true)
            }
            ReaderSettingSwitch("Invert colors", settings.inverted) {
                onSettingsChange(settings.copy(inverted = it), true)
            }
            ReaderSettingSwitch("E-Ink rendering", settings.eInkMode) {
                onSettingsChange(
                    settings.copy(
                        eInkMode = it,
                        visualPreset = if (it) FolioReaderVisualPreset.E_INK else FolioReaderVisualPreset.AUTO_HARDWARE_BOOST,
                    ),
                    true,
                )
            }
            if (settings.visualPreset == FolioReaderVisualPreset.CUSTOM) {
                Text("Custom RGBA overlay", style = MaterialTheme.typography.titleSmall)
                ReaderSlider("Red", settings.customRgba.red, 0f..1f, percent = true) {
                    onSettingsChange(settings.copy(customRgba = settings.customRgba.copy(red = it)), true)
                }
                ReaderSlider("Green", settings.customRgba.green, 0f..1f, percent = true) {
                    onSettingsChange(settings.copy(customRgba = settings.customRgba.copy(green = it)), true)
                }
                ReaderSlider("Blue", settings.customRgba.blue, 0f..1f, percent = true) {
                    onSettingsChange(settings.copy(customRgba = settings.customRgba.copy(blue = it)), true)
                }
                ReaderSlider("Alpha", settings.customRgba.alpha, 0f..1f, percent = true) {
                    onSettingsChange(settings.copy(customRgba = settings.customRgba.copy(alpha = it)), true)
                }
            }
            HorizontalDivider()
            Text("Reading behavior", style = MaterialTheme.typography.titleMedium)
            ReaderSettingSwitch("Auto-scroll webtoon pages", settings.autoScroll) {
                onSettingsChange(settings.copy(autoScroll = it), false)
            }
            if (settings.autoScroll) {
                ReaderSlider("Scroll speed", settings.autoScrollSpeed, 8f..240f, percent = false) {
                    onSettingsChange(settings.copy(autoScrollSpeed = it), false)
                }
            }
            ReaderSettingSwitch("Crop page borders", settings.borderCrop) {
                onSettingsChange(settings.copy(borderCrop = it), false)
            }
            ReaderSettingSwitch("Preload on Wi-Fi only", settings.preloadOnlyOnWifi) {
                onSettingsChange(settings.copy(preloadOnlyOnWifi = it), false)
            }
            Button(
                onClick = { currentPage?.let(onOcrRequested) },
                enabled = currentPage != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                    contentDescription = "Recognize text on the current page"
                },
            ) {
                Text("Recognize text on this page")
            }
        }
    }
}

@Composable
private fun <T> ReaderPillRow(
    labels: List<T>,
    selected: T,
    onSelected: (T) -> Unit,
) where T : Enum<T> {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEach { item ->
            FolioMediaScopePill(
                label = when (item) {
                    is FolioReaderLayout -> item.label
                    is FolioReaderDirection -> item.label
                    is FolioReaderVisualPreset -> item.label
                    else -> item.name
                },
                selected = item == selected,
                onClick = { onSelected(item) },
            )
        }
    }
}

@Composable
private fun ReaderActionButton(
    text: String,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    val pointerInteractions = remember { MutableInteractionSource() }
    val hovered by pointerInteractions.collectIsHoveredAsState()
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(pointerInteractions)
            .then(
                if (focused || hovered) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            )
            .semantics { contentDescription = description },
    ) {
        Text(text)
    }
}

@Composable
private fun ReaderSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    percent: Boolean,
    onValueChange: (Float) -> Unit,
) {
    Column {
        val sliderState = remember(range) { SliderState(value = value.coerceIn(range), trackRange = range) }
        SideEffect { sliderState.value = value.coerceIn(range) }
        val shownValue = if (percent) "${(value * 100).toInt()}%" else "${"%.2f".format(value)}"
        Text("$label · $shownValue", style = MaterialTheme.typography.labelLarge)
        Slider(
            state = sliderState,
            modifier = Modifier.semantics { contentDescription = label },
            onValueChange = { updated ->
                sliderState.value = updated
                onValueChange(updated)
            },
        )
    }
}

@Composable
private fun ReaderSettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

internal fun Int.coerceInPageIndex(pageCount: Int): Int = if (pageCount <= 0) 0 else coerceIn(0, pageCount - 1)

internal data class ReaderChromeState(
    val hudVisible: Boolean = true,
    val settingsVisible: Boolean = false,
    val findUnavailable: Boolean = false,
)

internal val readerChromeStateSaver = mapSaver(
    save = { state ->
        mapOf(
            "hudVisible" to state.hudVisible,
            "settingsVisible" to state.settingsVisible,
            "findUnavailable" to state.findUnavailable,
        )
    },
    restore = { saved ->
        ReaderChromeState(
            hudVisible = saved["hudVisible"] as? Boolean ?: true,
            settingsVisible = saved["settingsVisible"] as? Boolean ?: false,
            findUnavailable = saved["findUnavailable"] as? Boolean ?: false,
        )
    },
)

internal val folioReaderSettingsSaver = mapSaver(
    save = { settings ->
        mapOf(
            "layout" to settings.layout.name,
            "spreadDirection" to settings.spreadDirection.name,
            "visualPreset" to settings.visualPreset.name,
            "brightness" to settings.brightness,
            "contrast" to settings.contrast,
            "gamma" to settings.gamma,
            "blackLevel" to settings.blackLevel,
            "sepia" to settings.sepia,
            "inverted" to settings.inverted,
            "customRed" to settings.customRgba.red,
            "customGreen" to settings.customRgba.green,
            "customBlue" to settings.customRgba.blue,
            "customAlpha" to settings.customRgba.alpha,
            "eInkMode" to settings.eInkMode,
            "autoScroll" to settings.autoScroll,
            "autoScrollSpeed" to settings.autoScrollSpeed,
            "borderCrop" to settings.borderCrop,
            "preloadOnlyOnWifi" to settings.preloadOnlyOnWifi,
        )
    },
    restore = { saved ->
        FolioReaderSettings(
            layout = saved.savedEnum("layout", FolioReaderLayout.MANGA_RTL),
            spreadDirection = saved.savedEnum("spreadDirection", FolioReaderDirection.RIGHT_TO_LEFT),
            visualPreset = saved.savedEnum("visualPreset", FolioReaderVisualPreset.AUTO_HARDWARE_BOOST),
            brightness = saved.savedFloat("brightness", 0f),
            contrast = saved.savedFloat("contrast", 1f),
            gamma = saved.savedFloat("gamma", 1f),
            blackLevel = saved.savedFloat("blackLevel", 0f),
            sepia = saved.savedFloat("sepia", 0f),
            inverted = saved["inverted"] as? Boolean ?: false,
            customRgba = FolioReaderRgba(
                red = saved.savedFloat("customRed", 0.28f),
                green = saved.savedFloat("customGreen", 0.13f),
                blue = saved.savedFloat("customBlue", 0.04f),
                alpha = saved.savedFloat("customAlpha", 0.18f),
            ),
            eInkMode = saved["eInkMode"] as? Boolean ?: false,
            autoScroll = saved["autoScroll"] as? Boolean ?: false,
            autoScrollSpeed = saved.savedFloat("autoScrollSpeed", 48f),
            borderCrop = saved["borderCrop"] as? Boolean ?: false,
            preloadOnlyOnWifi = saved["preloadOnlyOnWifi"] as? Boolean ?: true,
        )
    },
)

private inline fun <reified T : Enum<T>> Map<String, Any?>.savedEnum(key: String, default: T): T =
    (this[key] as? String)?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

private fun Map<String, Any?>.savedFloat(key: String, default: Float): Float =
    (this[key] as? Number)?.toFloat() ?: default

private fun FolioReaderSettings.toVisualSettingsJson(): String = org.json.JSONObject()
    .put("visualPreset", visualPreset.name)
    .put("spreadDirection", spreadDirection.name)
    .put("brightness", brightness)
    .put("contrast", contrast)
    .put("gamma", gamma)
    .put("blackLevel", blackLevel)
    .put("sepia", sepia)
    .put("inverted", inverted)
    .put("eInkMode", eInkMode)
    .put("rgbaRed", customRgba.red)
    .put("rgbaGreen", customRgba.green)
    .put("rgbaBlue", customRgba.blue)
    .put("rgbaAlpha", customRgba.alpha)
    .toString()

private fun String.applyVisualSettings(current: FolioReaderSettings): FolioReaderSettings = runCatching {
    val json = org.json.JSONObject(this)
    val preset = runCatching { FolioReaderVisualPreset.valueOf(json.optString("visualPreset")) }
        .getOrDefault(current.visualPreset)
    val direction = runCatching { FolioReaderDirection.valueOf(json.optString("spreadDirection")) }
        .getOrDefault(current.spreadDirection)
    current.copy(
        visualPreset = preset,
        spreadDirection = direction,
        brightness = json.optDouble("brightness", current.brightness.toDouble()).toFloat().coerceIn(-1f, 1f),
        contrast = json.optDouble("contrast", current.contrast.toDouble()).toFloat().coerceIn(0.5f, 2f),
        gamma = json.optDouble("gamma", current.gamma.toDouble()).toFloat().coerceIn(0.5f, 2.5f),
        blackLevel = json.optDouble("blackLevel", current.blackLevel.toDouble()).toFloat().coerceIn(0f, 1f),
        sepia = json.optDouble("sepia", current.sepia.toDouble()).toFloat().coerceIn(0f, 1f),
        inverted = json.optBoolean("inverted", current.inverted),
        eInkMode = json.optBoolean("eInkMode", current.eInkMode),
        customRgba = FolioReaderRgba(
            red = json.optDouble("rgbaRed", current.customRgba.red.toDouble()).toFloat().coerceIn(0f, 1f),
            green = json.optDouble("rgbaGreen", current.customRgba.green.toDouble()).toFloat().coerceIn(0f, 1f),
            blue = json.optDouble("rgbaBlue", current.customRgba.blue.toDouble()).toFloat().coerceIn(0f, 1f),
            alpha = json.optDouble("rgbaAlpha", current.customRgba.alpha.toDouble()).toFloat().coerceIn(0f, 1f),
        ),
    )
}.getOrDefault(current)

private fun readerColorFilter(settings: FolioReaderSettings): ColorFilter {
    val preset = settings.visualPreset
    val grayscale = settings.eInkMode || preset == FolioReaderVisualPreset.E_INK
    val inverted = settings.inverted
    val presetContrast = when (preset) {
        FolioReaderVisualPreset.CRISP_MANGA_4K -> maxOf(settings.contrast, 1.18f)
        FolioReaderVisualPreset.OLED_NIGHT -> maxOf(settings.contrast, 1.1f)
        else -> settings.contrast
    }
    val contrast = presetContrast.coerceIn(0.25f, 2.5f)
    val gamma = settings.gamma.coerceIn(0.5f, 2.5f)
    val gammaExponent = 1f / gamma
    // A ColorMatrix is linear; this tangent approximation keeps default Coil rendering responsive
    // to the gamma control while custom renderers can apply the exact nonlinear transfer curve.
    val gammaScale = gammaExponent * 0.5f.pow(gammaExponent - 1f)
    val gammaOffset = 0.5f.pow(gammaExponent) - 0.5f * gammaScale
    val nightOffset = if (preset == FolioReaderVisualPreset.OLED_NIGHT) -18f else 0f
    val brightnessOffset = (settings.brightness.coerceIn(-1f, 1f) * 255f) +
        (settings.blackLevel.coerceIn(0f, 1f) * 36f) + nightOffset
    val sepiaAmount = settings.sepia.coerceIn(0f, 1f)
    val saturation = if (preset == FolioReaderVisualPreset.VIBRANT_MANHWA) 1.22f else 1f
    val saturationRows = arrayOf(
        floatArrayOf(0.2126f + 0.7874f * saturation, 0.7152f - 0.7152f * saturation, 0.0722f - 0.0722f * saturation),
        floatArrayOf(0.2126f - 0.2126f * saturation, 0.7152f + 0.2848f * saturation, 0.0722f - 0.0722f * saturation),
        floatArrayOf(0.2126f - 0.2126f * saturation, 0.7152f - 0.7152f * saturation, 0.0722f + 0.9278f * saturation),
    )
    val grayscaleRows = arrayOf(
        floatArrayOf(0.2126f, 0.7152f, 0.0722f),
        floatArrayOf(0.2126f, 0.7152f, 0.0722f),
        floatArrayOf(0.2126f, 0.7152f, 0.0722f),
    )
    val sepiaRows = arrayOf(
        floatArrayOf(0.393f, 0.769f, 0.189f),
        floatArrayOf(0.349f, 0.686f, 0.168f),
        floatArrayOf(0.272f, 0.534f, 0.131f),
    )
    val sourceRows = if (grayscale) grayscaleRows else saturationRows
    val rows = Array(3) { row ->
        FloatArray(3) { column ->
            val base = sourceRows[row][column]
            val sepia = sepiaRows[row][column]
            val mixed = base + (sepia - base) * sepiaAmount
            if (inverted) -mixed * contrast * gammaScale else mixed * contrast * gammaScale
        }
    }
    val contrastOffset = (1f - contrast) * 127.5f + brightnessOffset + gammaOffset * contrast * 255f
    val offset = if (inverted) 255f - contrastOffset else contrastOffset
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                rows[0][0], rows[0][1], rows[0][2], 0f, offset,
                rows[1][0], rows[1][1], rows[1][2], 0f, offset,
                rows[2][0], rows[2][1], rows[2][2], 0f, offset,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}
