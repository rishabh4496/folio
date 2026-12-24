package com.folio.feature.player.shader

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.folio.core.hardware.EffectiveEnhancementProfile

/** Single-pass Anime4K-inspired edge-aware sharpening effect for Media3 video frames. */
@UnstableApi
class Anime4KGlEffect(
    val preset: Anime4KPreset,
    private val hardwareProfile: EffectiveEnhancementProfile,
    val displayWidth: Int,
    val displayHeight: Int,
    val useHdr: Boolean = false,
    val comparisonSplitFraction: Float = 0f,
) : GlEffect {
    companion object {
        private val GLES_VERSION_REGEX = Regex("OpenGL ES(?:-[A-Z]+)?\\s+(\\d+)", RegexOption.IGNORE_CASE)

        /** Returns null when policy selects OFF, allowing callers to omit the effect entirely. */
        fun createIfEnabled(
            preset: Anime4KPreset,
            hardwareProfile: EffectiveEnhancementProfile,
            sourceWidth: Int,
            sourceHeight: Int,
            displayWidth: Int,
            displayHeight: Int,
            useHdr: Boolean,
            comparisonSplitFraction: Float = 0f,
        ): Anime4KGlEffect? {
            val decision = Anime4KEffectPolicy.resolve(
                requestedPreset = preset,
                width = sourceWidth,
                height = sourceHeight,
                useHdr = useHdr,
                hardwareProfile = hardwareProfile,
                displayWidth = displayWidth,
                displayHeight = displayHeight,
            )
            return if (decision.isNoOp) {
                null
            } else {
                Anime4KGlEffect(
                    preset = preset,
                    hardwareProfile = hardwareProfile,
                    displayWidth = displayWidth,
                    displayHeight = displayHeight,
                    useHdr = useHdr,
                    comparisonSplitFraction = comparisonSplitFraction.coerceIn(0f, 1f),
                )
            }
        }
    }

    @Suppress("UNUSED_PARAMETER")
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        Anime4KShaderProgram(
            useHdr = useHdr,
            requestedPreset = preset,
            hardwareProfile = hardwareProfile,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
            glesMajorVersion = currentGlEsMajorVersion(),
            comparisonSplitFraction = comparisonSplitFraction.coerceIn(0f, 1f),
        )

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = Anime4KEffectPolicy.resolve(
        requestedPreset = preset,
        width = inputWidth,
        height = inputHeight,
        useHdr = useHdr,
        hardwareProfile = hardwareProfile,
        displayWidth = displayWidth,
        displayHeight = displayHeight,
    ).isNoOp

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Anime4KGlEffect) return false
        return preset == other.preset &&
            hardwareProfile == other.hardwareProfile &&
            displayWidth == other.displayWidth &&
            displayHeight == other.displayHeight &&
            useHdr == other.useHdr &&
            comparisonSplitFraction == other.comparisonSplitFraction
    }

    override fun hashCode(): Int {
        var result = preset.hashCode()
        result = 31 * result + hardwareProfile.hashCode()
        result = 31 * result + displayWidth
        result = 31 * result + displayHeight
        result = 31 * result + useHdr.hashCode()
        result = 31 * result + comparisonSplitFraction.hashCode()
        return result
    }

    private fun currentGlEsMajorVersion(): Int = runCatching {
        val version = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
        GLES_VERSION_REGEX.find(version)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 2
    }.getOrDefault(2)

}

@UnstableApi
class Anime4KShaderProgram internal constructor(
    private val useHdr: Boolean,
    private val requestedPreset: Anime4KPreset,
    private val hardwareProfile: EffectiveEnhancementProfile,
    private val displayWidth: Int,
    private val displayHeight: Int,
    private val glesMajorVersion: Int,
    private val comparisonSplitFraction: Float = 0f,
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {
    private var shaderEsMajorVersion = glesMajorVersion
    private val glProgram: GlProgram = createProgram()
    private var decision: Anime4KEffectDecision? = null

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        val resolved = Anime4KEffectPolicy.resolve(
            requestedPreset = requestedPreset,
            width = inputWidth,
            height = inputHeight,
            useHdr = useHdr,
            hardwareProfile = hardwareProfile,
            glesMajorVersion = shaderEsMajorVersion,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
        )
        decision = resolved
        try {
            glProgram.setFloatsUniform(
                UNIFORM_TEXEL_SIZE,
                floatArrayOf(1f / inputWidth.coerceAtLeast(1), 1f / inputHeight.coerceAtLeast(1)),
            )
            glProgram.setFloatUniform(UNIFORM_STRENGTH, resolved.strength)
            glProgram.setFloatUniform(UNIFORM_SPLIT_X, comparisonSplitFraction.coerceIn(0f, 1f))
            if (shaderEsMajorVersion >= 3) {
                glProgram.setIntUniform(UNIFORM_MODE, resolved.shaderMode)
                glProgram.setIntUniform(UNIFORM_IS_HDR, if (useHdr) 1 else 0)
            }
        } catch (error: GlUtil.GlException) {
            throw VideoFrameProcessingException(error)
        }
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        if (decision?.isNoOp == true) {
            drawPassThrough(inputTexId, presentationTimeUs)
            return
        }
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform(UNIFORM_TEXTURE, inputTexId, /* texUnitIndex = */ 0)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, /* first = */ 0, /* count = */ 4)
        } catch (error: GlUtil.GlException) {
            throw VideoFrameProcessingException(error, presentationTimeUs)
        }
    }

    override fun release() {
        var failure: VideoFrameProcessingException? = null
        try {
            glProgram.delete()
        } catch (error: GlUtil.GlException) {
            failure = VideoFrameProcessingException(error)
        }
        try {
            super.release()
        } catch (error: VideoFrameProcessingException) {
            if (failure == null) failure = error
        }
        failure?.let { throw it }
    }

    private fun createProgram(): GlProgram {
        if (glesMajorVersion >= 3) {
            try {
                return createConfiguredProgram(/* shaderVersion = */ 3).also { shaderEsMajorVersion = 3 }
            } catch (es3Error: GlUtil.GlException) {
                try {
                    return createConfiguredProgram(/* shaderVersion = */ 2).also { shaderEsMajorVersion = 2 }
                } catch (es2Error: GlUtil.GlException) {
                    es2Error.addSuppressed(es3Error)
                    throw VideoFrameProcessingException(es2Error)
                }
            }
        }
        return try {
            createConfiguredProgram(/* shaderVersion = */ 2).also { shaderEsMajorVersion = 2 }
        } catch (error: GlUtil.GlException) {
            throw VideoFrameProcessingException(error)
        }
    }

    private fun createConfiguredProgram(shaderVersion: Int): GlProgram {
        val vertexSource = if (shaderVersion >= 3) VERTEX_SHADER_ES_300 else VERTEX_SHADER_ES_100
        val fragmentSource = if (shaderVersion >= 3) FRAGMENT_SHADER_ES_300 else FRAGMENT_SHADER_ES_100
        val program = GlProgram(vertexSource, fragmentSource)
        return try {
            program.setBufferAttribute(
                ATTRIBUTE_FRAME_POSITION,
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
            )
            val identityMatrix = GlUtil.create4x4IdentityMatrix()
            program.setFloatsUniform(UNIFORM_TRANSFORMATION_MATRIX, identityMatrix)
            program.setFloatsUniform(UNIFORM_TEXTURE_TRANSFORMATION_MATRIX, identityMatrix)
            program
        } catch (error: GlUtil.GlException) {
            runCatching { program.delete() }
            throw error
        }
    }

    private fun drawPassThrough(inputTexId: Int, presentationTimeUs: Long) {
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform(UNIFORM_TEXTURE, inputTexId, /* texUnitIndex = */ 0)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, /* first = */ 0, /* count = */ 4)
        } catch (error: GlUtil.GlException) {
            throw VideoFrameProcessingException(error, presentationTimeUs)
        }
    }

    private companion object {
        const val ATTRIBUTE_FRAME_POSITION = "aFramePosition"
        const val UNIFORM_TRANSFORMATION_MATRIX = "uTransformationMatrix"
        const val UNIFORM_TEXTURE_TRANSFORMATION_MATRIX = "uTexTransformationMatrix"
        const val UNIFORM_TEXTURE = "uTexSampler"
        const val UNIFORM_TEXEL_SIZE = "uTexelSize"
        const val UNIFORM_MODE = "uMode"
        const val UNIFORM_STRENGTH = "uStrength"
        const val UNIFORM_IS_HDR = "uIsHdr"
        const val UNIFORM_SPLIT_X = "uSplitX"
    }
}

internal const val ANIME4K_VERTEX_SHADER_ES_300 = """
    #version 300 es
    in vec4 aFramePosition;
    uniform mat4 uTransformationMatrix;
    uniform mat4 uTexTransformationMatrix;
    out vec2 vTexSamplingCoord;
    void main() {
        gl_Position = uTransformationMatrix * aFramePosition;
        vec4 texturePosition = vec4(aFramePosition.xy * 0.5 + 0.5, 0.0, 1.0);
        vTexSamplingCoord = (uTexTransformationMatrix * texturePosition).xy;
    }
"""

internal const val ANIME4K_FRAGMENT_SHADER_ES_300 = """
    #version 300 es
    precision highp float;
    precision highp int;

    in vec2 vTexSamplingCoord;
    out vec4 outColor;

    uniform sampler2D uTexSampler;
    uniform vec2 uTexelSize;
    uniform int uMode;
    uniform int uIsHdr;
    uniform float uStrength;
    uniform float uSplitX;

    float luma(vec3 color) {
        return uIsHdr == 1
            ? dot(color, vec3(0.2627, 0.6780, 0.0593))
            : dot(color, vec3(0.2126, 0.7152, 0.0722));
    }

    vec2 safeUv(vec2 uv) {
        vec2 halfTexel = uTexelSize * 0.5;
        return clamp(uv, halfTexel, vec2(1.0) - halfTexel);
    }

    void main() {
        vec2 uv = safeUv(vTexSamplingCoord);
        vec4 centerSample = texture(uTexSampler, uv);
        if (uSplitX > 0.0 && uv.x < uSplitX) {
            outColor = centerSample;
            return;
        }
        vec3 center = centerSample.rgb;
        vec3 north = texture(uTexSampler, safeUv(uv + vec2(0.0, uTexelSize.y))).rgb;
        vec3 south = texture(uTexSampler, safeUv(uv - vec2(0.0, uTexelSize.y))).rgb;
        vec3 east = texture(uTexSampler, safeUv(uv + vec2(uTexelSize.x, 0.0))).rgb;
        vec3 west = texture(uTexSampler, safeUv(uv - vec2(uTexelSize.x, 0.0))).rgb;

        vec3 crossAverage = (north + south + east + west) * 0.25;
        float centerLuma = luma(center);
        float minLuma = min(centerLuma, min(min(luma(north), luma(south)), min(luma(east), luma(west))));
        float maxLuma = max(centerLuma, max(max(luma(north), luma(south)), max(luma(east), luma(west))));
        float contrast = maxLuma - minLuma;
        float edgeGate = smoothstep(0.008, 0.12, contrast);
        float adaptive = 1.0 / (1.0 + contrast * 2.0);
        float amount = uStrength * adaptive;
        vec3 neighborhood = crossAverage;

        if (uMode >= 3) {
            vec2 diagonal = uTexelSize * 0.70710678;
            vec3 diagonalA = texture(uTexSampler, safeUv(uv + diagonal)).rgb;
            vec3 diagonalB = texture(uTexSampler, safeUv(uv - diagonal)).rgb;
            vec3 diagonalC = texture(uTexSampler, safeUv(uv + vec2(diagonal.x, -diagonal.y))).rgb;
            vec3 diagonalD = texture(uTexSampler, safeUv(uv + vec2(-diagonal.x, diagonal.y))).rgb;
            vec3 diagonalAverage = (diagonalA + diagonalB + diagonalC + diagonalD) * 0.25;
            if (uMode == 3) {
                neighborhood = mix(crossAverage, diagonalAverage, 0.28);
                amount *= 1.15;
            } else if (uMode == 4) {
                neighborhood = mix(crossAverage, diagonalAverage, 0.18);
                amount *= 0.9;
            } else {
                neighborhood = mix(crossAverage, diagonalAverage, 0.4);
                amount *= 1.25;
            }
        } else if (uMode == 2) {
            amount *= 1.0;
        }

        vec3 detail = center - neighborhood;
        vec3 result = center + detail * amount * edgeGate;
        if (uMode == 4) {
            float flatRegion = 1.0 - edgeGate;
            result = mix(result, crossAverage, flatRegion * 0.045);
        }
        float maxColor = uIsHdr == 1 ? 16.0 : 1.0;
        outColor = vec4(clamp(result, vec3(0.0), vec3(maxColor)), centerSample.a);
    }
"""

private const val VERTEX_SHADER_ES_300 = ANIME4K_VERTEX_SHADER_ES_300
private const val FRAGMENT_SHADER_ES_300 = ANIME4K_FRAGMENT_SHADER_ES_300

private const val VERTEX_SHADER_ES_100 = """
    precision highp float;
    attribute vec4 aFramePosition;
    uniform mat4 uTransformationMatrix;
    uniform mat4 uTexTransformationMatrix;
    varying vec2 vTexSamplingCoord;
    void main() {
        gl_Position = uTransformationMatrix * aFramePosition;
        vec4 texturePosition = vec4(aFramePosition.xy * 0.5 + 0.5, 0.0, 1.0);
        vTexSamplingCoord = (uTexTransformationMatrix * texturePosition).xy;
    }
"""

private const val FRAGMENT_SHADER_ES_100 = """
    precision mediump float;
    varying vec2 vTexSamplingCoord;
    uniform sampler2D uTexSampler;
    uniform vec2 uTexelSize;
    uniform float uStrength;
    uniform float uSplitX;
    void main() {
        vec2 halfTexel = uTexelSize * 0.5;
        vec2 uv = clamp(vTexSamplingCoord, halfTexel, vec2(1.0) - halfTexel);
        vec4 center = texture2D(uTexSampler, uv);
        if (uSplitX > 0.0 && uv.x < uSplitX) {
            gl_FragColor = center;
            return;
        }
        vec3 north = texture2D(uTexSampler, clamp(uv + vec2(0.0, uTexelSize.y), halfTexel, vec2(1.0) - halfTexel)).rgb;
        vec3 south = texture2D(uTexSampler, clamp(uv - vec2(0.0, uTexelSize.y), halfTexel, vec2(1.0) - halfTexel)).rgb;
        vec3 east = texture2D(uTexSampler, clamp(uv + vec2(uTexelSize.x, 0.0), halfTexel, vec2(1.0) - halfTexel)).rgb;
        vec3 west = texture2D(uTexSampler, clamp(uv - vec2(uTexelSize.x, 0.0), halfTexel, vec2(1.0) - halfTexel)).rgb;
        vec3 averageColor = (north + south + east + west) * 0.25;
        float centerLuma = dot(center.rgb, vec3(0.2126, 0.7152, 0.0722));
        float neighborLuma = dot(averageColor, vec3(0.2126, 0.7152, 0.0722));
        float edgeGate = smoothstep(0.008, 0.12, abs(centerLuma - neighborLuma));
        vec3 result = center.rgb + (center.rgb - averageColor) * uStrength * edgeGate;
        gl_FragColor = vec4(clamp(result, 0.0, 1.0), center.a);
    }
"""
