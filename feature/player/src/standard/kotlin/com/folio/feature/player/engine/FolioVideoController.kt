package com.folio.feature.player.engine

import android.view.Surface
import androidx.media3.common.Player
import kotlinx.coroutines.flow.StateFlow

/** App-facing facade that keeps Media3 types out of playback requests and state. */
class FolioVideoController(
    private val engine: VideoPlayerEngine,
) {
    val state: StateFlow<VideoPlaybackSnapshot>
        get() = engine.state

    val media3Player: Player?
        get() = engine.media3Player

    suspend fun load(
        url: String,
        mimeType: String? = null,
        headers: Map<String, String> = emptyMap(),
        subtitles: List<VideoSubtitleTrack> = emptyList(),
        timestamps: VideoTimestampMetadata = VideoTimestampMetadata(),
        title: String? = null,
        artist: String? = null,
        autoplay: Boolean = true,
    ) {
        engine.load(
            request =
                VideoPlaybackRequest(
                    url = url,
                    mimeType = mimeType,
                    headers = headers.toMap(),
                    subtitles = subtitles.toList(),
                    timestamps = timestamps,
                    title = title,
                    artist = artist,
                ),
            autoplay = autoplay,
        )
    }

    suspend fun load(request: VideoPlaybackRequest, autoplay: Boolean = true) = engine.load(request, autoplay)

    suspend fun play() = engine.play()

    suspend fun pause() = engine.pause()

    suspend fun seekTo(positionMs: Long) = engine.seekTo(positionMs)

    suspend fun setPlaybackSpeed(speed: Float) = engine.setPlaybackSpeed(speed)

    suspend fun selectTrack(trackId: String?, type: VideoTrackType) = engine.selectTrack(trackId, type)

    suspend fun skipToIntroEnd() = engine.skipToIntroEnd()

    suspend fun skipToCredits() = engine.skipToCredits()

    suspend fun attachSurface(surface: Surface?) = engine.setVideoSurface(surface)

    suspend fun stop() = engine.stop()

    /** Suspends until the engine has released its player resources. Safe to call repeatedly. */
    suspend fun release() = engine.release()
}
