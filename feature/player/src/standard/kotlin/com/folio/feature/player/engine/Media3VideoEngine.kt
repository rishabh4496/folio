package com.folio.feature.player.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.view.Surface
import androidx.media3.cast.CastPlayer
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Call

/** Media3 implementation using the application's shared OkHttp call factory. */
@androidx.annotation.OptIn(UnstableApi::class, ExperimentalApi::class)
class Media3VideoEngine(
    context: Context,
    callFactory: Call.Factory,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : VideoPlayerEngine {
    private val appContext = context.applicationContext
    private val httpDataSourceFactory = OkHttpDataSource.Factory(callFactory)
    private val assDataSourceFactory =
        AssNulSanitizingDataSource.Factory(
            androidx.media3.datasource.DefaultDataSource.Factory(appContext, httpDataSourceFactory),
        )
    private val localPlayer: ExoPlayer
    private val castPlayer: CastPlayer?
    private val player: Player
    private val mediaSession: MediaSession
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val mutableState = MutableStateFlow(VideoPlaybackSnapshot())
    private val pollJob: Job
    private var released = false
    private var serviceStarted = false
    private var timestamps = VideoTimestampMetadata()

    override val state: StateFlow<VideoPlaybackSnapshot> = mutableState.asStateFlow()
    override val media3Player: Player?
        get() = player.takeUnless { released }

    private val listener =
        object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) = publishSnapshot()

            override fun onIsPlayingChanged(isPlaying: Boolean) = publishSnapshot()

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) = publishSnapshot()

            override fun onPlayerError(error: PlaybackException) {
                val failure = VideoPlaybackFailure(error.errorCode, error.errorCodeName, error.message)
                publishSnapshot(failure)
            }

            override fun onTracksChanged(tracks: Tracks) = publishSnapshot()
        }

    init {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "Create Media3VideoEngine on the main thread so its player uses the main application looper"
        }
        val renderersFactory = DefaultRenderersFactory(appContext).setEnableDecoderFallback(true)
        val playerBuilder = ExoPlayer.Builder(appContext).experimentalSetDynamicSchedulingEnabled(true)
        localPlayer =
            if (Process.is64Bit()) {
                AssEnabledMedia3PlayerFactory.build(playerBuilder, appContext, assDataSourceFactory, renderersFactory)
            } else {
                playerBuilder
                    .setRenderersFactory(renderersFactory)
                    .setMediaSourceFactory(
                        DefaultMediaSourceFactory(appContext).setDataSourceFactory(assDataSourceFactory),
                    ).build()
            }
        castPlayer =
            runCatching {
                CastPlayer.Builder(appContext)
                    .setLocalPlayer(localPlayer)
                    .build()
            }.getOrNull()
        player = castPlayer ?: localPlayer
        player.addListener(listener)
        mediaSession = MediaSession.Builder(appContext, player).build()
        try {
            FolioPlayerSessionRegistry.register(mediaSession)
        } catch (error: Throwable) {
            player.removeListener(listener)
            mediaSession.release()
            (castPlayer ?: localPlayer).release()
            throw error
        }
        pollJob =
            scope.launch {
                while (isActive) {
                    publishSnapshot()
                    delay(POSITION_POLL_INTERVAL_MS)
                }
            }
    }

    override suspend fun load(request: VideoPlaybackRequest, autoplay: Boolean) {
        withContext(mainDispatcher) {
            ensureOpen()
            val mediaUri = request.url.toMediaUri("media")
            timestamps = request.timestamps
            assDataSourceFactory.setAssUris(
                request.subtitles
                    .filter { subtitle -> subtitle.isAssSubtitle() }
                    .map { subtitle -> subtitle.url.toMediaUri("subtitle").toString() },
            )
            val subtitleConfigurations =
                request.subtitles.map { subtitle ->
                    MediaItem.SubtitleConfiguration.Builder(subtitle.url.toMediaUri("subtitle"))
                        .setMimeType(subtitle.mimeType)
                        .setLanguage(subtitle.language)
                        .setLabel(subtitle.label)
                        .setSelectionFlags(subtitle.selectionFlags)
                        .setRoleFlags(subtitle.roleFlags)
                        .build()
                }

            val timestampExtras =
                Bundle().apply {
                    putLong(EXTRA_RESUME_POSITION_MS, request.timestamps.resumePositionMs.coerceAtLeast(0L))
                    request.timestamps.presentationStartTimeEpochMs?.let {
                        putLong(EXTRA_PRESENTATION_START_EPOCH_MS, it)
                    }
                }
            val metadataBuilder = MediaMetadata.Builder().setExtras(timestampExtras)
            request.title?.let(metadataBuilder::setTitle)
            request.artist?.let(metadataBuilder::setArtist)

            val mediaItemBuilder =
                MediaItem.Builder()
                    .setUri(mediaUri)
                    .setMediaMetadata(metadataBuilder.build())
                    .setSubtitleConfigurations(subtitleConfigurations)
            request.mimeType?.takeIf(String::isNotBlank)?.let(mediaItemBuilder::setMimeType)

            // A single player owns one active item, so replacing the request properties before
            // setMediaItem safely applies these headers to its subsequent HTTP requests.
            httpDataSourceFactory.setDefaultRequestProperties(request.headers.toMap())
            player.setMediaItem(mediaItemBuilder.build())
            player.seekTo(request.timestamps.resumePositionMs.coerceAtLeast(0L))
            player.playWhenReady = autoplay
            player.prepare()
            if (autoplay) startMediaSessionService()
            publishSnapshot(null)
        }
    }

    override suspend fun play() {
        withContext(mainDispatcher) {
            ensureOpen()
            player.play()
            startMediaSessionService()
            publishSnapshot()
        }
    }

    override suspend fun pause() {
        withContext(mainDispatcher) {
            ensureOpen()
            player.pause()
            publishSnapshot()
        }
    }

    override suspend fun seekTo(positionMs: Long) {
        require(positionMs >= 0L) { "positionMs must be non-negative" }
        withContext(mainDispatcher) {
            ensureOpen()
            player.seekTo(positionMs)
            publishSnapshot()
        }
    }

    override suspend fun setPlaybackSpeed(speed: Float) {
        require(speed.isFinite()) { "speed must be finite" }
        val clampedSpeed = speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
        withContext(mainDispatcher) {
            ensureOpen()
            player.setPlaybackSpeed(clampedSpeed)
            publishSnapshot()
        }
    }

    override suspend fun selectTrack(trackId: String?, type: VideoTrackType) {
        withContext(mainDispatcher) {
            ensureOpen()
            val media3Type = type.toMedia3TrackType()
            val parameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(media3Type)
            if (trackId == null) {
                parameters.setTrackTypeDisabled(media3Type, true)
            } else {
                val segments = trackId.split(':')
                require(segments.size == 3 && segments[0] == type.name) { "Unknown track id: $trackId" }
                val groupIndex = segments[1].toIntOrNull() ?: error("Invalid track group in $trackId")
                val trackIndex = segments[2].toIntOrNull() ?: error("Invalid track index in $trackId")
                val group = player.currentTracks.groups.getOrNull(groupIndex)
                    ?: error("Track group $groupIndex is no longer available")
                require(group.type == media3Type && trackIndex in 0 until group.length) {
                    "Track $trackId is no longer available"
                }
                parameters
                    .setTrackTypeDisabled(media3Type, false)
                    .addOverride(TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex)))
            }
            player.trackSelectionParameters = parameters.build()
            publishSnapshot()
        }
    }

    override suspend fun setVideoSurface(surface: Surface?) {
        withContext(mainDispatcher) {
            ensureOpen()
            player.setVideoSurface(surface)
        }
    }

    override suspend fun stop() {
        withContext(mainDispatcher) {
            ensureOpen()
            player.stop()
            publishSnapshot(null)
        }
    }

    override suspend fun release() {
        withContext(NonCancellable + mainDispatcher) {
            if (released) return@withContext
            released = true
            pollJob.cancel()
            player.removeListener(listener)
            player.setVideoSurface(null)
            FolioPlayerSessionRegistry.unregister(mediaSession)
            val activeCastPlayer = castPlayer
            if (activeCastPlayer != null) {
                activeCastPlayer.release()
            } else {
                localPlayer.release()
            }
            mediaSession.release()
            if (serviceStarted) {
                appContext.stopService(Intent(appContext, FolioMediaSessionService::class.java))
                serviceStarted = false
            }
            mutableState.value = mutableState.value.copy(phase = VideoPlaybackPhase.RELEASED, isPlaying = false)
            scope.cancel()
        }
    }

    private fun ensureOpen() {
        check(!released) { "Media3VideoEngine has already been released" }
    }

    private fun publishSnapshot(failure: VideoPlaybackFailure? = mutableState.value.failure) {
        if (released) return
        val phase =
            when (player.playbackState) {
                Player.STATE_BUFFERING -> VideoPlaybackPhase.BUFFERING
                Player.STATE_READY -> if (failure == null) VideoPlaybackPhase.READY else VideoPlaybackPhase.ERROR
                Player.STATE_ENDED -> VideoPlaybackPhase.ENDED
                else -> if (failure == null) VideoPlaybackPhase.IDLE else VideoPlaybackPhase.ERROR
            }
        mutableState.value =
            VideoPlaybackSnapshot(
                phase = phase,
                isPlaying = player.isPlaying,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
                durationMs = player.duration.takeUnless { it == C.TIME_UNSET }?.coerceAtLeast(0L),
                playbackSpeed = player.playbackParameters.speed,
                mediaUrl = player.currentMediaItem?.localConfiguration?.uri?.toString(),
                introEndMs = timestamps.introEndMs,
                creditsStartMs = timestamps.creditsStartMs,
                tracks = player.currentTracks.toVideoTrackInfo(),
                failure = failure,
            )
    }

    private fun startMediaSessionService() {
        if (serviceStarted) return
        val intent = Intent(appContext, FolioMediaSessionService::class.java)
        appContext.startForegroundService(intent)
        serviceStarted = true
    }

    private fun String.toMediaUri(label: String): Uri {
        require(isNotBlank()) { "$label URL must not be blank" }
        val uri = Uri.parse(this)
        require(!uri.scheme.isNullOrBlank()) { "$label URL must include a URI scheme" }
        return uri
    }

    private companion object {
        const val POSITION_POLL_INTERVAL_MS = 250L
        const val MIN_PLAYBACK_SPEED = 0.25f
        const val MAX_PLAYBACK_SPEED = 3f
        const val EXTRA_RESUME_POSITION_MS = "com.folio.player.resume_position_ms"
        const val EXTRA_PRESENTATION_START_EPOCH_MS = "com.folio.player.presentation_start_epoch_ms"
    }
}

private fun VideoSubtitleTrack.isAssSubtitle(): Boolean {
    val mime = mimeType.lowercase()
    val path = Uri.parse(url).path.orEmpty().lowercase()
    return mime.contains("ass") || mime.contains("ssa") || path.endsWith(".ass") || path.endsWith(".ssa")
}

private fun VideoTrackType.toMedia3TrackType(): Int =
    when (this) {
        VideoTrackType.AUDIO -> C.TRACK_TYPE_AUDIO
        VideoTrackType.VIDEO -> C.TRACK_TYPE_VIDEO
        VideoTrackType.TEXT -> C.TRACK_TYPE_TEXT
        VideoTrackType.OTHER -> C.TRACK_TYPE_UNKNOWN
    }

@androidx.annotation.OptIn(UnstableApi::class)
private fun Tracks.toVideoTrackInfo(): List<VideoTrackInfo> =
    groups.flatMapIndexed { groupIndex, group ->
        val type =
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> VideoTrackType.AUDIO
                C.TRACK_TYPE_VIDEO -> VideoTrackType.VIDEO
                C.TRACK_TYPE_TEXT -> VideoTrackType.TEXT
                else -> VideoTrackType.OTHER
            }
        (0 until group.length).map { trackIndex ->
            val format: Format = group.getTrackFormat(trackIndex)
            VideoTrackInfo(
                id = "${type.name}:$groupIndex:$trackIndex",
                type = type,
                label = format.label,
                language = format.language,
                mimeType = format.sampleMimeType,
                selected = group.isTrackSelected(trackIndex),
                supported = group.isTrackSupported(trackIndex),
                bitrate = format.bitrate,
                width = format.width,
                height = format.height,
            )
        }
    }
