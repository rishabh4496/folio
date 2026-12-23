// SPDX-License-Identifier: GPL-3.0-or-later

package com.folio.feature.player.engine

/** Optional GPL backend integration point; the standard flavor has no mpv references. */
interface ProMpvBackend : VideoPlayerEngine {
    /** Apply mpv options before a new media item is loaded. */
    suspend fun applyMpvOptions(options: Map<String, String>)
}

enum class ProMpvRenderer {
    GPU,
    ANIME4K,
    LIBPLACEBO,
}

/** mpv output choice and options that a GPL backend adapter should apply. */
data class ProMpvRenderConfig(
    val videoOutput: String,
    val renderer: ProMpvRenderer,
    val options: Map<String, String>,
) {
    fun asMpvOptions(): Map<String, String> = options + ("vo" to videoOutput)
}

/**
 * Builds a small portable option set. mpv's `gpu-next` output is backed by libplacebo; SDR
 * Anime4K uses `gpu` and can optionally attach a packaged GLSL shader list.
 */
fun proMpvRenderConfig(
    isHdr: Boolean,
    anime4kShaderPath: String? = null,
): ProMpvRenderConfig =
    if (isHdr) {
        ProMpvRenderConfig(
            videoOutput = "gpu-next",
            renderer = ProMpvRenderer.LIBPLACEBO,
            options = mapOf("gpu-api" to "vulkan", "target-colorspace-hint" to "yes"),
        )
    } else if (!anime4kShaderPath.isNullOrBlank()) {
        ProMpvRenderConfig(
            videoOutput = "gpu",
            renderer = ProMpvRenderer.ANIME4K,
            options = mapOf("glsl-shaders" to anime4kShaderPath),
        )
    } else {
        ProMpvRenderConfig(
            videoOutput = "gpu",
            renderer = ProMpvRenderer.GPU,
            options = emptyMap(),
        )
    }

/** Adapter that applies the optional mpv configuration while preserving the shared player API. */
class ProMpvVideoEngine(
    private val backend: ProMpvBackend,
    private val renderConfig: ProMpvRenderConfig,
) : VideoPlayerEngine by backend {
    override suspend fun load(request: VideoPlaybackRequest, autoplay: Boolean) {
        backend.applyMpvOptions(renderConfig.asMpvOptions())
        backend.load(request, autoplay)
    }
}
