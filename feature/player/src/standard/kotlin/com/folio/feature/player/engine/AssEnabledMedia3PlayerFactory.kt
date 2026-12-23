package com.folio.feature.player.engine

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import io.github.peerless2012.ass.media.AssHandlerConfig
import io.github.peerless2012.ass.media.kt.buildWithAssSupport
import io.github.peerless2012.ass.media.type.AssRenderType

/** Loaded only by the 64-bit path, where the optional libass JNI artifacts are packaged. */
@androidx.annotation.OptIn(UnstableApi::class)
internal object AssEnabledMedia3PlayerFactory {
    fun build(
        builder: ExoPlayer.Builder,
        context: Context,
        dataSourceFactory: DataSource.Factory,
        renderersFactory: DefaultRenderersFactory,
    ): ExoPlayer =
        builder.buildWithAssSupport(
            context = context,
            renderType = AssRenderType.EFFECTS_OPEN_GL,
            config = AssHandlerConfig(cacheSize = ASS_CACHE_SIZE_MB, maxRenderPixels = ASS_MAX_RENDER_PIXELS),
            dataSourceFactory = dataSourceFactory,
            renderersFactory = renderersFactory,
        )

    private const val ASS_CACHE_SIZE_MB = 48
    private const val ASS_MAX_RENDER_PIXELS = 2_073_600
}
