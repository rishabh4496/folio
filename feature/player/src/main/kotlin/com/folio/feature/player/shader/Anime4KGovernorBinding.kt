package com.folio.feature.player.shader

import androidx.media3.common.util.UnstableApi
import com.folio.core.hardware.EffectiveEnhancementProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Emits a fresh shader decision whenever the thermal/battery governor publishes a new profile. */
fun StateFlow<EffectiveEnhancementProfile>.anime4kDecisions(
    requestedPreset: Anime4KPreset,
    sourceWidth: Int,
    sourceHeight: Int,
    displayWidth: Int,
    displayHeight: Int,
    useHdr: Boolean,
    glesMajorVersion: Int = 3,
): Flow<Anime4KEffectDecision> = map { profile ->
    Anime4KEffectPolicy.resolve(
        requestedPreset = requestedPreset,
        width = sourceWidth,
        height = sourceHeight,
        useHdr = useHdr,
        hardwareProfile = profile,
        displayWidth = displayWidth,
        displayHeight = displayHeight,
        glesMajorVersion = glesMajorVersion,
    )
}.distinctUntilChanged()

/** Emits a rebuilt Media3 effect, or null when the latest profile should bypass it. */
@androidx.annotation.OptIn(UnstableApi::class)
fun StateFlow<EffectiveEnhancementProfile>.anime4kEffects(
    requestedPreset: Anime4KPreset,
    sourceWidth: Int,
    sourceHeight: Int,
    displayWidth: Int,
    displayHeight: Int,
    useHdr: Boolean,
): Flow<Anime4KGlEffect?> = map { profile ->
    Anime4KGlEffect.createIfEnabled(
        preset = requestedPreset,
        hardwareProfile = profile,
        sourceWidth = sourceWidth,
        sourceHeight = sourceHeight,
        displayWidth = displayWidth,
        displayHeight = displayHeight,
        useHdr = useHdr,
    )
}.distinctUntilChanged()

/** Rebuilds an effect with the latest collected profile; call when the governor emits an update. */
@androidx.annotation.OptIn(UnstableApi::class)
fun Anime4KGlEffect.withHardwareProfile(profile: EffectiveEnhancementProfile): Anime4KGlEffect =
    Anime4KGlEffect(preset, profile, displayWidth, displayHeight)
