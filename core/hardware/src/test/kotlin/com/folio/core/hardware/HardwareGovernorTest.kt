package com.folio.core.hardware

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareGovernorTest {
    @Test
    fun classifierKeepsApi32AndLessThanSixGibAtEntryTier() {
        assertEquals(
            HardwareTier.TIER_1_ENTRY,
            classifyHardwareTier(
                HardwareTierInput(
                    totalRamBytes = 12L * GIB,
                    gpuRenderer = "Adreno 740",
                    vulkanApiVersion = VulkanApiVersion(1, 2, 0, 0),
                    sdkInt = 32,
                ),
            ),
        )
        assertEquals(
            HardwareTier.TIER_1_ENTRY,
            classifyHardwareTier(
                HardwareTierInput(
                    totalRamBytes = 6L * GIB - 1,
                    gpuRenderer = "Mali-G715",
                    vulkanApiVersion = VulkanApiVersion(1, 2, 0, 0),
                    sdkInt = 35,
                ),
            ),
        )
    }

    @Test
    fun classifierRequiresNamedGpuAndVulkanForFlagshipAndMidGpuForMidrange() {
        val flagshipGpus = listOf(
            "Qualcomm" to "Adreno (TM) 740",
            "Qualcomm" to "Adreno 830",
            "ARM" to "Mali-G715",
            "ARM" to "Mali-G720",
            "ARM" to "Immortalis-G720",
            "ARM" to "Mali-G2xx",
            "Samsung" to "Xclipse 940",
        )
        val flagshipTiers = flagshipGpus.map { (vendor, renderer) ->
            classifyHardwareTier(
                HardwareTierInput(
                    totalRamBytes = 8L * GIB,
                    gpuVendor = vendor,
                    gpuRenderer = renderer,
                    vulkanSupported = true,
                    vulkanApiVersion = VulkanApiVersion(1, 1, 0, 0),
                    sdkInt = 35,
                ),
            )
        }
        val missingVulkan = classifyHardwareTier(
            HardwareTierInput(
                totalRamBytes = 12L * GIB,
                gpuRenderer = "Immortalis-G720",
                sdkInt = 35,
            ),
        )
        val unreportedVulkanFeature = classifyHardwareTier(
            HardwareTierInput(
                totalRamBytes = 8L * GIB,
                gpuRenderer = "Adreno 740",
                vulkanApiVersion = VulkanApiVersion(1, 1, 0, 0),
                sdkInt = 35,
            ),
        )
        val midrangeGpus = listOf("Adreno 650", "Mali-G610", "Xclipse 850")
        val midrangeTiers = midrangeGpus.map { renderer ->
            classifyHardwareTier(
                HardwareTierInput(
                    totalRamBytes = 6L * GIB,
                    gpuRenderer = renderer,
                    sdkInt = 33,
                ),
            )
        }

        assertTrue(flagshipTiers.all { it == HardwareTier.TIER_3_FLAGSHIP })
        assertEquals(HardwareTier.TIER_1_ENTRY, missingVulkan)
        assertEquals(HardwareTier.TIER_1_ENTRY, unreportedVulkanFeature)
        assertTrue(midrangeTiers.all { it == HardwareTier.TIER_2_MIDRANGE })
        assertEquals(
            HardwareTier.TIER_1_ENTRY,
            classifyHardwareTier(
                HardwareTierInput(
                    totalRamBytes = 16L * GIB,
                    gpuVendor = "Qualcomm",
                    gpuRenderer = "Adreno 930",
                    vulkanApiVersion = VulkanApiVersion(1, 2, 0, 0),
                    sdkInt = 35,
                ),
            ),
        )
        assertEquals(
            HardwareTier.TIER_1_ENTRY,
            classifyHardwareTier(
                HardwareTierInput(
                    totalRamBytes = 16L * GIB,
                    gpuVendor = "Imagination Technologies",
                    gpuRenderer = "PowerVR Rogue GE8320",
                    vulkanSupported = true,
                    vulkanApiVersion = VulkanApiVersion(1, 2, 0, 0),
                    sdkInt = 35,
                ),
            ),
        )
    }

    @Test
    fun deviceProfileExposesTotalAndAvailableRam() {
        val profile = createDeviceHardwareProfile(
            DeviceHardwareReadings(
                gpuVendor = "Qualcomm",
                gpuRenderer = "Adreno (TM) 740",
                vulkanSupported = true,
                vulkanApiVersion = VulkanApiVersion(1, 1, 0, 0),
                totalRamBytes = 8L * GIB,
                availableRamBytes = 2L * GIB,
                display = DisplayHardwareProfile(2_400, 1_080, setOf(1, 2)),
                sdkInt = 35,
            ),
        )

        assertEquals(8L * GIB, profile.totalRamBytes)
        assertEquals(2L * GIB, profile.availableRamBytes)
        assertEquals(HardwareTier.TIER_3_FLAGSHIP, profile.tier)
    }

    @Test
    fun moderateThermalOrPowerSaveDownshiftsExactlyOneTier() {
        val preferences = EnhancementPreferences(HardwareTier.TIER_3_FLAGSHIP)

        val moderate = calculateEffectiveEnhancementProfile(
            preferences,
            GovernorInputs(thermalCondition = ThermalCondition.MODERATE),
        )
        val powerSave = calculateEffectiveEnhancementProfile(
            preferences,
            GovernorInputs(powerSaveMode = true),
        )

        assertEquals(HardwareTier.TIER_2_MIDRANGE, moderate.effectiveTier)
        assertEquals(HardwareTier.TIER_2_MIDRANGE, powerSave.effectiveTier)
        assertTrue(moderate.gpuEnhancementEnabled)
        assertTrue(moderate.ncnnEnabled)
    }

    @Test
    fun severeThermalAndBatteryBelowTwentyDisableHeavyWorkUnlessOverridden() {
        val preferences = EnhancementPreferences(HardwareTier.TIER_2_MIDRANGE)
        val severe = calculateEffectiveEnhancementProfile(
            preferences,
            GovernorInputs(thermalCondition = ThermalCondition.SEVERE, batteryPercent = 55),
        )
        val lowBattery = calculateEffectiveEnhancementProfile(
            preferences,
            GovernorInputs(batteryPercent = 19),
        )
        val thresholdBattery = calculateEffectiveEnhancementProfile(
            preferences,
            GovernorInputs(batteryPercent = 20),
        )
        val overridden = calculateEffectiveEnhancementProfile(
            preferences.copy(overrideThermalBatteryLimits = true),
            GovernorInputs(thermalCondition = ThermalCondition.SEVERE, batteryPercent = 10),
        )

        assertFalse(severe.gpuEnhancementEnabled)
        assertFalse(severe.ncnnEnabled)
        assertFalse(lowBattery.gpuEnhancementEnabled)
        assertFalse(lowBattery.ncnnEnabled)
        assertTrue(thresholdBattery.gpuEnhancementEnabled)
        assertTrue(thresholdBattery.ncnnEnabled)
        assertTrue(overridden.gpuEnhancementEnabled)
        assertTrue(overridden.ncnnEnabled)
        assertTrue(overridden.userOverrideActive)
        assertEquals(HardwareTier.TIER_1_ENTRY, overridden.effectiveTier)
    }

    @Test
    fun governorPublishesReadOnlyProfilesFromInjectedSignals() {
        val source = FakeSignalsSource(GovernorInputs())
        val governor = ThermalAndBatteryGovernor(
            EnhancementPreferences(HardwareTier.TIER_3_FLAGSHIP),
            source,
        )
        try {
            assertEquals(HardwareTier.TIER_3_FLAGSHIP, governor.profile.value.effectiveTier)
            source.emit(GovernorInputs(thermalCondition = ThermalCondition.MODERATE))
            assertEquals(HardwareTier.TIER_2_MIDRANGE, governor.profile.value.effectiveTier)
            governor.updatePreferences(EnhancementPreferences(HardwareTier.TIER_2_MIDRANGE))
            assertEquals(HardwareTier.TIER_1_ENTRY, governor.profile.value.effectiveTier)
        } finally {
            governor.close()
        }
        assertTrue(source.wasClosed)
    }

    private class FakeSignalsSource(initial: GovernorInputs) : GovernorSignalsSource {
        private var inputs = initial
        private var callback: ((GovernorInputs) -> Unit)? = null
        var wasClosed = false
            private set

        override fun currentInputs(): GovernorInputs = inputs

        override fun observe(onInputsChanged: (GovernorInputs) -> Unit): AutoCloseable {
            callback = onInputsChanged
            return AutoCloseable {
                wasClosed = true
                callback = null
            }
        }

        fun emit(next: GovernorInputs) {
            inputs = next
            callback?.invoke(next)
        }
    }
}

private const val GIB = 1024L * 1024L * 1024L
