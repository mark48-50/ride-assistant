package com.example.rideassistant.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * The "Refill petrol soon" notification. One warning is shown and not repeated until the tank
 * is topped up (the ledger's `warned` flag). Port of `FuelTracking.checkReminder`.
 */
class FuelReminder(private val context: Context, private val repository: RideRepository) {
    suspend fun check(settings: FuelSettings) {
        val ledger = repository.currentLedger()
        if ((ledger.remainingL ?: -1f) < 0) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!FuelTracking.needsRefill(ledger, settings)) {
            if (ledger.warned) {
                repository.setWarned(false)
                manager.cancel(NOTIFICATION_ID)
            }
            return
        }
        if (ledger.warned || !manager.areNotificationsEnabled() || !hasPermission()) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Petrol reminders", NotificationManager.IMPORTANCE_DEFAULT),
        )
        if (manager.getNotificationChannel(CHANNEL).importance == NotificationManager.IMPORTANCE_NONE) return
        val km = Math.floor(FuelTracking.remainingRange(ledger, settings)).toInt()
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val open = launch?.let {
            PendingIntent.getActivity(
                context, NOTIFICATION_ID, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        manager.notify(
            NOTIFICATION_ID,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Refill petrol soon")
                .setContentText("$km km remaining")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
        repository.setWarned(true)
    }

    private fun hasPermission() =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val CHANNEL = "fuel_reminders"
        const val NOTIFICATION_ID = 10
    }
}
