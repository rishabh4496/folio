package com.folio.feature.reader.graphics

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/** Pure shader contract shared with source-level unit tests. */
object ReaderCasShaderContract {
    const val MINIMUM_API_LEVEL = 33
    const val INPUT_UNIFORM = "content"
    const val RESOLUTION_UNIFORM = "resolution"
    const val SHARPNESS_UNIFORM = "sharpness"
    const val INK_BOOST_UNIFORM = "inkBoost"
    const val DEBAND_UNIFORM = "deband"

    val uniformNames = setOf(
        INPUT_UNIFORM,
        RESOLUTION_UNIFORM,
        SHARPNESS_UNIFORM,
        INK_BOOST_UNIFORM,
        DEBAND_UNIFORM,
    )

    fun isSupported(apiLevel: Int): Boolean = apiLevel >= MINIMUM_API_LEVEL
}

/** Single-pass contrast-adaptive sharpening for rendered reader content. */
fun Modifier.folioReaderCas(
    sharpness: Float = DEFAULT_SHARPNESS,
    inkBoost: Float = DEFAULT_INK_BOOST,
    deband: Float = DEFAULT_DEBAND,
): Modifier = composed {
    val shader = rememberReaderCasShader()
    val effect = if (shader == null) null else rememberReaderCasEffect(shader)
    if (shader == null || effect == null) {
        this
    } else {
        graphicsLayer { renderEffect = effect }
            .drawWithCache {
                if (size.width <= 0f || size.height <= 0f) {
                    onDrawWithContent { drawContent() }
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        shader.updateCasUniforms(
                            width = size.width,
                            height = size.height,
                            sharpness = sharpness.coerceIn(0f, 1f),
                            inkBoost = inkBoost.coerceIn(0f, 1f),
                            deband = deband.coerceIn(0f, 1f),
                        )
                    }
                    onDrawWithContent { drawContent() }
                }
            }
    }
}

@androidx.compose.runtime.Composable
private fun rememberReaderCasShader(): RuntimeShader? =
    androidx.compose.runtime.remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) createReaderCasShader() else null
    }

@androidx.compose.runtime.Composable
private fun rememberReaderCasEffect(shader: RuntimeShader) = androidx.compose.runtime.remember(shader) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) createReaderCasEffect(shader) else null
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createReaderCasShader(): RuntimeShader = RuntimeShader(READER_CAS_SHADER_SOURCE)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createReaderCasEffect(shader: RuntimeShader) =
    AndroidRenderEffect.createRuntimeShaderEffect(shader, ReaderCasShaderContract.INPUT_UNIFORM).asComposeRenderEffect()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.updateCasUniforms(
    width: Float,
    height: Float,
    sharpness: Float,
    inkBoost: Float,
    deband: Float,
) {
    setFloatUniform(ReaderCasShaderContract.RESOLUTION_UNIFORM, width, height)
    setFloatUniform(ReaderCasShaderContract.SHARPNESS_UNIFORM, sharpness)
    setFloatUniform(ReaderCasShaderContract.INK_BOOST_UNIFORM, inkBoost)
    setFloatUniform(ReaderCasShaderContract.DEBAND_UNIFORM, deband)
}

private const val DEFAULT_SHARPNESS = 0.24f
private const val DEFAULT_INK_BOOST = 0.14f
private const val DEFAULT_DEBAND = 0.08f

internal const val READER_CAS_SHADER_SOURCE = """
uniform shader ${ReaderCasShaderContract.INPUT_UNIFORM};
uniform float2 ${ReaderCasShaderContract.RESOLUTION_UNIFORM};
uniform float ${ReaderCasShaderContract.SHARPNESS_UNIFORM};
uniform float ${ReaderCasShaderContract.INK_BOOST_UNIFORM};
uniform float ${ReaderCasShaderContract.DEBAND_UNIFORM};

float luma(float3 color) {
    return dot(color, float3(0.2126, 0.7152, 0.0722));
}

half4 main(float2 coord) {
    float2 safeResolution = max(resolution, float2(1.0, 1.0));
    float2 halfTexel = float2(0.5, 0.5);
    float2 minCoord = halfTexel;
    float2 maxCoord = max(safeResolution - halfTexel, minCoord);
    float2 p = clamp(coord, minCoord, maxCoord);
    float2 px = float2(1.0, 0.0);
    float2 py = float2(0.0, 1.0);

    half4 center = content.eval(p);
    half4 left = content.eval(clamp(p - px, minCoord, maxCoord));
    half4 right = content.eval(clamp(p + px, minCoord, maxCoord));
    half4 up = content.eval(clamp(p - py, minCoord, maxCoord));
    half4 down = content.eval(clamp(p + py, minCoord, maxCoord));

    float centerLuma = luma(float3(center.rgb));
    float leftLuma = luma(float3(left.rgb));
    float rightLuma = luma(float3(right.rgb));
    float upLuma = luma(float3(up.rgb));
    float downLuma = luma(float3(down.rgb));
    float localMin = min(centerLuma, min(min(leftLuma, rightLuma), min(upLuma, downLuma)));
    float localMax = max(centerLuma, max(max(leftLuma, rightLuma), max(upLuma, downLuma)));
    float localContrast = localMax - localMin;

    float averageLuma = (leftLuma + rightLuma + upLuma + downLuma) * 0.25;
    float adaptiveGain = sharpness / (1.0 + localContrast * (1.5 + sharpness * 2.0));
    float edgeBoost = (centerLuma - averageLuma) * adaptiveGain * (1.0 + inkBoost * 1.8);
    float flatRegion = 1.0 - smoothstep(0.012, 0.075, localContrast);
    float denoise = deband * flatRegion * 0.22;

    float sourceAlpha = max(float(center.a), 0.0001);
    half3 straightColor = center.rgb / half(sourceAlpha);
    half3 straightNeighbors = (
        left.rgb / max(left.a, half(0.0001)) +
            right.rgb / max(right.a, half(0.0001)) +
            up.rgb / max(up.a, half(0.0001)) +
            down.rgb / max(down.a, half(0.0001))
        ) * half(0.25);
    half3 sharpened = straightColor + half(edgeBoost) * (straightColor - straightNeighbors);
    half3 softened = mix(sharpened, straightNeighbors, half(denoise));
    half3 outputColor = clamp(softened * half(sourceAlpha), half3(0.0), half3(sourceAlpha));
    return half4(outputColor, center.a);
}
"""
