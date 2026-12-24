package com.folio.feature.player.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.MediaRouteButton
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.folio.core.designsystem.glass.folioLiquidGlass
import com.folio.core.designsystem.theme.LocalAverageFrameTimeMillis
import com.folio.core.designsystem.theme.LocalEInkMode
import com.folio.core.designsystem.theme.LocalGlassDensity
import com.folio.core.designsystem.theme.LocalMotionEnabled
import com.folio.feature.player.playback.PlayerSleepTimer
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

enum class PlayerPosture {
    NORMAL,
    BOOK,
    TABLETOP,
}

fun PlayerPosture.usesSeparateControlDeck(): Boolean = this == PlayerPosture.TABLETOP

enum class Anime4KPreset(val label: String) {
    OFF("Off"),
    AUTO_HARDWARE("Auto hardware"),
    FAST_SHARPEN("Fast sharpen"),
    MODE_A("Mode A"),
    MODE_A_PLUS("Mode A+"),
    MODE_B("Mode B"),
    MODE_C("Mode C"),
}

data class PlayerTrackOption(val id: String, val label: String)

data class PlayerUiState(
    val title: String,
    val subtitle: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isLive: Boolean = false,
    val positionMillis: Long = 0L,
    val bufferedPositionMillis: Long = 0L,
    val durationMillis: Long = 0L,
    val playbackSpeed: Float = 1f,
    val qualityLabel: String? = null,
    val hasHdr: Boolean = false,
    val audioTracks: List<PlayerTrackOption> = emptyList(),
    val selectedAudioTrackId: String? = null,
    val subtitleTracks: List<PlayerTrackOption> = emptyList(),
    val selectedSubtitleTrackId: String? = null,
    val sleepTimerRemainingMillis: Long? = null,
    val introEndMillis: Long? = null,
    val creditsStartMillis: Long? = null,
    val anime4kPreset: Anime4KPreset = Anime4KPreset.OFF,
    val enhancementStatus: String = "Enhancement off",
    val comparisonSplitFraction: Float = 0.5f,
)

data class PlayerCallbacks(
    val onBack: () -> Unit = {},
    val onPlayPause: () -> Unit = {},
    val onSeekTo: (Long) -> Unit = {},
    val onSeekBy: (Long) -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onSkipIntro: () -> Unit = {},
    val onSkipCredits: () -> Unit = {},
    val onPlaybackSpeedSelected: (Float) -> Unit = {},
    val onAudioTrackSelected: (String) -> Unit = {},
    val onSubtitleTrackSelected: (String?) -> Unit = {},
    val onSleepTimerSelected: (Long?) -> Unit = {},
    val onSleepTimerFadeMultiplier: (Float) -> Unit = {},
    /** Normalized swipe delta, with an upward swipe reported as positive. */
    val onBrightnessGestureDelta: (Float) -> Unit = {},
    /** Normalized swipe delta, with an upward swipe reported as positive. */
    val onVolumeGestureDelta: (Float) -> Unit = {},
    val onAnime4KPresetSelected: (Anime4KPreset) -> Unit = {},
    val onComparisonSplitChanged: (Float) -> Unit = {},
    val onEnterPictureInPicture: () -> Unit = {},
    /** The Activity must present its configured MediaRouter/Cast route picker. */
    val onCastRoutePickerRequested: () -> Unit = {},
)

@Composable
@androidx.annotation.OptIn(UnstableApi::class)
fun PlayerScreen(
    player: Player?,
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    modifier: Modifier = Modifier,
    posture: PlayerPosture = PlayerPosture.NORMAL,
    castPlayer: CastPlayer? = null,
) {
    val isEInk = LocalEInkMode.current
    val motionEnabled = LocalMotionEnabled.current
    val glassDensity = LocalGlassDensity.current
    val currentCallbacks by rememberUpdatedState(callbacks)
    val onSleepTimerFadeMultiplier by rememberUpdatedState(callbacks.onSleepTimerFadeMultiplier)
    val averageFrameTimeMillis = LocalAverageFrameTimeMillis.current
    val fadeMultiplier = state.sleepTimerRemainingMillis
        ?.let(PlayerSleepTimer::fadeMultiplier)
        ?: 1f
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var controlsLocked by rememberSaveable { mutableStateOf(false) }
    var unlockPromptVisible by rememberSaveable { mutableStateOf(false) }
    var visualTuningVisible by rememberSaveable { mutableStateOf(false) }
    var interactionActive by remember { mutableStateOf(false) }
    val keyboardFocusRequester = remember { FocusRequester() }
    LaunchedEffect(keyboardFocusRequester, visualTuningVisible, controlsLocked) {
        if (!visualTuningVisible) keyboardFocusRequester.requestFocus()
    }
    val keyboardModifier = Modifier
        .focusRequester(keyboardFocusRequester)
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || (event.isCtrlPressed && event.key == Key.F)) {
                return@onKeyEvent false
            }
            if (controlsLocked) {
                if (event.key == Key.Escape) {
                    unlockPromptVisible = true
                    return@onKeyEvent true
                }
                return@onKeyEvent false
            }
            if (visualTuningVisible) {
                if (event.key == Key.Escape) {
                    visualTuningVisible = false
                    return@onKeyEvent true
                }
                return@onKeyEvent false
            }
            when (event.key) {
                Key.DirectionLeft -> currentCallbacks.onSeekBy(-DOUBLE_TAP_SEEK_MILLIS)
                Key.DirectionRight -> currentCallbacks.onSeekBy(DOUBLE_TAP_SEEK_MILLIS)
                Key.Spacebar -> currentCallbacks.onPlayPause()
                Key.PageUp -> currentCallbacks.onPrevious()
                Key.PageDown -> currentCallbacks.onNext()
                Key.Escape -> currentCallbacks.onBack()
                else -> return@onKeyEvent false
            }
            true
        }
        .focusable()

    LaunchedEffect(fadeMultiplier) {
        onSleepTimerFadeMultiplier(fadeMultiplier)
    }
    LaunchedEffect(state.isPlaying, controlsVisible, posture, interactionActive, visualTuningVisible) {
        if (state.isPlaying && controlsVisible && posture != PlayerPosture.TABLETOP &&
            !interactionActive && !visualTuningVisible
        ) {
            delay(CONTROLS_HIDE_DELAY_MILLIS)
            controlsVisible = false
        }
    }

    val surfaceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        SURFACE_TYPE_SURFACE_VIEW
    } else {
        SURFACE_TYPE_TEXTURE_VIEW
    }
    val surface = @Composable {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(state.durationMillis, posture, controlsLocked) {
                    detectTapGestures(
                        onTap = {
                            if (controlsLocked) {
                                unlockPromptVisible = true
                            } else {
                                controlsVisible = !controlsVisible
                            }
                        },
                        onDoubleTap = { point ->
                            if (!controlsLocked) {
                                currentCallbacks.onSeekBy(
                                    if (point.x < size.width / 2f) {
                                        -DOUBLE_TAP_SEEK_MILLIS
                                    } else {
                                        DOUBLE_TAP_SEEK_MILLIS
                                    },
                                )
                                controlsVisible = true
                            }
                        },
                    )
                }
                .pointerInput(posture, controlsLocked) {
                    var adjustBrightness = false
                    detectVerticalDragGestures(
                        onDragStart = { offset -> adjustBrightness = offset.x < size.width / 2f },
                        onVerticalDrag = { change, dragAmount ->
                            if (!controlsLocked && size.height > 0) {
                                change.consume()
                                val delta = -dragAmount / size.height.toFloat()
                                if (adjustBrightness) {
                                    currentCallbacks.onBrightnessGestureDelta(delta)
                                } else {
                                    currentCallbacks.onVolumeGestureDelta(delta)
                                }
                            }
                        },
                    )
                },
        ) {
            PlayerSurface(
                player = player,
                modifier = Modifier.fillMaxSize(),
                surfaceType = surfaceType,
            )
            if (state.isBuffering) {
                PlayerStatusChip(
                    text = "BUFFERING",
                    modifier = Modifier.align(Alignment.Center),
                    glassDensity = glassDensity,
                    isEInk = isEInk,
                    averageFrameTimeMillis = averageFrameTimeMillis,
                )
            }
        }
    }

    if (posture.usesSeparateControlDeck()) {
        Column(modifier = modifier.then(keyboardModifier).fillMaxSize().background(Color.Black)) {
            Box(modifier = Modifier.weight(if (controlsLocked) 1f else 0.58f).fillMaxWidth()) {
                surface()
                if (!controlsLocked) {
                    PlayerTopBar(
                        state = state,
                        callbacks = callbacks,
                        isEInk = isEInk,
                        glassDensity = glassDensity,
                        averageFrameTimeMillis = averageFrameTimeMillis,
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
                    )
                    CenterControls(
                        state = state,
                        callbacks = callbacks,
                        isEInk = isEInk,
                        glassDensity = glassDensity,
                        averageFrameTimeMillis = averageFrameTimeMillis,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                if (controlsLocked && unlockPromptVisible) {
                    UnlockControlsPrompt(
                        onUnlock = {
                            controlsLocked = false
                            unlockPromptVisible = false
                            controlsVisible = true
                        },
                        modifier = Modifier.align(Alignment.Center),
                        isEInk = isEInk,
                        glassDensity = glassDensity,
                        averageFrameTimeMillis = averageFrameTimeMillis,
                    )
                }
            }
            if (!controlsLocked) {
                PlayerControlDeck(
                    state = state,
                    callbacks = callbacks,
                    castPlayer = castPlayer,
                    isEInk = isEInk,
                    glassDensity = glassDensity,
                    averageFrameTimeMillis = averageFrameTimeMillis,
                    onLock = { controlsLocked = true },
                    onOpenVisualTuning = { visualTuningVisible = true },
                    onInteractionActiveChanged = { interactionActive = it },
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    } else {
        Box(modifier = modifier.then(keyboardModifier).fillMaxSize().background(Color.Black)) {
            surface()
            AnimatedVisibility(
                visible = controlsVisible && !controlsLocked,
                enter = if (motionEnabled) fadeIn(tween(160)) else EnterTransition.None,
                exit = if (motionEnabled) fadeOut(tween(120)) else ExitTransition.None,
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(Modifier.fillMaxSize()) {
                    PlayerTopBar(
                        state = state,
                        callbacks = callbacks,
                        isEInk = isEInk,
                        glassDensity = glassDensity,
                        averageFrameTimeMillis = averageFrameTimeMillis,
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp),
                    )
                    CenterControls(
                        state = state,
                        callbacks = callbacks,
                        isEInk = isEInk,
                        glassDensity = glassDensity,
                        averageFrameTimeMillis = averageFrameTimeMillis,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    PlayerControlDeck(
                        state = state,
                        callbacks = callbacks,
                        castPlayer = castPlayer,
                        isEInk = isEInk,
                        glassDensity = glassDensity,
                        averageFrameTimeMillis = averageFrameTimeMillis,
                        onLock = {
                            controlsLocked = true
                            controlsVisible = false
                        },
                        onOpenVisualTuning = { visualTuningVisible = true },
                        onInteractionActiveChanged = { interactionActive = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(16.dp),
                    )
                }
            }
            if (controlsLocked && unlockPromptVisible) {
                UnlockControlsPrompt(
                    onUnlock = {
                        controlsLocked = false
                        unlockPromptVisible = false
                        controlsVisible = true
                    },
                    modifier = Modifier.align(Alignment.Center),
                    isEInk = isEInk,
                    glassDensity = glassDensity,
                    averageFrameTimeMillis = averageFrameTimeMillis,
                )
            }
        }
    }

    if (visualTuningVisible) {
        VisualTuningSheet(
            state = state,
            onDismiss = { visualTuningVisible = false },
            onPresetSelected = callbacks.onAnime4KPresetSelected,
            onComparisonSplitChanged = callbacks.onComparisonSplitChanged,
        )
    }
}

@Composable
private fun PlayerTopBar(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    isEInk: Boolean,
    glassDensity: Float,
    averageFrameTimeMillis: Float,
    modifier: Modifier = Modifier,
) {
    PlayerGlassPanel(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        glassDensity = glassDensity,
        isEInk = isEInk,
        averageFrameTimeMillis = averageFrameTimeMillis,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PlayerButton("Back", callbacks.onBack, accessibilityLabel = "Back from player")
            Column(modifier = Modifier.weight(1f)) {
                Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                state.subtitle?.let {
                    Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.isLive) {
                    PlayerStatusChip(
                        text = "LIVE",
                        glassDensity = glassDensity,
                        isEInk = isEInk,
                        averageFrameTimeMillis = averageFrameTimeMillis,
                    )
                }
                state.qualityLabel?.let {
                    PlayerStatusChip(
                        text = it,
                        glassDensity = glassDensity,
                        isEInk = isEInk,
                        averageFrameTimeMillis = averageFrameTimeMillis,
                    )
                }
                if (state.hasHdr) {
                    PlayerStatusChip(
                        text = "HDR",
                        glassDensity = glassDensity,
                        isEInk = isEInk,
                        averageFrameTimeMillis = averageFrameTimeMillis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CenterControls(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    isEInk: Boolean,
    glassDensity: Float,
    averageFrameTimeMillis: Float,
    modifier: Modifier = Modifier,
) {
    PlayerGlassPanel(
        modifier = modifier,
        shape = CircleShape,
        glassDensity = glassDensity,
        isEInk = isEInk,
        averageFrameTimeMillis = averageFrameTimeMillis,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PlayerButton("Previous", callbacks.onPrevious)
            PlayerButton(
                "−10",
                { callbacks.onSeekBy(-DOUBLE_TAP_SEEK_MILLIS) },
                accessibilityLabel = "Seek backward 10 seconds",
            )
            PlayerButton(if (state.isPlaying) "Pause" else "Play", callbacks.onPlayPause, emphasized = true)
            PlayerButton(
                "+10",
                { callbacks.onSeekBy(DOUBLE_TAP_SEEK_MILLIS) },
                accessibilityLabel = "Seek forward 10 seconds",
            )
            PlayerButton("Next", callbacks.onNext)
        }
    }
}

@Composable
@androidx.annotation.OptIn(UnstableApi::class)
private fun PlayerControlDeck(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    castPlayer: CastPlayer?,
    isEInk: Boolean,
    glassDensity: Float,
    averageFrameTimeMillis: Float,
    onLock: () -> Unit,
    onOpenVisualTuning: () -> Unit,
    onInteractionActiveChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val activeMenus = remember { mutableStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    LaunchedEffect(activeMenus.value, scrubbing) {
        onInteractionActiveChanged(activeMenus.value > 0 || scrubbing)
    }
    val onMenuExpandedChanged: (Boolean) -> Unit = { expanded ->
        activeMenus.value = (activeMenus.value + if (expanded) 1 else -1).coerceAtLeast(0)
    }
    val showSkipIntro = state.introEndMillis != null && state.positionMillis < state.introEndMillis
    val showSkipCredits = !showSkipIntro &&
        state.creditsStartMillis != null &&
        state.durationMillis > state.creditsStartMillis &&
        state.positionMillis >= state.creditsStartMillis
    PlayerGlassPanel(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        glassDensity = glassDensity,
        isEInk = isEInk,
        averageFrameTimeMillis = averageFrameTimeMillis,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showSkipIntro || showSkipCredits) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = {
                            if (showSkipIntro) callbacks.onSkipIntro() else callbacks.onSkipCredits()
                        },
                        modifier = Modifier.heightIn(min = 48.dp).playerFocusRing(),
                    ) {
                        Text(if (showSkipIntro) "Skip intro" else "Skip credits")
                    }
                }
            }
            PlayerSeekBar(state, callbacks, onScrubbingChanged = { scrubbing = it })
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = onOpenVisualTuning,
                    modifier = Modifier.heightIn(min = 48.dp).playerFocusRing()
                        .semantics { contentDescription = "Open visual tuning" },
                ) { Text("Visual tuning") }
                FolioCastButton(castPlayer)
                TextButton(
                    onClick = callbacks.onEnterPictureInPicture,
                    modifier = Modifier.heightIn(min = 48.dp).playerFocusRing()
                        .semantics { contentDescription = "Enter picture in picture" },
                ) { Text("PiP") }
                TextButton(
                    onClick = onLock,
                    modifier = Modifier.heightIn(min = 48.dp).playerFocusRing()
                        .semantics { contentDescription = "Lock player controls" },
                ) { Text("Lock") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TrackSelector(
                    label = "Audio",
                    options = state.audioTracks,
                    selectedId = state.selectedAudioTrackId,
                    onSelected = { id -> id?.let(callbacks.onAudioTrackSelected) },
                    onExpandedChanged = onMenuExpandedChanged,
                )
                TrackSelector(
                    label = "Subtitles",
                    options = state.subtitleTracks,
                    selectedId = state.selectedSubtitleTrackId,
                    allowOff = true,
                    onSelected = callbacks.onSubtitleTrackSelected,
                    onExpandedChanged = onMenuExpandedChanged,
                )
                PlaybackSpeedSelector(state.playbackSpeed, callbacks.onPlaybackSpeedSelected, onMenuExpandedChanged)
                SleepTimerSelector(state.sleepTimerRemainingMillis, callbacks.onSleepTimerSelected, onMenuExpandedChanged)
            }
        }
    }
}

/** Invokes the app-provided route-picker hook when a Cast player/context is available. */
@Composable
@androidx.annotation.OptIn(UnstableApi::class)
fun FolioCastButton(
    castPlayer: CastPlayer?,
    modifier: Modifier = Modifier,
) {
    if (castPlayer != null) {
        MediaRouteButton(
            modifier = modifier.heightIn(min = 48.dp).playerFocusRing()
                .semantics { contentDescription = "Choose cast device" },
        )
    } else {
        TextButton(
            onClick = {},
            enabled = false,
            modifier = modifier.heightIn(min = 48.dp).playerFocusRing()
                .semantics { contentDescription = "Cast unavailable" },
        ) {
            Text("Cast unavailable")
        }
    }
}

@Composable
private fun UnlockControlsPrompt(
    onUnlock: () -> Unit,
    isEInk: Boolean,
    glassDensity: Float,
    averageFrameTimeMillis: Float,
    modifier: Modifier = Modifier,
) {
    PlayerGlassPanel(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        glassDensity = glassDensity,
        isEInk = isEInk,
        averageFrameTimeMillis = averageFrameTimeMillis,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Controls locked")
            PlayerButton("Unlock", onUnlock, accessibilityLabel = "Unlock player controls")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisualTuningSheet(
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onPresetSelected: (Anime4KPreset) -> Unit,
    onComparisonSplitChanged: (Float) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Visual tuning", style = MaterialTheme.typography.titleLarge)
            Text("Anime4K", style = MaterialTheme.typography.titleMedium)
            Anime4KPreset.entries.forEach { preset ->
                FilterChip(
                    selected = state.anime4kPreset == preset,
                    onClick = { onPresetSelected(preset) },
                    label = { Text(preset.label) },
                )
            }
            Text(state.enhancementStatus, style = MaterialTheme.typography.bodyMedium)
            Text("Original / enhanced split", style = MaterialTheme.typography.titleSmall)
            val sliderState = rememberSliderState(
                value = state.comparisonSplitFraction.coerceIn(0f, 1f),
                trackRange = 0f..1f,
            )
            LaunchedEffect(state.comparisonSplitFraction) {
                sliderState.value = state.comparisonSplitFraction.coerceIn(0f, 1f)
            }
            Slider(
                state = sliderState,
                modifier = Modifier.semantics { contentDescription = "Original to enhanced split position" },
                onValueChange = {
                    sliderState.value = it
                    onComparisonSplitChanged(it)
                },
            )
        }
    }
}

@Composable
private fun PlayerSeekBar(
    state: PlayerUiState,
    callbacks: PlayerCallbacks,
    onScrubbingChanged: (Boolean) -> Unit = {},
) {
    val duration = state.durationMillis.coerceAtLeast(0L)
    var isScrubbing by remember { mutableStateOf(false) }
    var previewPosition by remember { mutableLongStateOf(state.positionMillis) }
    // Keep the user's dragged position stable across 250 ms playback ticks.
    val shownPosition = if (isScrubbing) previewPosition else state.positionMillis.coerceIn(0L, duration)
    if (duration > 0L) {
        val sliderState = rememberSliderState(
            value = shownPosition.toFloat().coerceIn(0f, duration.toFloat()),
            trackRange = 0f..duration.toFloat(),
        )
        LaunchedEffect(shownPosition, duration, isScrubbing) {
            if (!isScrubbing) {
                sliderState.value = shownPosition.toFloat().coerceIn(0f, duration.toFloat())
            }
        }
        Slider(
            state = sliderState,
            modifier = Modifier.semantics {
                contentDescription = "Playback position"
                stateDescription = "${formatPlayerTime(shownPosition)} of ${formatPlayerTime(duration)}"
            },
            onValueChange = { value ->
                sliderState.value = value
                if (!isScrubbing) {
                    isScrubbing = true
                    onScrubbingChanged(true)
                }
                previewPosition = value.roundToLong()
            },
            onValueChangeFinished = {
                callbacks.onSeekTo(previewPosition.coerceIn(0L, duration))
                isScrubbing = false
                onScrubbingChanged(false)
            },
            enabled = !state.isLive,
        )
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(if (state.isLive) "LIVE" else formatPlayerTime(shownPosition), style = MaterialTheme.typography.labelSmall)
        Text(
            if (state.sleepTimerRemainingMillis != null) {
                "Sleep ${formatPlayerTime(state.sleepTimerRemainingMillis)}"
            } else if (state.isLive) {
                "\u2212LIVE"
            } else {
                formatPlayerTime(duration)
            },
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun TrackSelector(
    label: String,
    options: List<PlayerTrackOption>,
    selectedId: String?,
    allowOff: Boolean = false,
    onSelected: (String?) -> Unit,
    onExpandedChanged: (Boolean) -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { onExpandedChanged(expanded) }
    Box {
        TextButton(
            onClick = { expanded = true },
            enabled = options.isNotEmpty() || allowOff,
            modifier = Modifier.heightIn(min = 48.dp).playerFocusRing()
                .semantics { contentDescription = "$label track selection" },
        ) {
            val selected = options.firstOrNull { it.id == selectedId }?.label
            Text(selected ?: label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (allowOff) {
                DropdownMenuItem(
                    text = { Text("Off") },
                    onClick = {
                        onSelected(null)
                        expanded = false
                    },
                )
            }
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        onSelected(option.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun PlaybackSpeedSelector(
    speed: Float,
    onSelected: (Float) -> Unit,
    onExpandedChanged: (Boolean) -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { onExpandedChanged(expanded) }
    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.heightIn(min = 48.dp).playerFocusRing()
                .semantics { contentDescription = "Playback speed, ${speed} times" },
        ) { Text("${speed}×") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PLAYBACK_SPEEDS.forEach { candidate ->
                DropdownMenuItem(
                    text = { Text("${candidate}×") },
                    onClick = {
                        onSelected(candidate)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun SleepTimerSelector(
    remainingMillis: Long?,
    onSelected: (Long?) -> Unit,
    onExpandedChanged: (Boolean) -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { onExpandedChanged(expanded) }
    Box {
        TextButton(onClick = { expanded = true }, modifier = Modifier.heightIn(min = 48.dp).playerFocusRing()) {
            Text(remainingMillis?.let { "Sleep ${formatPlayerTime(it)}" } ?: "Sleep timer")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Off") },
                onClick = {
                    onSelected(null)
                    expanded = false
                },
            )
            SLEEP_TIMER_CHOICES.forEach { (label, duration) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        onSelected(duration)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun PlayerStatusChip(
    text: String,
    glassDensity: Float,
    isEInk: Boolean,
    averageFrameTimeMillis: Float,
    modifier: Modifier = Modifier,
) {
    PlayerGlassPanel(
        modifier = modifier,
        shape = CircleShape,
        glassDensity = glassDensity,
        isEInk = isEInk,
        averageFrameTimeMillis = averageFrameTimeMillis,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlayerButton(
    label: String,
    onClick: () -> Unit,
    emphasized: Boolean = false,
    accessibilityLabel: String = label,
) {
    var focused by remember { mutableStateOf(false) }
    val pointerInteractions = remember { MutableInteractionSource() }
    val hovered by pointerInteractions.collectIsHoveredAsState()
    TextButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(pointerInteractions)
            .then(if (focused || hovered) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        Text(
            text = label,
            color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun Modifier.playerFocusRing(shape: Shape = RoundedCornerShape(12.dp)): Modifier {
    var focused by remember { mutableStateOf(false) }
    val pointerInteractions = remember { MutableInteractionSource() }
    val hovered by pointerInteractions.collectIsHoveredAsState()
    return onFocusChanged { focused = it.isFocused }
        .hoverable(pointerInteractions)
        .then(if (focused || hovered) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
}

@Composable
private fun PlayerGlassPanel(
    modifier: Modifier,
    shape: Shape,
    glassDensity: Float,
    isEInk: Boolean,
    averageFrameTimeMillis: Float,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.folioLiquidGlass(glassDensity, isEInk, averageFrameTimeMillis, shape),
        shape = shape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isEInk) 1f else 0.84f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f)),
        tonalElevation = if (isEInk) 0.dp else 2.dp,
        content = { Box(contentAlignment = Alignment.Center, content = { content() }) },
    )
}

private fun formatPlayerTime(millis: Long): String {
    val seconds = millis.coerceAtLeast(0L) / 1_000L
    val hours = seconds / 3_600L
    val minutes = seconds / 60L % 60L
    val remainingSeconds = seconds % 60L
    return if (hours > 0L) {
        "$hours:${minutes.toString().padStart(2, '0')}:${remainingSeconds.toString().padStart(2, '0')}"
    } else {
        "${seconds / 60L}:${remainingSeconds.toString().padStart(2, '0')}"
    }
}

private const val DOUBLE_TAP_SEEK_MILLIS = 10_000L
private const val CONTROLS_HIDE_DELAY_MILLIS = 5_000L
private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private val SLEEP_TIMER_CHOICES = listOf(
    "15 minutes" to 15 * 60_000L,
    "30 minutes" to 30 * 60_000L,
    "45 minutes" to 45 * 60_000L,
    "60 minutes" to 60 * 60_000L,
)
