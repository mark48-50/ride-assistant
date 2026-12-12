package com.example.rideassistant.ui

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.ImageDecoder
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.rideassistant.data.RideSessionRepository
import com.example.rideassistant.media.ArtworkFetcher
import com.example.rideassistant.media.ArtworkOpener
import com.example.rideassistant.media.ArtworkResponse
import com.example.rideassistant.media.HostResolver
import com.example.rideassistant.media.MusicAccessService
import com.example.rideassistant.media.MusicPlayer
import com.example.rideassistant.media.Transport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.nio.ByteBuffer
import javax.net.ssl.HttpsURLConnection

/** What the now-playing card shows. Position is read on demand, not stored, so it never recomposes. */
@Immutable
data class NowPlayingUi(
    val musicEnabled: Boolean = false,
    val hasAccess: Boolean = false,
    val hasController: Boolean = false,
    val heading: String = "Connect earbuds for music controls",
    val title: String = "Music",
    val artist: String = "",
    val source: String = "Choose player",
    val artwork: ImageBitmap? = null,
    val pausable: Boolean = false,
    val canPlayPause: Boolean = true,
    val canPrevious: Boolean = false,
    val canNext: Boolean = false,
    val durationMs: Long = -1,
    val canSeek: Boolean = false,
)

/** Notification-listener access, with the platform's own check. */
object MusicAccess {
    fun granted(context: Context): Boolean {
        val component = ComponentName(context, MusicAccessService::class.java)
        if (Build.VERSION.SDK_INT >= 27) {
            return context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component)
        }
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        return enabled.split(":").any { ComponentName.unflattenFromString(it) == component }
    }
}

/**
 * Follows the music app the rider chose (or the active one) and exposes it as [ui]. Everything
 * the platform delivers arrives on the main thread. Artwork loads and decodes off it.
 */
class NowPlayingController(
    private val context: Context,
    private val music: MusicPlayer,
    private val session: RideSessionRepository,
    private val scope: CoroutineScope,
    private val selectedPackage: () -> String,
) {
    private val main = Handler(Looper.getMainLooper())
    private val state = MutableStateFlow(NowPlayingUi())
    val ui: StateFlow<NowPlayingUi> = state.asStateFlow()

    private var controller: MediaController? = null
    private var callback: MediaController.Callback? = null
    private var observing: Job? = null
    private var artwork: Job? = null
    private var musicEnabled = false
    private var localToken: Any? = null
    private val fetcher = ArtworkFetcher(
        HostResolver { InetAddress.getAllByName(it).toList() },
        ArtworkOpener { url, timeout -> open(url, timeout) },
    )

    fun start() {
        if (observing != null) return
        observing = scope.launch(Dispatchers.Main) {
            music.sessionFlow.catch { emit(emptyList()) }.collect { select(it) }
        }
    }

    fun stop() {
        observing?.cancel()
        observing = null
        unbind()
    }

    fun setMusicEnabled(enabled: Boolean) {
        if (musicEnabled == enabled) return
        musicEnabled = enabled
        render(controller?.playbackState)
    }

    /** The app's own local session appears after the local player starts. Re-select when it does. */
    fun refreshLocalSession() {
        val token = com.example.rideassistant.media.LocalSession.token
        if (token != localToken) select(music.sessions())
    }

    fun selectedChanged() = select(music.sessions())

    private fun select(active: List<MediaController>) {
        localToken = com.example.rideassistant.media.LocalSession.token
        val current = MusicPlayer.pickCurrent(active, selectedPackage(), { it.packageName }) {
            val s = it.playbackState?.state
            s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
        }
        if (current != null) {
            if (controller?.sessionToken != current.sessionToken) bind(current)
            return
        }
        unbind()
        showUnavailable()
    }

    private fun bind(next: MediaController) {
        unbind()
        controller = next
        val cb = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) { if (next === controller || next.sessionToken == controller?.sessionToken) track(metadata) }
            override fun onPlaybackStateChanged(playback: PlaybackState?) { if (next.sessionToken == controller?.sessionToken) render(playback) }
            override fun onSessionDestroyed() { if (next.sessionToken == controller?.sessionToken) select(music.sessions()) }
        }
        callback = cb
        next.registerCallback(cb, main)
        state.value = state.value.copy(source = music.label(next.packageName), hasController = true, hasAccess = true)
        track(next.metadata)
        render(next.playbackState)
    }

    private fun unbind() {
        controller?.let { c -> callback?.let { c.unregisterCallback(it) } }
        controller = null
        callback = null
        artwork?.cancel()
        artwork = null
        state.value = state.value.copy(artwork = null, durationMs = -1, hasController = false)
    }

    private fun showUnavailable() {
        val selected = selectedPackage()
        val local = selected == context.packageName
        val app = if (local) "Local audio" else if (selected.isEmpty()) "" else music.label(selected)
        state.value = state.value.copy(
            hasAccess = MusicAccess.granted(context),
            source = app.ifEmpty { "Choose player" },
            title = app.ifEmpty { "Music" },
            artist = if (local) "Choose an audio file." else if (app.isEmpty()) "Play a file or start a track in your music app." else "Start a track in $app",
        )
        render(null)
    }

    private fun track(metadata: MediaMetadata?) {
        artwork?.cancel()
        val description = metadata?.description
        val title = description?.title
        var performer: CharSequence? = metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST)
        if (performer.isNullOrEmpty() && description != null) performer = description.subtitle
        val app = controller?.let { music.label(it.packageName) } ?: ""
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: -1L
        val cover = description?.iconBitmap
        state.value = state.value.copy(
            title = if (title.isNullOrEmpty()) app else title.toString(),
            artist = performer?.toString() ?: "",
            durationMs = if (duration > 0) duration else -1,
            artwork = cover?.asImageBitmap(),
        )
        if (cover == null) loadArtwork(description?.iconUri)
    }

    private fun render(playback: PlaybackState?) {
        val actions = playback?.actions ?: 0L
        val pause = shouldPause(playback)
        val has = controller != null
        val now = state.value
        state.value = now.copy(
            musicEnabled = musicEnabled,
            heading = if (musicEnabled) "Now playing" else "Connect earbuds for music controls",
            pausable = pause,
            canPlayPause = !has || (actions and (PlaybackState.ACTION_PLAY_PAUSE or
                (if (pause) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY))) != 0L,
            canPrevious = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
            canNext = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
            canSeek = actions and PlaybackState.ACTION_SEEK_TO != 0L,
        )
    }

    /** Where the track is now, in milliseconds, or 0. */
    fun positionMs(): Long {
        val s = controller?.playbackState ?: return 0
        var position = s.position
        if (s.state == PlaybackState.STATE_PLAYING) {
            position += ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
        }
        val duration = state.value.durationMs
        return if (duration > 0) position.coerceIn(0, duration) else 0
    }

    fun seekTo(ms: Long) {
        if (!ready()) return
        controller?.transportControls?.seekTo(ms)
    }

    private fun ready() = musicEnabled

    fun previous() = control { session.userControl(); controller?.transportControls?.skipToPrevious() }
    fun next() = control { session.userControl(); controller?.transportControls?.skipToNext() }

    /** Returns true when there is no player yet and the rider should pick an audio file. */
    fun togglePlayback(): Boolean {
        if (!ready()) return false
        session.userControl()
        val c = controller ?: return true
        val playback = c.playbackState ?: return false
        val actions = playback.actions
        val pause = shouldPause(playback)
        if (pause && actions and PlaybackState.ACTION_PAUSE != 0L) c.transportControls.pause()
        else if (!pause && actions and PlaybackState.ACTION_PLAY != 0L) c.transportControls.play()
        else if (actions and PlaybackState.ACTION_PLAY_PAUSE != 0L) {
            val code = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            c.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            c.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        return false
    }

    private fun control(block: () -> Unit) { if (ready() && controller != null) block() }

    private fun loadArtwork(uri: Uri?) {
        if (uri == null) return
        artwork = scope.launch(Dispatchers.IO) {
            val bitmap = try {
                val size = (112 * context.resources.displayMetrics.density).toInt()
                decodeArtwork(uri, size)
            } catch (_: IOException) { return@launch } catch (_: IllegalArgumentException) { return@launch } catch (_: SecurityException) { return@launch }
            if (bitmap == null) return@launch
            withContext(Dispatchers.Main) { state.value = state.value.copy(artwork = bitmap.asImageBitmap()) }
        }
    }

    /** Decodes artwork from a content, resource or https uri, scaled to about [size] pixels. Null when it cannot be read. */
    private fun decodeArtwork(uri: Uri, size: Int): android.graphics.Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            val source = when (uri.scheme) {
                "content", "android.resource" -> ImageDecoder.createSource(context.contentResolver, uri)
                "https" -> fetcher.fetch(uri.toString())?.let { ImageDecoder.createSource(ByteBuffer.wrap(it)) }
                else -> null
            } ?: return null
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val longest = Math.max(info.size.width, info.size.height)
                decoder.setTargetSampleSize(Math.max(1, longest / size))
            }
        }
        // Android 8.0 and 8.1 have no ImageDecoder: read the bytes, then sample down.
        val bytes = when (uri.scheme) {
            "content", "android.resource" -> context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            "https" -> fetcher.fetch(uri.toString())
            else -> null
        } ?: return null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = Math.max(1, Math.max(bounds.outWidth, bounds.outHeight) / size)
        }
        return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun open(url: String, timeoutMs: Int): ArtworkResponse {
        val connection = java.net.URL(url).openConnection() as HttpsURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = timeoutMs
        connection.readTimeout = timeoutMs
        return object : ArtworkResponse {
            override val status: Int get() = connection.responseCode
            override val contentType: String? get() = connection.contentType
            override val body get() = connection.inputStream
            override fun close() = connection.disconnect()
        }
    }

    companion object {
        fun shouldPause(playback: PlaybackState?) = playback != null && playback.state in setOf(
            PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
        )

        /** Stops the transport command constants being flagged unused. */
        val commands = listOf(Transport.PREVIOUS, Transport.PLAY, Transport.PAUSE, Transport.NEXT)
    }
}
