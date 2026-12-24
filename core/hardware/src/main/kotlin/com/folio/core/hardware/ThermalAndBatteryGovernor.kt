package com.folio.core.hardware

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.util.concurrent.Executor
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThermalCondition {
    NONE,
    LIGHT,
    MODERATE,
    SEVERE,
    CRITICAL,
    EMERGENCY,
    SHUTDOWN,
}

data class GovernorInputs(
    val thermalCondition: ThermalCondition = ThermalCondition.NONE,
    val batteryPercent: Int? = null,
    val powerSaveMode: Boolean = false,
)

data class EnhancementPreferences(
    val hardwareTier: HardwareTier,
    val gpuEnhancementEnabled: Boolean = true,
    val ncnnEnabled: Boolean = true,
    val overrideThermalBatteryLimits: Boolean = false,
)

data class EffectiveEnhancementProfile(
    val hardwareTier: HardwareTier,
    val effectiveTier: HardwareTier,
    val gpuEnhancementEnabled: Boolean,
    val ncnnEnabled: Boolean,
    val thermalCondition: ThermalCondition,
    val batteryPercent: Int?,
    val powerSaveMode: Boolean,
    val userOverrideActive: Boolean,
)

interface GovernorSignalsSource {
    fun currentInputs(): GovernorInputs

    fun observe(onInputsChanged: (GovernorInputs) -> Unit): AutoCloseable
}

class ThermalAndBatteryGovernor(
    initialPreferences: EnhancementPreferences,
    private val signalsSource: GovernorSignalsSource,
) : AutoCloseable {
    constructor(context: Context, initialPreferences: EnhancementPreferences) : this(
        initialPreferences,
        AndroidGovernorSignalsSource(context.applicationContext),
    )

    private val lock = Any()
    private var preferences = initialPreferences
    private var inputs = signalsSource.currentInputs()
    private val mutableProfile = MutableStateFlow(calculateEffectiveEnhancementProfile(preferences, inputs))
    val profile: StateFlow<EffectiveEnhancementProfile> = mutableProfile.asStateFlow()
    private val observation = signalsSource.observe(::updateInputs)

    fun updatePreferences(preferences: EnhancementPreferences) {
        synchronized(lock) {
            this.preferences = preferences
            mutableProfile.value = calculateEffectiveEnhancementProfile(this.preferences, inputs)
        }
    }

    private fun updateInputs(inputs: GovernorInputs) {
        synchronized(lock) {
            this.inputs = inputs
            mutableProfile.value = calculateEffectiveEnhancementProfile(preferences, this.inputs)
        }
    }

    override fun close() = observation.close()
}

fun calculateEffectiveEnhancementProfile(
    preferences: EnhancementPreferences,
    inputs: GovernorInputs,
): EffectiveEnhancementProfile {
    val moderateLoad = inputs.thermalCondition >= ThermalCondition.MODERATE || inputs.powerSaveMode
    val effectiveTier = if (moderateLoad) preferences.hardwareTier.downshiftOneTier() else preferences.hardwareTier
    val severeThermal = inputs.thermalCondition in setOf(
        ThermalCondition.SEVERE,
        ThermalCondition.CRITICAL,
        ThermalCondition.EMERGENCY,
        ThermalCondition.SHUTDOWN,
    )
    val lowBattery = inputs.batteryPercent?.coerceIn(0, 100)?.let { it < LOW_BATTERY_PERCENT } == true
    val heavyWorkloadAllowed = (!severeThermal && !lowBattery) || preferences.overrideThermalBatteryLimits
    return EffectiveEnhancementProfile(
        hardwareTier = preferences.hardwareTier,
        effectiveTier = effectiveTier,
        gpuEnhancementEnabled = preferences.gpuEnhancementEnabled && heavyWorkloadAllowed,
        ncnnEnabled = preferences.ncnnEnabled && heavyWorkloadAllowed,
        thermalCondition = inputs.thermalCondition,
        batteryPercent = inputs.batteryPercent?.coerceIn(0, 100),
        powerSaveMode = inputs.powerSaveMode,
        userOverrideActive = preferences.overrideThermalBatteryLimits && (severeThermal || lowBattery),
    )
}

private fun HardwareTier.downshiftOneTier(): HardwareTier = when (this) {
    HardwareTier.TIER_1_ENTRY -> HardwareTier.TIER_1_ENTRY
    HardwareTier.TIER_2_MIDRANGE -> HardwareTier.TIER_1_ENTRY
    HardwareTier.TIER_3_FLAGSHIP -> HardwareTier.TIER_2_MIDRANGE
}

private class AndroidGovernorSignalsSource(context: Context) : GovernorSignalsSource {
    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private val mainExecutor: Executor = Executor { command -> Handler(Looper.getMainLooper()).post(command) }
    @Volatile
    private var thermalCondition = readThermalCondition()

    override fun currentInputs(): GovernorInputs = GovernorInputs(
        thermalCondition = thermalCondition,
        batteryPercent = readBatteryPercent(),
        powerSaveMode = powerManager?.isPowerSaveMode == true,
    )

    override fun observe(onInputsChanged: (GovernorInputs) -> Unit): AutoCloseable {
        val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                onInputsChanged(currentInputs())
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(batteryReceiver, filter)
        }

        val thermalListener = try {
            registerThermalListener(onInputsChanged)
        } catch (_: RuntimeException) {
            null
        }
        onInputsChanged(currentInputs())
        return AutoCloseable {
            try {
                appContext.unregisterReceiver(batteryReceiver)
            } catch (_: IllegalArgumentException) {
                // A repeated close can happen during owner teardown.
            }
            if (thermalListener != null && powerManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                powerManager.removeThermalStatusListener(thermalListener)
            }
        }
    }

    private fun registerThermalListener(
        onInputsChanged: (GovernorInputs) -> Unit,
    ): PowerManager.OnThermalStatusChangedListener? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || powerManager == null) return null
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            thermalCondition = thermalConditionFromAndroid(status)
            onInputsChanged(currentInputs())
        }
        powerManager.addThermalStatusListener(mainExecutor, listener)
        return listener
    }

    private fun readThermalCondition(): ThermalCondition {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || powerManager == null) return ThermalCondition.NONE
        return thermalConditionFromAndroid(powerManager.currentThermalStatus)
    }

    private fun readBatteryPercent(): Int? {
        val battery = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        return (level * 100f / scale).roundToInt().coerceIn(0, 100)
    }

    private fun thermalConditionFromAndroid(status: Int): ThermalCondition = when (status) {
        PowerManager.THERMAL_STATUS_NONE -> ThermalCondition.NONE
        PowerManager.THERMAL_STATUS_LIGHT -> ThermalCondition.LIGHT
        PowerManager.THERMAL_STATUS_MODERATE -> ThermalCondition.MODERATE
        PowerManager.THERMAL_STATUS_SEVERE -> ThermalCondition.SEVERE
        PowerManager.THERMAL_STATUS_CRITICAL -> ThermalCondition.CRITICAL
        PowerManager.THERMAL_STATUS_EMERGENCY -> ThermalCondition.EMERGENCY
        PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalCondition.SHUTDOWN
        else -> ThermalCondition.NONE
    }
}

private const val LOW_BATTERY_PERCENT = 20
