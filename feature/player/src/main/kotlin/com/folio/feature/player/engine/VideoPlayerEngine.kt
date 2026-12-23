package com.folio.feature.player.engine

import android.view.Surface
import androidx.media3.common.Player
import kotlinx.coroutines.flow.StateFlow

/** Subtitle track supplied by the application boundary. */
data class VideoSubtitleTrack(
    val url: String,
    val mimeType: String,
    val language: String? = null,
    val label: String? = null,
    val selectionFlags: Int = 0,
    val roleFlags: Int = 0,
)

/** Timestamp values that should follow a media item across engine implementations. */
data class VideoTimestampMetadata(
    /** Resume position requested by the app, in milliseconds. */
    val resumePositionMs: Long = 0L,
    /** Original stream or recording timestamp, when the source provides one. */
    val presentationStartTimeEpochMs: Long? = null,
    /** Optional end position of the opening segment, in milliseconds. */
    val introEndMs: Long? = null,
    /** Optional start position of the closing credits, in milliseconds. */
    val creditsStartMs: Long? = null,
)

/** Input accepted at the app boundary without exposing a Media3 media item. */
data class VideoPlaybackRequest(
    val url: String,
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<VideoSubtitleTrack> = emptyList(),
    val timestamps: VideoTimestampMetadata = VideoTimestampMetadata(),
    val title: String? = null,
    val artist: String? = null,
)

enum class VideoPlaybackPhase {
    IDLE,
    BUFFERING,
    READY,
    ENDED,
    ERROR,
    RELEASED,
}

enum class VideoTrackType {
    AUDIO,
    VIDEO,
    TEXT,
    OTHER,
}

data class VideoTrackInfo(
    /** Stable within one loaded media item, formatted as `<type>:<group>:<track>`. */
    val id: String,
    val type: VideoTrackType,
    val label: String?,
    val language: String?,
    val mimeType: String?,
    val selected: Boolean,
    val supported: Boolean,
    val bitrate: Int,
    val width: Int,
    val height: Int,
)

data class VideoPlaybackFailure(
    val code: Int,
    val codeName: String,
    val message: String?,
)

/** Immutable playback state. Implementations keep their mutable flow private. */
data class VideoPlaybackSnapshot(
    val phase: VideoPlaybackPhase = VideoPlaybackPhase.IDLE,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long? = null,
    val playbackSpeed: Float = 1f,
    val mediaUrl: String? = null,
    val introEndMs: Long? = null,
    val creditsStartMs: Long? = null,
    val tracks: List<VideoTrackInfo> = emptyList(),
    val failure: VideoPlaybackFailure? = null,
)

/**
 * Stable player contract for feature and application code.
 *
 * Calls are suspending so implementations can marshal Media3 work to its application thread.
 * [release] completes only after player resources have been released and is safe to call more
 * than once.
 */
interface VideoPlayerEngine {
    val state: StateFlow<VideoPlaybackSnapshot>

    /** Media3 UI surface for implementations backed by Media3; null for other backends. */
    val media3Player: Player?
        get() = null

    suspend fun load(request: VideoPlaybackRequest, autoplay: Boolean = true)

    suspend fun play()

    suspend fun pause()

    suspend fun seekTo(positionMs: Long)

    suspend fun setPlaybackSpeed(speed: Float)

    /** Selects a track id from [VideoPlaybackSnapshot.tracks], or disables the given type if null. */
    suspend fun selectTrack(trackId: String?, type: VideoTrackType) = Unit

    /** Jumps to the optional intro end timestamp supplied with the current request. */
    suspend fun skipToIntroEnd() {
        state.value.introEndMs?.let { seekTo(it) }
    }

    /** Jumps to the optional credits timestamp supplied with the current request. */
    suspend fun skipToCredits() {
        state.value.creditsStartMs?.let { seekTo(it) }
    }

    suspend fun setVideoSurface(surface: Surface?)

    suspend fun stop()

    suspend fun release()
}
