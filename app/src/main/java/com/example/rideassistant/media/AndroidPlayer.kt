package com.example.rideassistant.media

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

/** [PlayerHandle] over a platform [MediaController]. Callbacks arrive on [handler]. */
class AndroidPlayer(
    val controller: MediaController,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : PlayerHandle {
    private var callback: MediaController.Callback? = null

    override val packageName: String get() = controller.packageName

    override fun state(): PlayState = when (controller.playbackState?.state) {
        null, PlaybackState.STATE_NONE -> PlayState.NONE
        PlaybackState.STATE_STOPPED -> PlayState.STOPPED
        PlaybackState.STATE_ERROR -> PlayState.ERROR
        PlaybackState.STATE_PAUSED -> PlayState.PAUSED
        PlaybackState.STATE_PLAYING -> PlayState.PLAYING
        else -> PlayState.OTHER
    }

    override fun trackKey(): String = trackKey(controller.metadata)

    override fun sameSession(other: PlayerHandle): Boolean =
        other is AndroidPlayer && controller.sessionToken == other.controller.sessionToken

    override fun play() = controller.transportControls.play()

    override fun pause() = Transport.control(controller, Transport.PAUSE)

    override fun sendPlayKey(): Boolean {
        val key = KeyEvent.KEYCODE_MEDIA_PLAY
        val sent = controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        return sent
    }

    override fun observe(listener: PlayerListener?) {
        callback?.let { controller.unregisterCallback(it) }
        callback = null
        if (listener == null) return
        val cb = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) = listener.onPlaybackStateChanged()
            override fun onMetadataChanged(metadata: MediaMetadata?) = listener.onMetadataChanged(trackKey(metadata))
            override fun onSessionDestroyed() = listener.onSessionDestroyed()
        }
        callback = cb
        controller.registerCallback(cb, handler)
    }

    private fun trackKey(metadata: MediaMetadata?): String {
        if (metadata == null) return ""
        val d = metadata.description
        return d.mediaId + "\n" + d.title
    }
}

/** Transport commands the notification and the ride send to a player. Port of `RideNotification.control`. */
object Transport {
    const val PREVIOUS = "com.example.rideassistant.PREVIOUS"
    const val PLAY = "com.example.rideassistant.PLAY"
    const val PAUSE = "com.example.rideassistant.PAUSE"
    const val NEXT = "com.example.rideassistant.NEXT"

    fun isPlaying(state: PlaybackState): Boolean = state.state in
        setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING)

    fun control(player: MediaController?, command: String) {
        val state = player?.playbackState ?: return
        val actions = state.actions
        val controls = player.transportControls
        when (command) {
            PREVIOUS -> if (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L) controls.skipToPrevious()
            NEXT -> if (actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L) controls.skipToNext()
            PLAY, PAUSE -> {
                val play = command == PLAY
                if (play == isPlaying(state)) return
                if (play && actions and PlaybackState.ACTION_PLAY != 0L) controls.play()
                else if (!play && actions and PlaybackState.ACTION_PAUSE != 0L) controls.pause()
                else if (actions and PlaybackState.ACTION_PLAY_PAUSE != 0L) {
                    val key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    player.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                    player.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, key))
                }
            }
        }
    }
}
