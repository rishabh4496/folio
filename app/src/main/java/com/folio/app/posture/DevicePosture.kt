package com.folio.app.posture

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.lifecycleScope
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@Immutable
data class DeviceHingeBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    init {
        require(right >= left) { "Hinge right edge must not precede its left edge" }
        require(bottom >= top) { "Hinge bottom edge must not precede its top edge" }
    }
}

@Immutable
sealed interface DevicePosture {
    data object Normal : DevicePosture
    data class Book(val hingeBounds: DeviceHingeBounds) : DevicePosture
    data class Tabletop(val hingeBounds: DeviceHingeBounds) : DevicePosture
}

enum class DeviceHingeOrientation { VERTICAL, HORIZONTAL }

@Immutable
data class DeviceHingeFeature(
    val bounds: DeviceHingeBounds,
    val orientation: DeviceHingeOrientation,
    val isSeparating: Boolean,
)

/** Maps a separating vertical fold to book posture and a horizontal fold to tabletop posture. */
fun mapDevicePosture(features: List<DeviceHingeFeature>): DevicePosture {
    val hinge = features.firstOrNull(DeviceHingeFeature::isSeparating) ?: return DevicePosture.Normal
    return when (hinge.orientation) {
        DeviceHingeOrientation.VERTICAL -> DevicePosture.Book(hinge.bounds)
        DeviceHingeOrientation.HORIZONTAL -> DevicePosture.Tabletop(hinge.bounds)
    }
}

private fun FoldingFeature.toDeviceHingeFeatureOrNull(): DeviceHingeFeature? {
    val hingeOrientation = when (orientation) {
        FoldingFeature.Orientation.VERTICAL -> DeviceHingeOrientation.VERTICAL
        FoldingFeature.Orientation.HORIZONTAL -> DeviceHingeOrientation.HORIZONTAL
        else -> return null
    }
    return DeviceHingeFeature(
        bounds = DeviceHingeBounds(bounds.left, bounds.top, bounds.right, bounds.bottom),
        orientation = hingeOrientation,
        isSeparating = isSeparating,
    )
}

private fun androidx.window.layout.WindowLayoutInfo.toDevicePosture(): DevicePosture =
    mapDevicePosture(displayFeatures.filterIsInstance<FoldingFeature>().mapNotNull { it.toDeviceHingeFeatureOrNull() })

@Composable
fun rememberDevicePostureState(activity: ComponentActivity): StateFlow<DevicePosture> = remember(activity) {
    WindowInfoTracker.getOrCreate(activity)
        .windowLayoutInfo(activity)
        .map { it.toDevicePosture() }
        .stateIn(
            scope = activity.lifecycleScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = DevicePosture.Normal,
        )
}

val LocalDevicePosture = staticCompositionLocalOf<DevicePosture> { DevicePosture.Normal }
