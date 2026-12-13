package com.example.rideassistant.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.text.TextUtils
import android.view.View
import android.widget.RemoteViews
import com.example.rideassistant.R
import com.example.rideassistant.domain.RideSnapshot
import com.example.rideassistant.media.MusicPlayer
import com.example.rideassistant.media.Transport
import java.util.Locale

/** Fuel numbers the notification shows. Null range means no tank level is tracked. */
data class FuelLine(val rangeKm: Int?, val needsRefill: Boolean)

/** Earbud line inputs. */
data class AudioLine(val name: String, val budsConnected: Boolean, val budsMode: Int)

/**
 * The foreground ride notification. Compose cannot draw in a notification, so the XML
 * `RemoteViews` stay. Built from the same [RideSnapshot] the screens read.
 */
class RideNotification(
    private val context: Context,
    private val rideId: Long,
    private val serviceClass: Class<*>,
    private val launch: () -> Intent?,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val open: PendingIntent? = launch()?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        ?.let { PendingIntent.getActivity(context, ID, it, PendingIntent.FLAG_IMMUTABLE) }

    init {
        val channel = NotificationChannel(CHANNEL, "Live ride updates", NotificationManager.IMPORTANCE_HIGH)
        channel.setSound(null, null)
        manager.createNotificationChannel(channel)
    }

    /** True when the rider can see it, so the one-second refresh is worth doing. */
    fun visible(): Boolean = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE

    fun update(snapshot: RideSnapshot?, fuel: FuelLine, line: AudioLine, player: MediaController?, headphones: Boolean) {
        manager.notify(ID, build(snapshot, fuel, line, player, headphones))
    }

    fun build(snapshot: RideSnapshot?, fuel: FuelLine, line: AudioLine, player: MediaController?, headphones: Boolean): Notification {
        val fix = snapshot?.lastFixMs ?: -1L
        val started = snapshot?.rideStartWallMs ?: 0L
        val now = SystemClock.elapsedRealtime()
        val fresh = fix >= rideId && now - fix <= 3000
        val number = if (fresh) Math.round(snapshot?.speedKmh?.toFloat() ?: 0f).toString() else "—"
        val speed = "$number km/h"
        val status = when {
            fix < rideId -> "Waiting for GPS"
            !fresh -> "GPS lost"
            started == 0L -> "Waiting to move"
            else -> "Live ride"
        }
        val heading = "Ride · " + if (fresh && started > 0) speed else status
        val distance = String.format(Locale.getDefault(), "%.2f km", snapshot?.distanceKm?.toFloat() ?: 0f)
        val summary = distance + (fuel.rangeKm?.let { " · Fuel $it km left" } ?: "")
        val refill = fuel.rangeKm != null && fuel.needsRefill
        val averages = "Avg " + Math.round(snapshot?.averageKmh?.toFloat() ?: 0f) + " · Max " +
            Math.round(snapshot?.topKmh?.toFloat() ?: 0f) + " km/h"
        var audioStatus = earbudStatus(line)
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (maximum > 0) {
            audioStatus += " · Vol " + Math.round(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / maximum) + "%"
        }
        val compact = RemoteViews(context.packageName, R.layout.ride_notification_compact)
        compact.setTextViewText(R.id.ride_compact_speed, if (fresh) speed else number)
        compact.setTextViewText(R.id.ride_compact_details, (if (fresh && started > 0) "" else "$status\n") + summary)
        val expanded = RemoteViews(context.packageName, R.layout.ride_notification_expanded)
        expanded.setTextViewText(R.id.ride_expanded_speed, number)
        expanded.setTextViewText(R.id.ride_expanded_status, status)
        val elapsed = if (started > 0) Math.max(0, System.currentTimeMillis() - started) else 0
        expanded.setChronometer(R.id.ride_expanded_time, now - elapsed, null, started > 0)
        expanded.setTextViewText(R.id.ride_expanded_distance, summary + if (refill) " · Refill soon" else "")
        if (refill) expanded.setTextColor(R.id.ride_expanded_distance, REFILL_COLOR)
        expanded.setTextViewText(R.id.ride_expanded_stats, averages)
        expanded.setViewVisibility(R.id.ride_expanded_stats, if (started > 0) View.VISIBLE else View.GONE)
        expanded.setTextViewText(R.id.ride_expanded_audio, audioStatus)
        expanded.setViewVisibility(R.id.ride_expanded_track, View.GONE)
        val notice = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ride_notification_icon)
            .setColor(ACCENT_COLOR).setCategory(Notification.CATEGORY_NAVIGATION)
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentTitle(heading).setContentText(summary)
            .setShowWhen(started > 0)
        if (started > 0) notice.setWhen(started).setUsesChronometer(true)
        if (Build.VERSION.SDK_INT >= 31) notice.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (player != null && headphones) {
            val track = player.metadata?.description
            if (track != null && !TextUtils.isEmpty(track.title)) {
                var trackLine = MusicPlayer.labelFor(context, player.packageName) + " · " + track.title
                if (!TextUtils.isEmpty(track.subtitle)) trackLine += " · " + track.subtitle
                expanded.setTextViewText(R.id.ride_expanded_track, trackLine)
                expanded.setViewVisibility(R.id.ride_expanded_track, View.VISIBLE)
                notice.setContentText(summary + " · " + track.title)
            }
            addMediaActions(notice, player.playbackState)
        }
        return notice.setCustomContentView(compact).setCustomHeadsUpContentView(compact)
            .setCustomBigContentView(expanded).setStyle(Notification.DecoratedCustomViewStyle()).build()
    }

    private fun earbudStatus(line: AudioLine): String {
        if (!line.budsConnected) return line.name.ifEmpty { "No earbuds connected" }
        return line.name + when (line.budsMode) {
            8 -> " · ANC"
            1 -> " · Normal"
            2 -> " · Transparency"
            else -> ""
        }
    }

    private fun addMediaActions(notice: Notification.Builder, state: PlaybackState?) {
        if (state == null) return
        val actions = state.actions
        val playing = Transport.isPlaying(state)
        if (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L) {
            addAction(notice, Transport.PREVIOUS, android.R.drawable.ic_media_previous, "Previous")
        }
        val playPause = PlaybackState.ACTION_PLAY_PAUSE or
            if (playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
        if (actions and playPause != 0L) {
            addAction(
                notice, if (playing) Transport.PAUSE else Transport.PLAY,
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Play",
            )
        }
        if (actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L) {
            addAction(notice, Transport.NEXT, android.R.drawable.ic_media_next, "Next")
        }
    }

    private fun addAction(notice: Notification.Builder, command: String, icon: Int, label: String) {
        val intent = Intent(context, serviceClass).setAction(command).putExtra(RIDE_ID, rideId)
        val action = PendingIntent.getService(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notice.addAction(Notification.Action.Builder(Icon.createWithResource(context, icon), label, action).build())
    }

    companion object {
        const val ID = 9
        const val RIDE_ID = "notification_ride"
        private const val CHANNEL = "gps_ride_priority"
        private const val ACCENT_COLOR = 0xff30f2e4.toInt()
        private const val REFILL_COLOR = 0xffff8079.toInt()
    }
}
