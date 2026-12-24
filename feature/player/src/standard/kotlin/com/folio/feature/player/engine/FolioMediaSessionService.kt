package com.folio.feature.player.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationCompat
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
        if (mediaSession == null) {
            // Satisfy startForegroundService() contract before stopping when raced with release().
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = getSystemService(NotificationManager::class.java)
                manager?.createNotificationChannel(
                    NotificationChannel(FALLBACK_CHANNEL_ID, "Playback", NotificationManager.IMPORTANCE_LOW),
                )
            }
            val notification: Notification = NotificationCompat.Builder(this, FALLBACK_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Playback stopping")
                .setOngoing(false)
                .build()
            runCatching { startForeground(FALLBACK_NOTIFICATION_ID, notification) }
            stopSelf()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        // Restrict session access to our own app or system media controllers.
        val trusted = controllerInfo.packageName == packageName || controllerInfo.isTrusted
        return if (trusted) mediaSession else null
    }

    override fun onDestroy() {
        mediaSession = null
        super.onDestroy()
    }

    private companion object {
        const val FALLBACK_CHANNEL_ID = "folio_playback_fallback"
        const val FALLBACK_NOTIFICATION_ID = 41001
    }
}
