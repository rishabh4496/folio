package com.folio.app.posture

import org.junit.Assert.assertEquals
import org.junit.Test

class DevicePostureMappingTest {
    @Test
    fun noSeparatingHingeMapsToNormal() {
        assertEquals(DevicePosture.Normal, mapDevicePosture(emptyList()))
        assertEquals(
            DevicePosture.Normal,
            mapDevicePosture(
                listOf(
                    DeviceHingeFeature(
                        bounds = DeviceHingeBounds(100, 0, 110, 600),
                        orientation = DeviceHingeOrientation.VERTICAL,
                        isSeparating = false,
                    ),
                ),
            ),
        )
    }

    @Test
    fun separatingVerticalHingeMapsToBookWithExactBounds() {
        val bounds = DeviceHingeBounds(590, 0, 610, 800)

        assertEquals(
            DevicePosture.Book(bounds),
            mapDevicePosture(listOf(DeviceHingeFeature(bounds, DeviceHingeOrientation.VERTICAL, true))),
        )
    }

    @Test
    fun separatingHorizontalHingeMapsToTabletopWithExactBounds() {
        val bounds = DeviceHingeBounds(0, 390, 800, 410)

        assertEquals(
            DevicePosture.Tabletop(bounds),
            mapDevicePosture(listOf(DeviceHingeFeature(bounds, DeviceHingeOrientation.HORIZONTAL, true))),
        )
    }

    @Test
    fun firstSeparatingHingeWinsWhenFeaturesAreMixed() {
        val bounds = DeviceHingeBounds(0, 390, 800, 410)
        val features = listOf(
            DeviceHingeFeature(DeviceHingeBounds(390, 0, 410, 800), DeviceHingeOrientation.VERTICAL, false),
            DeviceHingeFeature(bounds, DeviceHingeOrientation.HORIZONTAL, true),
            DeviceHingeFeature(DeviceHingeBounds(390, 0, 410, 800), DeviceHingeOrientation.VERTICAL, true),
        )

        assertEquals(DevicePosture.Tabletop(bounds), mapDevicePosture(features))
    }
}
