package com.folio.core.designsystem.glass

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** Rolling average of frame durations, independent from Android and Compose state. */
class GlassFrameTimeController(
    private val sampleWindow: Int = DEFAULT_SAMPLE_WINDOW,
    private val fallbackThresholdMillis: Float = DEFAULT_FALLBACK_THRESHOLD_MILLIS,
) {
    private val samples = FloatArray(sampleWindow.coerceAtLeast(1))
    private var nextIndex = 0
    private var sampleCount = 0
    private var sampleTotal = 0f

    init {
        require(fallbackThresholdMillis > 0f && fallbackThresholdMillis.isFinite())
    }

    val meanFrameTimeMillis: Float
        get() = if (sampleCount == 0) 0f else sampleTotal / sampleCount

    fun recordFrameTime(frameTimeMillis: Float): Float {
        if (!frameTimeMillis.isFinite() || frameTimeMillis <= 0f) return meanFrameTimeMillis

        if (sampleCount == samples.size) {
            sampleTotal -= samples[nextIndex]
        } else {
            sampleCount++
        }
        samples[nextIndex] = frameTimeMillis
        sampleTotal += frameTimeMillis
        nextIndex = (nextIndex + 1) % samples.size
        return meanFrameTimeMillis
    }

    fun shouldUseDensityFallback(isEInk: Boolean): Boolean =
        isEInk || meanFrameTimeMillis > fallbackThresholdMillis

    private companion object {
        const val DEFAULT_SAMPLE_WINDOW = 30
        const val DEFAULT_FALLBACK_THRESHOLD_MILLIS = 16f
    }
}

/**
 * Samples frame times at a low update rate so glass modifiers can opt into their tonal fallback
 * without causing a composition for every display frame.
 */
@Composable
fun rememberFolioAverageFrameTimeMillis(): Float {
    val controller = remember { GlassFrameTimeController() }
    var averageFrameTimeMillis by remember { mutableFloatStateOf(0f) }
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }

    DisposableEffect(activity, controller) {
        if (activity == null) {
            onDispose { }
        } else {
            val handler = Handler(Looper.getMainLooper())
            var framesSinceUpdate = 0
            val listener = Window.OnFrameMetricsAvailableListener { _, frameMetrics, _ ->
                val durationMillis = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION) / NANOS_PER_MILLISECOND
                controller.recordFrameTime(durationMillis)
                framesSinceUpdate++
                if (framesSinceUpdate >= FRAMES_PER_STATE_UPDATE) {
                    averageFrameTimeMillis = controller.meanFrameTimeMillis
                    framesSinceUpdate = 0
                }
            }
            activity.window.addOnFrameMetricsAvailableListener(listener, handler)
            onDispose { activity.window.removeOnFrameMetricsAvailableListener(listener) }
        }
    }

    return averageFrameTimeMillis
}

/** Applies a hardware-aware glass surface with a shader, blur, or tonal fallback. */
fun Modifier.folioLiquidGlass(
    glassDensity: Float,
    isEInk: Boolean,
    averageFrameTimeMillis: Float,
    shape: Shape = RoundedCornerShape(24.dp),
): Modifier = composed {
    val safeGlassDensity = glassDensity.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
    val safeAverageFrameTimeMillis = averageFrameTimeMillis
        .takeIf(Float::isFinite)
        ?.coerceAtLeast(0f)
        ?: 0f
    val lowDensityFallback = remember(glassDensity, isEInk, averageFrameTimeMillis) {
        isEInk || safeAverageFrameTimeMillis > FRAME_BUDGET_MILLIS
    }
    val shader = remember(isEInk) {
        if (!isEInk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) createGlassShader() else null
    }
    var layerSize by remember { mutableStateOf(IntSize.Zero) }
    val density = safeGlassDensity * if (lowDensityFallback) FALLBACK_DENSITY_SCALE else 1f
    val cornerRadiusDp = DEFAULT_CORNER_RADIUS_DP
    // Recreate RenderEffect when uniforms or size change because Android 13+ snapshots uniforms.
    val shaderEffect = remember(shader, layerSize.width, layerSize.height, density, cornerRadiusDp, lowDensityFallback) {
        if (shader != null && !lowDensityFallback && layerSize.width > 0 && layerSize.height > 0 &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            shader.updateGlassUniforms(
                width = layerSize.width.toFloat(),
                height = layerSize.height.toFloat(),
                density = density,
                timeSeconds = SystemClock.uptimeMillis() / MILLIS_PER_SECOND,
                cornerRadius = cornerRadiusDp * 2f,
            )
            createGlassRenderEffect(shader)
        } else {
            null
        }
    }
    val legacyBlur = Build.VERSION.SDK_INT in Build.VERSION_CODES.S until Build.VERSION_CODES.TIRAMISU &&
        !lowDensityFallback && safeGlassDensity > 0f
    val baseModifier = when {
        shader != null && !lowDensityFallback && safeGlassDensity > 0f -> {
            this
                .onSizeChanged { newSize -> if (layerSize != newSize) layerSize = newSize }
                .graphicsLayer { renderEffect = shaderEffect }
        }
        legacyBlur -> {
            graphicsLayer {
                val radius = LEGACY_BLUR_RADIUS_DP.dp.toPx() * safeGlassDensity
                renderEffect = BlurEffect(radiusX = radius, radiusY = radius, edgeTreatment = TileMode.Clamp)
            }
        }
        else -> this
    }

    baseModifier.drawWithCache {
        if (size.isEmpty()) {
            onDrawWithContent { drawContent() }
        } else {
            val path = Path().apply {
                addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache))
            }
            val tonalFill = Color(0xFFDAE8F5).copy(alpha = (TONAL_ALPHA * density).coerceIn(0f, TONAL_ALPHA))
            val hairline = Color.White.copy(
                alpha = (HAIRLINE_ALPHA * density.coerceAtLeast(MIN_HAIRLINE_DENSITY)).coerceIn(0f, HAIRLINE_ALPHA),
            )
            val hairlineWidth = HAIRLINE_WIDTH_DP.dp.toPx()

            onDrawWithContent {
                drawPath(path, tonalFill)
                drawContent()
                drawPath(path, color = hairline, style = Stroke(width = hairlineWidth))
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createGlassShader(): RuntimeShader = RuntimeShader(GLASS_SHADER_SOURCE)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createGlassRenderEffect(shader: RuntimeShader) =
    AndroidRenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.updateGlassUniforms(
    width: Float,
    height: Float,
    density: Float,
    timeSeconds: Float,
    cornerRadius: Float,
) {
    setFloatUniform("resolution", width, height)
    setFloatUniform("density", density)
    setFloatUniform("time", timeSeconds)
    setFloatUniform("cornerRadius", cornerRadius)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.takeIf { it !== this }?.findActivity()
    else -> null
}

private const val GLASS_SHADER_SOURCE = """
uniform shader content;
uniform float2 resolution;
uniform float density;
uniform float time;
uniform float cornerRadius;

float sdRoundRect(float2 point, float2 halfSize, float radius) {
    float2 q = abs(point) - halfSize + float2(radius, radius);
    return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - radius;
}

half4 main(float2 coord) {
    if (resolution.x <= 24.0 || resolution.y <= 24.0) {
        return content.eval(coord);
    }

    float2 center = resolution * 0.5;
    float2 halfBounds = max(center - float2(12.0, 12.0), float2(1.0, 1.0));
    float distanceToEdge = sdRoundRect(
        coord - center,
        halfBounds,
        min(cornerRadius, min(halfBounds.x, halfBounds.y))
    );
    float inside = 1.0 - smoothstep(-0.75, 0.75, distanceToEdge);
    float2 uv = coord / resolution;
    float nearestMedialEdge = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
    float medialFade = smoothstep(0.0, 0.42, nearestMedialEdge * 2.0);

    float2 radial = coord - center;
    float radialLength = max(length(radial), 0.001);
    float2 outward = radial / radialLength;
    float edgeWeight = 1.0 - smoothstep(0.0, 12.0, abs(distanceToEdge));
    float refraction = edgeWeight * (1.5 + density * 5.5);
    float2 guard = float2(12.0, 12.0);
    float2 sampleCoord = clamp(coord + outward * refraction, guard, resolution - guard);
    // This samples the composable's own layer; upgrade when true behind-surface backdrop refraction is available.
    half4 source = content.eval(sampleCoord);

    float sourceAlpha = max(float(source.a), 0.001);
    half3 sourceColor = source.rgb / half(sourceAlpha);
    half luminance = dot(sourceColor, half3(0.2126, 0.7152, 0.0722));
    float vibrancy = clamp(0.95 - density * 0.48 + medialFade * 0.08, 0.25, 1.0);
    half3 vibrantColor = clamp(half3(luminance) + (sourceColor - half3(luminance)) * half(vibrancy), half3(0.0), half3(1.0));

    float frostStrength = clamp(density * (0.12 + medialFade * 0.22), 0.0, 0.38) * inside;
    float specular = 0.5 + 0.5 * sin((uv.x * 0.7 + uv.y * 0.3) * 6.2831853 + time * 0.18);
    half3 frostColor = mix(half3(0.82, 0.91, 1.0), half3(1.0, 0.99, 0.96), half(specular * 0.22));
    half3 color = mix(vibrantColor, frostColor, half(frostStrength));

    float fresnelRim = pow(edgeWeight, 2.4) * (0.08 + density * 0.28) * inside;
    color = mix(color, half3(1.0, 1.0, 1.0), half(fresnelRim));
    float alpha = clamp(max(float(source.a), frostStrength) + fresnelRim, 0.0, 1.0);
    return half4(color * half(alpha), half(alpha));
}
"""

private const val FRAME_BUDGET_MILLIS = 16f
private const val FALLBACK_DENSITY_SCALE = 0.36f
private const val TONAL_ALPHA = 0.31f
private const val HAIRLINE_ALPHA = 0.66f
private const val HAIRLINE_WIDTH_DP = 1f
private const val MIN_HAIRLINE_DENSITY = 0.25f
private const val LEGACY_BLUR_RADIUS_DP = 1.5f
private const val DEFAULT_CORNER_RADIUS_DP = 24f
private const val MILLIS_PER_SECOND = 1000f
private const val NANOS_PER_MILLISECOND = 1_000_000f
private const val FRAMES_PER_STATE_UPDATE = 12
