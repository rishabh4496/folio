package com.folio.feature.player.shader

import com.folio.core.hardware.EffectiveEnhancementProfile
import com.folio.core.hardware.HardwareTier
import com.folio.core.hardware.ThermalCondition
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Anime4KEffectPolicyTest {
    @Test
    fun classifiesResolutionBoundaries() {
        assertEquals(Anime4KResolutionClass.INVALID, Anime4KEffectPolicy.classifyResolution(0, 1080))
        assertEquals(Anime4KResolutionClass.SD_OR_LOWER, Anime4KEffectPolicy.classifyResolution(854, 480))
        assertEquals(Anime4KResolutionClass.HD, Anime4KEffectPolicy.classifyResolution(1280, 720))
        assertEquals(Anime4KResolutionClass.FULL_HD, Anime4KEffectPolicy.classifyResolution(1920, 1080))
        assertEquals(Anime4KResolutionClass.UHD, Anime4KEffectPolicy.classifyResolution(3840, 2160))
    }

    @Test
    fun autoHardwareUsesEffectiveTierAndResolution() {
        assertEquals(
            Anime4KPreset.FAST_SHARPEN,
            resolve(
                Anime4KPreset.AUTO_HARDWARE,
                1920,
                1080,
                profile(HardwareTier.TIER_1_ENTRY),
                displayWidth = 2560,
                displayHeight = 1440,
            ).effectivePreset,
        )
        assertEquals(
            Anime4KPreset.MODE_C,
            resolve(
                Anime4KPreset.AUTO_HARDWARE,
                1280,
                720,
                profile(HardwareTier.TIER_3_FLAGSHIP),
                displayWidth = 1920,
                displayHeight = 1080,
            ).effectivePreset,
        )
        assertEquals(
            Anime4KPreset.FAST_SHARPEN,
            resolve(
                Anime4KPreset.AUTO_HARDWARE,
                3840,
                2160,
                profile(HardwareTier.TIER_3_FLAGSHIP),
                displayWidth = 7680,
                displayHeight = 4320,
            ).effectivePreset,
        )
    }

    @Test
    fun resolutionAndHdrCapHeavyModesWithoutDiscardingHdrPrecision() {
        val fullHd = resolve(Anime4KPreset.MODE_A_PLUS, 1920, 1080, profile(HardwareTier.TIER_3_FLAGSHIP))
        assertEquals(Anime4KPreset.MODE_A, fullHd.effectivePreset)
        assertTrue(Anime4KDowngradeReason.RESOLUTION_LIMIT in fullHd.downgradeReasons)

        val hdr = resolve(
            Anime4KPreset.MODE_A_PLUS,
            1280,
            720,
            profile(HardwareTier.TIER_3_FLAGSHIP),
            useHdr = true,
        )
        assertTrue(hdr.isNoOp)
        assertTrue(hdr.useHighPrecisionColorComponents)
        assertTrue(Anime4KDowngradeReason.HDR_LIMIT in hdr.downgradeReasons)
    }

    @Test
    fun autoHardwareBypassesWhenSourceMatchesOrExceedsDisplayResolution() {
        val displayWidth = 1920
        val displayHeight = 1080
        val atDisplayResolution = resolve(
            Anime4KPreset.AUTO_HARDWARE,
            displayWidth,
            displayHeight,
            profile(HardwareTier.TIER_3_FLAGSHIP),
            displayWidth = displayWidth,
            displayHeight = displayHeight,
        )
        val aboveDisplayResolution = resolve(
            Anime4KPreset.AUTO_HARDWARE,
            2560,
            1440,
            profile(HardwareTier.TIER_3_FLAGSHIP),
            displayWidth = displayWidth,
            displayHeight = displayHeight,
        )
        val belowDisplayResolution = resolve(
            Anime4KPreset.AUTO_HARDWARE,
            1280,
            720,
            profile(HardwareTier.TIER_3_FLAGSHIP),
            displayWidth = displayWidth,
            displayHeight = displayHeight,
        )

        assertTrue(atDisplayResolution.isNoOp)
        assertTrue(Anime4KDowngradeReason.SOURCE_AT_OR_ABOVE_DISPLAY in atDisplayResolution.downgradeReasons)
        assertTrue(aboveDisplayResolution.isNoOp)
        assertEquals(Anime4KPreset.MODE_C, belowDisplayResolution.effectivePreset)
    }

    @Test
    fun thermalBatteryAndGovernorDisableSignalsDownshiftSafely() {
        val moderate = resolve(
            Anime4KPreset.MODE_A_PLUS,
            1280,
            720,
            profile(HardwareTier.TIER_3_FLAGSHIP, thermalCondition = ThermalCondition.MODERATE),
        )
        assertEquals(Anime4KPreset.MODE_A, moderate.effectivePreset)

        val lowBattery = resolve(
            Anime4KPreset.MODE_C,
            1280,
            720,
            profile(HardwareTier.TIER_3_FLAGSHIP, batteryPercent = 15),
        )
        assertTrue(lowBattery.isNoOp)
        assertTrue(Anime4KDowngradeReason.BATTERY_LIMIT in lowBattery.downgradeReasons)

        val disabled = resolve(
            Anime4KPreset.MODE_A,
            640,
            480,
            profile(HardwareTier.TIER_3_FLAGSHIP, gpuEnhancementEnabled = false),
        )
        assertTrue(disabled.isNoOp)
        assertTrue(Anime4KDowngradeReason.GPU_ENHANCEMENT_DISABLED in disabled.downgradeReasons)
    }

    @Test
    fun es2FallbackUsesFastPresetAndInvalidSizesDisableTheEffect() {
        val fallback = resolve(
            Anime4KPreset.MODE_B,
            1280,
            720,
            profile(HardwareTier.TIER_3_FLAGSHIP),
            glesMajorVersion = 2,
        )
        assertEquals(Anime4KPreset.FAST_SHARPEN, fallback.effectivePreset)
        assertTrue(Anime4KDowngradeReason.GLSL_ES2_FALLBACK in fallback.downgradeReasons)

        val invalid = resolve(Anime4KPreset.MODE_A, 0, 0, profile(HardwareTier.TIER_3_FLAGSHIP))
        assertTrue(invalid.isNoOp)
        assertTrue(Anime4KDowngradeReason.INVALID_RESOLUTION in invalid.downgradeReasons)
    }

    @Test
    fun ncnnGovernorFlagDoesNotDisableIndependentGlShader() {
        val decision = resolve(
            Anime4KPreset.FAST_SHARPEN,
            640,
            480,
            profile(HardwareTier.TIER_3_FLAGSHIP, ncnnEnabled = false),
        )

        assertEquals(Anime4KPreset.FAST_SHARPEN, decision.effectivePreset)
    }

    @Test
    fun batteryThresholdsAreTwentyAndFiftyPercent() {
        val critical = resolve(
            Anime4KPreset.MODE_A_PLUS,
            640,
            480,
            profile(HardwareTier.TIER_3_FLAGSHIP, batteryPercent = 19),
        )
        val atTwenty = resolve(
            Anime4KPreset.MODE_A_PLUS,
            640,
            480,
            profile(HardwareTier.TIER_3_FLAGSHIP, batteryPercent = 20),
        )
        val atFifty = resolve(
            Anime4KPreset.MODE_A_PLUS,
            640,
            480,
            profile(HardwareTier.TIER_3_FLAGSHIP, batteryPercent = 50),
        )
        val aboveFifty = resolve(
            Anime4KPreset.MODE_A_PLUS,
            640,
            480,
            profile(HardwareTier.TIER_3_FLAGSHIP, batteryPercent = 51),
        )

        assertTrue(critical.isNoOp)
        assertEquals(Anime4KPreset.FAST_SHARPEN, atTwenty.effectivePreset)
        assertEquals(Anime4KPreset.FAST_SHARPEN, atFifty.effectivePreset)
        assertEquals(Anime4KPreset.MODE_A_PLUS, aboveFifty.effectivePreset)
    }

    @Test
    fun governorFlowRecomputesLatestEffectDecision() = runBlocking {
        val profileFlow = MutableStateFlow(profile(HardwareTier.TIER_3_FLAGSHIP, batteryPercent = 90))
        val decisions = async(start = CoroutineStart.UNDISPATCHED) {
            profileFlow.anime4kDecisions(
                requestedPreset = Anime4KPreset.MODE_A_PLUS,
                sourceWidth = 640,
                sourceHeight = 480,
                displayWidth = 1920,
                displayHeight = 1080,
                useHdr = false,
            ).take(2).toList()
        }

        profileFlow.value = profileFlow.value.copy(batteryPercent = 10)
        val emittedDecisions = decisions.await()

        assertEquals(Anime4KPreset.MODE_A_PLUS, emittedDecisions[0].effectivePreset)
        assertTrue(emittedDecisions[1].isNoOp)
    }

    @Test
    fun disabledPoliciesAllowTheCallerToOmitMedia3Effect() {
        val profile = profile(HardwareTier.TIER_3_FLAGSHIP)

        assertNull(
            Anime4KGlEffect.createIfEnabled(
                preset = Anime4KPreset.MODE_A_PLUS,
                hardwareProfile = profile,
                sourceWidth = 1280,
                sourceHeight = 720,
                displayWidth = 1920,
                displayHeight = 1080,
                useHdr = true,
            ),
        )
        assertNull(
            Anime4KGlEffect.createIfEnabled(
                preset = Anime4KPreset.AUTO_HARDWARE,
                hardwareProfile = profile,
                sourceWidth = 1920,
                sourceHeight = 1080,
                displayWidth = 1920,
                displayHeight = 1080,
                useHdr = false,
            ),
        )
    }

    @Test
    fun shaderUsesGlslEs300WithSafeBoundarySamplingAndAllPresetModes() {
        assertTrue(ANIME4K_FRAGMENT_SHADER_ES_300.contains("#version 300 es"))
        assertTrue(ANIME4K_FRAGMENT_SHADER_ES_300.contains("safeUv"))
        assertTrue(ANIME4K_FRAGMENT_SHADER_ES_300.contains("uIsHdr"))
        assertTrue(ANIME4K_FRAGMENT_SHADER_ES_300.contains("uMode >= 3"))
        assertEquals(5, Anime4KPreset.MODE_A_PLUS.shaderMode)
        assertEquals(4, Anime4KPreset.MODE_C.shaderMode)
    }

    private fun resolve(
        preset: Anime4KPreset,
        width: Int,
        height: Int,
        profile: EffectiveEnhancementProfile,
        useHdr: Boolean = false,
        glesMajorVersion: Int = 3,
        displayWidth: Int = 1920,
        displayHeight: Int = 1080,
    ) = Anime4KEffectPolicy.resolve(
        requestedPreset = preset,
        width = width,
        height = height,
        useHdr = useHdr,
        hardwareProfile = profile,
        displayWidth = displayWidth,
        displayHeight = displayHeight,
        glesMajorVersion = glesMajorVersion,
    )

    private fun profile(
        tier: HardwareTier,
        gpuEnhancementEnabled: Boolean = true,
        ncnnEnabled: Boolean = true,
        thermalCondition: ThermalCondition = ThermalCondition.NONE,
        batteryPercent: Int? = 90,
        powerSaveMode: Boolean = false,
    ) = EffectiveEnhancementProfile(
        hardwareTier = tier,
        effectiveTier = tier,
        gpuEnhancementEnabled = gpuEnhancementEnabled,
        ncnnEnabled = ncnnEnabled,
        thermalCondition = thermalCondition,
        batteryPercent = batteryPercent,
        powerSaveMode = powerSaveMode,
        userOverrideActive = false,
    )
}
