package com.example.rideassistant.service

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.HandlerThread
import android.os.SystemClock
import com.example.rideassistant.domain.Fix

/** Where GPS fixes come from. The real one is the platform provider; tests supply their own. */
interface LocationSource {
    /** Start delivering fixes to [onFix] on any thread. [onError] is called once if GPS cannot start. */
    fun start(onFix: (Fix) -> Unit, onError: (String) -> Unit)
    fun stop()
}

/**
 * `GPS_PROVIDER`, every 500 ms, no minimum distance. Fixes are delivered on a dedicated
 * `ride-gps` thread, never the main looper.
 */
class PlatformLocationSource(context: Context) : LocationSource {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var thread: HandlerThread? = null
    private var listener: LocationListener? = null

    @SuppressLint("MissingPermission") // The caller only starts a ride after the permission check.
    override fun start(onFix: (Fix) -> Unit, onError: (String) -> Unit) {
        val gpsThread = HandlerThread(THREAD_NAME).also { it.start() }
        thread = gpsThread
        val callback = object : LocationListener {
            override fun onLocationChanged(location: Location) = onFix(toFix(location))
        }
        listener = callback
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, MIN_TIME_MS, 0f, callback, gpsThread.looper)
        } catch (_: SecurityException) {
            onError("GPS unavailable")
        } catch (_: IllegalArgumentException) {
            onError("GPS unavailable")
        }
    }

    override fun stop() {
        listener?.let { manager.removeUpdates(it) }
        listener = null
        thread?.quitSafely()
        thread = null
    }

    companion object {
        const val THREAD_NAME = "ride-gps"
        const val MIN_TIME_MS = 500L

        fun toFix(location: Location) = Fix(
            elapsedRealtimeMs = location.elapsedRealtimeNanos / 1_000_000L,
            arrivalMs = SystemClock.elapsedRealtime(),
            speedMps = location.speed,
            hasSpeed = location.hasSpeed(),
            speedAccuracyMps = if (location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond else null,
            accuracyM = if (location.hasAccuracy()) location.accuracy else null,
            latitude = location.latitude,
            longitude = location.longitude,
        )
    }
}
