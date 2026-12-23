package com.folio.feature.player.shader

import com.folio.core.hardware.EffectiveEnhancementProfile
import com.folio.core.hardware.HardwareTier
import com.folio.core.hardware.ThermalCondition

enum class Anime4KPreset {
    OFF,
    AUTO_HARDWARE,
    FAST_SHARPEN,
    MODE_A,
    MODE_B,
    MODE_C,
    MODE_A_PLUS,
}

enum class Anime4KResolutionClass {
    INVALID,
    SD_OR_LOWER,
    HD,
    FULL_HD,
    UHD,
}

enum class Anime4KDowngradeReason {
    NONE,
    INVALID_RESOLUTION,
    GPU_ENHANCEMENT_DISABLED,
    THERMAL_LIMIT,
    BATTERY_LIMIT,
    POWER_SAVE,
    HDR_LIMIT,
    SOURCE_AT_OR_ABOVE_DISPLAY,
    RESOLUTION_LIMIT,
    HARDWARE_TIER_LIMIT,
    GLSL_ES2_FALLBACK,
}

data class Anime4KEffectDecision(
    val requestedPreset: Anime4KPreset,
    val effectivePreset: Anime4KPreset,
    val resolutionClass: Anime4KResolutionClass,
    val useHdr: Boolean,
    val glesMajorVersion: Int,
    val strength: Float,
    val downgradeReasons: Set<Anime4KDowngradeReason>,
) {
    val isNoOp: Boolean get() = effectivePreset == Anime4KPreset.OFF
    val useHighPrecisionColorComponents: Boolean get() = useHdr
    val shaderMode: Int get() = effectivePreset.shaderMode
}

/** Pure policy for selecting bounded shader work from source size, HDR, and the hardware governor. */
object Anime4KEffectPolicy {
    fun classifyResolution(width: Int, height: Int): Anime4KResolutionClass {
        if (width <= 0 || height <= 0) return Anime4KResolutionClass.INVALID
        val pixels = width.toLong() * height.toLong()
        return when {
            pixels >= UHD_PIXEL_THRESHOLD -> Anime4KResolutionClass.UHD
            pixels >= FULL_HD_PIXEL_THRESHOLD -> Anime4KResolutionClass.FULL_HD
            pixels >= HD_PIXEL_THRESHOLD -> Anime4KResolutionClass.HD
            else -> Anime4KResolutionClass.SD_OR_LOWER
        }
    }

    fun resolve(
        requestedPreset: Anime4KPreset,
        width: Int,
        height: Int,
        useHdr: Boolean,
        hardwareProfile: EffectiveEnhancementProfile,
        displayWidth: Int,
        displayHeight: Int,
        glesMajorVersion: Int = 3,
    ): Anime4KEffectDecision {
        val resolutionClass = classifyResolution(width, height)
        val reasons = linkedSetOf<Anime4KDowngradeReason>()
        if (resolutionClass == Anime4KResolutionClass.INVALID) {
            reasons += Anime4KDowngradeReason.INVALID_RESOLUTION
            return decision(requestedPreset, Anime4KPreset.OFF, resolutionClass, useHdr, glesMajorVersion, reasons)
        }
        if (requestedPreset == Anime4KPreset.OFF) {
            return decision(requestedPreset, Anime4KPreset.OFF, resolutionClass, useHdr, glesMajorVersion, reasons)
        }
        if (useHdr) {
            reasons += Anime4KDowngradeReason.HDR_LIMIT
            return decision(requestedPreset, Anime4KPreset.OFF, resolutionClass, useHdr, glesMajorVersion, reasons)
        }
        if (requestedPreset == Anime4KPreset.AUTO_HARDWARE &&
            sourceAtOrAboveDisplay(width, height, displayWidth, displayHeight)
        ) {
            reasons += Anime4KDowngradeReason.SOURCE_AT_OR_ABOVE_DISPLAY
            return decision(requestedPreset, Anime4KPreset.OFF, resolutionClass, useHdr, glesMajorVersion, reasons)
        }
        if (!hardwareProfile.gpuEnhancementEnabled) {
            reasons += Anime4KDowngradeReason.GPU_ENHANCEMENT_DISABLED
            return decision(requestedPreset, Anime4KPreset.OFF, resolutionClass, useHdr, glesMajorVersion, reasons)
        }
        val batteryPercent = hardwareProfile.batteryPercent?.coerceIn(0, 100)
        if (batteryPercent != null && batteryPercent < CRITICAL_BATTERY_PERCENT) {
            reasons += Anime4KDowngradeReason.BATTERY_LIMIT
            return decision(requestedPreset, Anime4KPreset.OFF, resolutionClass, useHdr, glesMajorVersion, reasons)
        }

        val effectivePreset = if (requestedPreset == Anime4KPreset.AUTO_HARDWARE) {
            autoPreset(resolutionClass, hardwareProfile.effectiveTier)
        } else {
            requestedPreset
        }
        var maxPreset = hardwareTierCeiling(hardwareProfile.effectiveTier)
        if (maxPreset.rank < effectivePreset.rank) reasons += Anime4KDowngradeReason.HARDWARE_TIER_LIMIT

        val resolutionCeiling = when (resolutionClass) {
            Anime4KResolutionClass.INVALID -> Anime4KPreset.OFF
            Anime4KResolutionClass.SD_OR_LOWER -> Anime4KPreset.MODE_A_PLUS
            Anime4KResolutionClass.HD -> Anime4KPreset.MODE_C
            Anime4KResolutionClass.FULL_HD -> Anime4KPreset.MODE_A
            Anime4KResolutionClass.UHD -> Anime4KPreset.FAST_SHARPEN
        }
        if (resolutionCeiling.rank < effectivePreset.rank) reasons += Anime4KDowngradeReason.RESOLUTION_LIMIT
        maxPreset = minPreset(maxPreset, resolutionCeiling)

        when (hardwareProfile.thermalCondition) {
            ThermalCondition.SHUTDOWN -> {
                reasons += Anime4KDowngradeReason.THERMAL_LIMIT
                maxPreset = Anime4KPreset.OFF
            }
            ThermalCondition.SEVERE, ThermalCondition.CRITICAL, ThermalCondition.EMERGENCY -> {
                reasons += Anime4KDowngradeReason.THERMAL_LIMIT
                maxPreset = minPreset(maxPreset, Anime4KPreset.FAST_SHARPEN)
            }
            ThermalCondition.MODERATE -> {
                reasons += Anime4KDowngradeReason.THERMAL_LIMIT
                maxPreset = minPreset(maxPreset, Anime4KPreset.MODE_A)
            }
            ThermalCondition.NONE, ThermalCondition.LIGHT -> Unit
        }

        if (hardwareProfile.powerSaveMode) {
            reasons += Anime4KDowngradeReason.POWER_SAVE
            maxPreset = minPreset(maxPreset, Anime4KPreset.FAST_SHARPEN)
        }
        if (batteryPercent != null && batteryPercent <= REDUCED_BATTERY_PERCENT) {
            reasons += Anime4KDowngradeReason.BATTERY_LIMIT
            maxPreset = minPreset(maxPreset, Anime4KPreset.FAST_SHARPEN)
        }

        if (glesMajorVersion < 3) {
            reasons += Anime4KDowngradeReason.GLSL_ES2_FALLBACK
            maxPreset = minPreset(maxPreset, Anime4KPreset.FAST_SHARPEN)
        }

        val selected = minPreset(effectivePreset, maxPreset)
        val strength = when (selected) {
            Anime4KPreset.OFF -> 0f
            Anime4KPreset.AUTO_HARDWARE -> 0f
            Anime4KPreset.FAST_SHARPEN -> 0.22f
            Anime4KPreset.MODE_A -> 0.34f
            Anime4KPreset.MODE_B -> 0.46f
            Anime4KPreset.MODE_C -> 0.43f
            Anime4KPreset.MODE_A_PLUS -> 0.52f
        }
        return decision(requestedPreset, selected, resolutionClass, useHdr, glesMajorVersion, reasons, strength)
    }

    private fun autoPreset(
        resolutionClass: Anime4KResolutionClass,
        hardwareTier: HardwareTier,
    ): Anime4KPreset = when (hardwareTier) {
        HardwareTier.TIER_1_ENTRY -> Anime4KPreset.FAST_SHARPEN
        HardwareTier.TIER_2_MIDRANGE -> if (resolutionClass == Anime4KResolutionClass.SD_OR_LOWER) {
            Anime4KPreset.MODE_A
        } else {
            Anime4KPreset.FAST_SHARPEN
        }
        HardwareTier.TIER_3_FLAGSHIP -> when (resolutionClass) {
            Anime4KResolutionClass.SD_OR_LOWER -> Anime4KPreset.MODE_A_PLUS
            Anime4KResolutionClass.HD -> Anime4KPreset.MODE_C
            Anime4KResolutionClass.FULL_HD -> Anime4KPreset.MODE_A
            Anime4KResolutionClass.UHD -> Anime4KPreset.FAST_SHARPEN
            Anime4KResolutionClass.INVALID -> Anime4KPreset.OFF
        }
    }

    private fun sourceAtOrAboveDisplay(
        sourceWidth: Int,
        sourceHeight: Int,
        displayWidth: Int,
        displayHeight: Int,
    ): Boolean {
        if (displayWidth <= 0 || displayHeight <= 0) return false
        val sourcePixels = sourceWidth.toLong() * sourceHeight.toLong()
        val displayPixels = displayWidth.toLong() * displayHeight.toLong()
        return sourcePixels >= displayPixels
    }

    private fun hardwareTierCeiling(hardwareTier: HardwareTier): Anime4KPreset = when (hardwareTier) {
        HardwareTier.TIER_1_ENTRY -> Anime4KPreset.FAST_SHARPEN
        HardwareTier.TIER_2_MIDRANGE -> Anime4KPreset.MODE_A
        HardwareTier.TIER_3_FLAGSHIP -> Anime4KPreset.MODE_A_PLUS
    }

    private fun minPreset(first: Anime4KPreset, second: Anime4KPreset): Anime4KPreset =
        if (first.rank <= second.rank) first else second

    private fun decision(
        requestedPreset: Anime4KPreset,
        effectivePreset: Anime4KPreset,
        resolutionClass: Anime4KResolutionClass,
        useHdr: Boolean,
        glesMajorVersion: Int,
        reasons: Set<Anime4KDowngradeReason>,
        strength: Float = 0f,
    ) = Anime4KEffectDecision(
        requestedPreset = requestedPreset,
        effectivePreset = effectivePreset,
        resolutionClass = resolutionClass,
        useHdr = useHdr,
        glesMajorVersion = glesMajorVersion.coerceAtLeast(0),
        strength = strength,
        downgradeReasons = reasons.ifEmpty { setOf(Anime4KDowngradeReason.NONE) },
    )

    private const val HD_PIXEL_THRESHOLD = 1280L * 720L
    private const val FULL_HD_PIXEL_THRESHOLD = 1920L * 1080L
    private const val UHD_PIXEL_THRESHOLD = 3840L * 2160L
    private const val CRITICAL_BATTERY_PERCENT = 20
    private const val REDUCED_BATTERY_PERCENT = 50
}

private val Anime4KPreset.rank: Int
    get() = when (this) {
        Anime4KPreset.OFF -> 0
        Anime4KPreset.AUTO_HARDWARE -> 0
        Anime4KPreset.FAST_SHARPEN -> 1
        Anime4KPreset.MODE_A -> 2
        Anime4KPreset.MODE_B, Anime4KPreset.MODE_C -> 3
        Anime4KPreset.MODE_A_PLUS -> 4
    }

internal val Anime4KPreset.shaderMode: Int
    get() = when (this) {
        Anime4KPreset.OFF, Anime4KPreset.AUTO_HARDWARE -> 0
        Anime4KPreset.FAST_SHARPEN -> 1
        Anime4KPreset.MODE_A -> 2
        Anime4KPreset.MODE_B -> 3
        Anime4KPreset.MODE_C -> 4
        Anime4KPreset.MODE_A_PLUS -> 5
    }
