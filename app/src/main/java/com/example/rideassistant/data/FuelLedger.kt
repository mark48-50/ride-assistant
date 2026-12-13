package com.example.rideassistant.data

import com.example.rideassistant.domain.FuelEstimate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The petrol tank as the app tracks it. Port of the state that `FuelTracking` kept in
 * SharedPreferences. Values stay `Float`, as they were in the preferences, so rounding behaves
 * the same.
 *
 * A null [remainingL] means the rider never entered a tank level, so nothing is tracked. A null
 * [refillAtMs] means there is no refill baseline yet.
 */
data class FuelLedger(
    val remainingL: Float? = null,
    val capacityL: Float? = null,
    val lastRefillL: Float = 0f,
    val refillAtMs: Long? = null,
    val kmSinceRefill: Float = 0f,
    val litresSinceRefill: Float = 0f,
    val warned: Boolean = false,
)

/** Fuel settings the rider can change. Defaults are the Java ones. */
data class FuelSettings(
    val economyKmpl: Float = FuelEstimate.DEFAULT_ECONOMY,
    val fastKmpl: Float = FuelEstimate.DEFAULT_FAST,
    val pricePerL: Float = FuelEstimate.DEFAULT_PRICE,
    val reminderKm: Float = FuelEstimate.DEFAULT_REMINDER_KM,
)

/** The riding since the last refill, read at the moment a new refill is logged. */
data class TankStretch(val km: Float, val estimatedLitres: Float)

/** One finished ride's contribution to the daily-usage maths. */
data class RideUsage(val startMs: Long, val endMs: Long, val distanceKm: Double)

/** Pure fuel bookkeeping, a port of the methods of `FuelTracking` that did not touch Android. */
object FuelTracking {
    const val FUEL_MODEL = 1
    private const val USAGE_WINDOW_DAYS = 7

    fun hasFullWeek(rides: List<RideUsage>, today: LocalDate, zone: ZoneId): Boolean {
        var earliest = Long.MAX_VALUE
        for (ride in rides) {
            if (ride.distanceKm > 0) earliest = Math.min(earliest, ride.startMs)
        }
        return earliest != Long.MAX_VALUE &&
            !Instant.ofEpochMilli(earliest).atZone(zone).toLocalDate()
                .plusDays((USAGE_WINDOW_DAYS - 1).toLong()).isAfter(today)
    }

    /** Distance ridden on the most recent riding day up to [today]. */
    fun averageDailyKm(rides: List<RideUsage>, today: LocalDate, zone: ZoneId): Double {
        var latest: LocalDate? = null
        var totalKm = 0.0
        for (ride in rides) {
            val km = ride.distanceKm
            if (!(km > 0 && km.isFinite())) continue
            val day = Instant.ofEpochMilli(ride.endMs).atZone(zone).toLocalDate()
            if (day.isAfter(today)) continue
            if (latest == null || day.isAfter(latest)) {
                latest = day
                totalKm = 0.0
            }
            if (day == latest) totalKm += km
        }
        return totalKm
    }

    /**
     * Log a refill of [added] litres. [startingFuel] is used when no tank level was tracked.
     * Starts a new tank baseline at [nowMs]. Capacity limits the new level.
     */
    fun logRefill(ledger: FuelLedger, added: Double, startingFuel: Double, nowMs: Long): FuelLedger {
        var existing: Double = ledger.remainingL?.toDouble() ?: -1.0
        if (existing < 0) existing = startingFuel
        val started = ledger.copy(
            lastRefillL = added.toFloat(),
            refillAtMs = nowMs,
            kmSinceRefill = 0f,
            litresSinceRefill = 0f,
        )
        val capacity: Float = ledger.capacityL ?: Float.MAX_VALUE
        return if (existing >= 0) {
            started.copy(remainingL = Math.min(capacity.toDouble(), existing + added).toFloat())
        } else {
            started
        }
    }

    /** Set the tank level directly, creating a baseline at [nowMs] if there is none. */
    fun correctTankLevel(ledger: FuelLedger, litres: Double, nowMs: Long): FuelLedger {
        val corrected = ledger.copy(remainingL = litres.toFloat())
        return if (ledger.refillAtMs == null) {
            corrected.copy(refillAtMs = nowMs, kmSinceRefill = 0f, litresSinceRefill = 0f)
        } else {
            corrected
        }
    }

    /** Take one stretch of riding off the tank, as `recordSegment` did per fix. */
    fun recordSegment(ledger: FuelLedger, km: Double, litres: Double): FuelLedger {
        var next = ledger
        val remaining = ledger.remainingL
        if (remaining != null) next = next.copy(remainingL = Math.max(0.0, remaining - litres).toFloat())
        if (ledger.refillAtMs != null) {
            next = next.copy(
                kmSinceRefill = ledger.kmSinceRefill + km.toFloat(),
                litresSinceRefill = ledger.litresSinceRefill + litres.toFloat(),
            )
        }
        return next
    }

    fun projectedMileage(ledger: FuelLedger, settings: FuelSettings): Double =
        FuelEstimate.tankMileage(
            ledger.kmSinceRefill.toDouble(), ledger.litresSinceRefill.toDouble(), settings.fastKmpl.toDouble(),
        )

    /** Kilometres left on the tank, or a negative number when no level is tracked. */
    fun remainingRange(ledger: FuelLedger, settings: FuelSettings): Double =
        FuelEstimate.remainingRange((ledger.remainingL ?: -1f).toDouble(), projectedMileage(ledger, settings))

    fun hasRefillBaseline(ledger: FuelLedger) = ledger.refillAtMs != null

    fun needsRefill(ledger: FuelLedger, settings: FuelSettings): Boolean =
        (ledger.remainingL ?: -1f) >= 0 && remainingRange(ledger, settings) <= settings.reminderKm
}
