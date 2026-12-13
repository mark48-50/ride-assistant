package com.example.rideassistant.service

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.rideassistant.media.AudioUri
import com.example.rideassistant.media.LocalSession

/**
 * Plays one audio file the rider picked, as a Media3 session service with ExoPlayer (audio
 * focus, pause when headphones are unplugged, media notification). Foreground type
 * `mediaPlayback`. Only `content://` URIs from the system picker are accepted; anything else
 * is refused, and a persistable read grant is requested for the one that is.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class LocalPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var player: ExoPlayer? = null

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val action = intent?.action
        val uri = intent?.data
        if (action == LOAD) {
            if (AudioUri.accepts(uri)) {
                load(uri!!)
            } else {
                refuse()
            }
        } else if (player == null) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun refuse() {
        Toast.makeText(this, "Couldn’t play this audio file", Toast.LENGTH_SHORT).show()
        if (player == null) stopSelf()
    }

    private fun load(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The provider did not offer a persistable grant; the temporary one still works now.
        }
        val exo = player ?: ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build().also { created ->
                player = created
                session = MediaSession.Builder(this, created).build().also { LocalSession.token = it.platformToken }
                created.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) stopSelf()
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        Toast.makeText(this@LocalPlaybackService, "Couldn’t play this audio file", Toast.LENGTH_SHORT).show()
                        stopSelf()
                    }
                })
            }
        val item = MediaItem.Builder().setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(displayName(uri)).build()).build()
        exo.setMediaItem(item)
        exo.prepare()
        exo.play()
    }

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotEmpty() }?.let { return it }
            }
        } catch (_: RuntimeException) {
            // Some document providers serve the data without reporting a display name.
        }
        return "Local audio"
    }

    override fun onDestroy() {
        LocalSession.token = null
        session?.release()
        player?.release()
        session = null
        player = null
        super.onDestroy()
    }

    companion object {
        const val LOAD = "com.example.rideassistant.LOAD_AUDIO"
    }
}
