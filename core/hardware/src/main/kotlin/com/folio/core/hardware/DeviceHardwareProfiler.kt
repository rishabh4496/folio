package com.folio.core.hardware

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.view.Display
import android.view.WindowManager

data class GpuInformation(val vendor: String?, val renderer: String?)

data class DisplayHardwareProfile(
    val widthPixels: Int,
    val heightPixels: Int,
    val hdrTypes: Set<Int>,
) {
    val supportsHdr: Boolean get() = hdrTypes.isNotEmpty()
}

data class VulkanApiVersion(val major: Int, val minor: Int, val patch: Int, val encoded: Int) {
    fun isAtLeast(requiredMajor: Int, requiredMinor: Int): Boolean =
        major > requiredMajor || major == requiredMajor && minor >= requiredMinor

    companion object {
        fun fromAndroidFeatureVersion(encoded: Int): VulkanApiVersion? {
            if (encoded <= 0) return null
            return VulkanApiVersion(
                major = encoded ushr 22,
                minor = encoded ushr 12 and 0x3ff,
                patch = encoded and 0xfff,
                encoded = encoded,
            )
        }
    }
}

data class DeviceHardwareProfile(
    val gpuVendor: String?,
    val gpuRenderer: String?,
    val vulkanSupported: Boolean,
    val vulkanApiVersion: VulkanApiVersion?,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val display: DisplayHardwareProfile,
    val sdkInt: Int,
    val tier: HardwareTier,
)

internal data class DeviceHardwareReadings(
    val gpuVendor: String?,
    val gpuRenderer: String?,
    val vulkanSupported: Boolean,
    val vulkanApiVersion: VulkanApiVersion?,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val display: DisplayHardwareProfile,
    val sdkInt: Int,
)

internal fun createDeviceHardwareProfile(readings: DeviceHardwareReadings): DeviceHardwareProfile {
    val tier = classifyHardwareTier(
        HardwareTierInput(
            totalRamBytes = readings.totalRamBytes,
            gpuVendor = readings.gpuVendor,
            gpuRenderer = readings.gpuRenderer,
            vulkanSupported = readings.vulkanSupported,
            vulkanApiVersion = readings.vulkanApiVersion,
            sdkInt = readings.sdkInt,
        ),
    )
    return DeviceHardwareProfile(
        gpuVendor = readings.gpuVendor,
        gpuRenderer = readings.gpuRenderer,
        vulkanSupported = readings.vulkanSupported,
        vulkanApiVersion = readings.vulkanApiVersion,
        totalRamBytes = readings.totalRamBytes,
        availableRamBytes = readings.availableRamBytes,
        display = readings.display,
        sdkInt = readings.sdkInt,
        tier = tier,
    )
}

class DeviceHardwareProfiler(
    private val context: Context,
    private val gpuInformationReader: () -> GpuInformation? = ::readGpuInformationWithEgl,
) {
    fun profile(): DeviceHardwareProfile {
        val appContext = context.applicationContext
        val memoryInfo = ActivityManager.MemoryInfo()
        (appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.getMemoryInfo(memoryInfo)
        val features = appContext.packageManager.systemAvailableFeatures
        val vulkanSupported = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        val vulkanFeature = features.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
        val vulkanApiVersion = vulkanFeature?.version?.let(VulkanApiVersion::fromAndroidFeatureVersion)
        val gpu = try {
            gpuInformationReader()
        } catch (_: Exception) {
            null
        }
        val display = readDisplayHardwareProfile(appContext)
        val sdkInt = android.os.Build.VERSION.SDK_INT
        return createDeviceHardwareProfile(
            DeviceHardwareReadings(
                gpuVendor = gpu?.vendor,
                gpuRenderer = gpu?.renderer,
                vulkanSupported = vulkanSupported || vulkanApiVersion != null,
                vulkanApiVersion = vulkanApiVersion,
                totalRamBytes = memoryInfo.totalMem,
                availableRamBytes = memoryInfo.availMem,
                display = display,
                sdkInt = sdkInt,
            ),
        )
    }
}

@Suppress("DEPRECATION")
private fun readDisplayHardwareProfile(context: Context): DisplayHardwareProfile {
    val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    // Application contexts throw on Context.display (API 30+); query DisplayManager directly.
    val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY) ?: windowManager?.defaultDisplay
    val dimensions = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && display != null) {
        display.mode.let { it.physicalWidth to it.physicalHeight }
    } else {
        readLegacyDisplaySize(context, display)
    }
    return DisplayHardwareProfile(dimensions.first, dimensions.second, readHdrTypes(display))
}

@Suppress("DEPRECATION")
private fun readLegacyDisplaySize(context: Context, display: Display?): Pair<Int, Int> {
    val size = Point()
    if (display != null) {
        display.getRealSize(size)
    } else {
        size.x = context.resources.displayMetrics.widthPixels
        size.y = context.resources.displayMetrics.heightPixels
    }
    return size.x to size.y
}

@Suppress("DEPRECATION")
private fun readHdrTypes(display: Display?): Set<Int> = display?.hdrCapabilities?.supportedHdrTypes?.toSet().orEmpty()

private fun readGpuInformationWithEgl(): GpuInformation? {
    var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    var context: EGLContext = EGL14.EGL_NO_CONTEXT
    var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    try {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) return null
        val eglVersion = IntArray(2)
        if (!EGL14.eglInitialize(display, eglVersion, 0, eglVersion, 1)) return null
        val configs = arrayOfNulls<EGLConfig>(1)
        val configCount = IntArray(1)
        val configAttributes = intArrayOf(
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_NONE,
        )
        if (!EGL14.eglChooseConfig(display, configAttributes, 0, configs, 0, configs.size, configCount, 0)) return null
        val config = configs.firstOrNull() ?: return null
        val contextAttributes = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, contextAttributes, 0)
        if (context == EGL14.EGL_NO_CONTEXT) return null
        val surfaceAttributes = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
        surface = EGL14.eglCreatePbufferSurface(display, config, surfaceAttributes, 0)
        if (surface == EGL14.EGL_NO_SURFACE) return null
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return null
        val vendor = GLES20.glGetString(GLES20.GL_VENDOR)?.trim()?.takeIf(String::isNotEmpty)
        val renderer = GLES20.glGetString(GLES20.GL_RENDERER)?.trim()?.takeIf(String::isNotEmpty)
        return if (vendor == null && renderer == null) null else GpuInformation(vendor, renderer)
    } catch (_: Exception) {
        return null
    } finally {
        if (display != EGL14.EGL_NO_DISPLAY) {
            try {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            } catch (_: Exception) {
                // Cleanup below still attempts to release the EGL handles.
            }
            if (surface != EGL14.EGL_NO_SURFACE) {
                try {
                    EGL14.eglDestroySurface(display, surface)
                } catch (_: Exception) {
                    // EGL can already be torn down by the driver.
                }
            }
            if (context != EGL14.EGL_NO_CONTEXT) {
                try {
                    EGL14.eglDestroyContext(display, context)
                } catch (_: Exception) {
                    // EGL can already be torn down by the driver.
                }
            }
            try {
                EGL14.eglTerminate(display)
            } catch (_: Exception) {
                // Profiling is best-effort and must not affect the host process.
            }
        }
    }
}
