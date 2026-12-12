package com.example.rideassistant.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** The platform session token of the app's own local player, set by [com.example.rideassistant.service.LocalPlaybackService]. */
object LocalSession {
    @Volatile
    var token: MediaSession.Token? = null
}

/** Finds the music app to control. The selected package comes from settings. */
class MusicPlayer(context: Context, private val selectedPackage: () -> String) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(MediaSessionManager::class.java)
    private val access = ComponentName(app, MusicAccessService::class.java)

    /** Active sessions now. Empty until the rider grants notification access. */
    fun sessions(): List<MediaController> {
        val active = try {
            manager.getActiveSessions(access)
        } catch (_: SecurityException) {
            emptyList()
        }
        return withLocalSession(active)
    }

    /** Active sessions as they change. */
    val sessionFlow: Flow<List<MediaController>> = callbackFlow {
        val listener = MediaSessionManager.OnActiveSessionsChangedListener { trySend(withLocalSession(it ?: emptyList())) }
        try {
            manager.addOnActiveSessionsChangedListener(listener, access)
            trySend(sessions())
        } catch (_: SecurityException) {
            trySend(withLocalSession(emptyList()))
        }
        awaitClose { manager.removeOnActiveSessionsChangedListener(listener) }
    }

    fun current(): MediaController? = pickCurrent(sessions(), selectedPackage(), { it.packageName }) {
        val state = it.playbackState?.state
        state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    /** Supported players that are installed, plus any other app that has an active session. */
    fun options(): Map<String, String> {
        val apps = LinkedHashMap<String, String>()
        for (name in SUPPORTED) if (launchIntent(name) != null) apps.putIfAbsent(name, label(name))
        for (player in sessions()) {
            if (apps.containsKey(player.packageName)) apps[player.packageName] = label(player.packageName)
        }
        return apps
    }

    fun launchIntent(packageName: String): Intent? = app.packageManager.getLaunchIntentForPackage(packageName)

    fun label(packageName: String): String = labelFor(app, packageName)

    private fun withLocalSession(active: List<MediaController>): List<MediaController> {
        val token = LocalSession.token ?: return active
        if (active.any { token == it.sessionToken }) return active
        return active + MediaController(app, token)
    }

    companion object {
        val SUPPORTED = listOf(
            "com.kapp.youtube.final", "com.spotify.music", "com.google.android.apps.youtube.music",
            "com.google.android.youtube", "org.videolan.vlc", "com.google.android.music", "com.miui.player",
            "com.apple.android.music", "com.amazon.mp3", "com.soundcloud.android", "com.jio.media.jiobeats",
            "com.gaana", "com.bsbportal.music", "com.pandora.android", "deezer.android.app", "com.aspiro.tidal",
        )

        /** First session of the selected app, preferring one that is playing or buffering. */
        fun <T> pickCurrent(sessions: List<T>?, selected: String, packageOf: (T) -> String, active: (T) -> Boolean): T? {
            var first: T? = null
            if (sessions == null) return null
            for (player in sessions) {
                if (selected.isNotEmpty() && selected != packageOf(player)) continue
                if (first == null) first = player
                if (active(player)) return player
            }
            return first
        }

        fun labelFor(context: Context, packageName: String): String {
            val manager = context.packageManager
            return try {
                manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                when (packageName) {
                    "com.kapp.youtube.final" -> "YMusic"
                    "com.spotify.music" -> "Spotify"
                    "com.google.android.apps.youtube.music" -> "YouTube Music"
                    else -> packageName
                }
            }
        }
    }
}
