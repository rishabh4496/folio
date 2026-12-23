package com.folio.feature.player.engine

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Foreground playback service exposing the session registered by [Media3VideoEngine]. The engine
 * owns the player and session; this service only keeps the same session available to Android's
 * background media controls.
 */
class FolioMediaSessionService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        mediaSession = FolioPlayerSessionRegistry.current()
        if (mediaSession == null) stopSelf()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession = null
        super.onDestroy()
    }
}
