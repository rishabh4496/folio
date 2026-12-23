package com.folio.feature.player.engine

import androidx.media3.session.MediaSession

/** Process-local handoff so the service and the UI expose the exact same player/session. */
internal object FolioPlayerSessionRegistry {
    @Volatile
    private var activeSession: MediaSession? = null

    fun register(session: MediaSession) {
        synchronized(this) {
            check(activeSession == null || activeSession === session) {
                "Only one Folio MediaSession can be active in this process"
            }
            activeSession = session
        }
    }

    fun current(): MediaSession? = activeSession

    fun unregister(session: MediaSession) {
        synchronized(this) {
            if (activeSession === session) activeSession = null
        }
    }
}
