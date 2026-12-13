package com.example.rideassistant.domain

/** Time source, so tests can drive the session without touching the system clock. */
interface Clock {
    /** Monotonic milliseconds since boot, like `SystemClock.elapsedRealtime()`. */
    fun elapsedRealtimeMs(): Long

    /** Wall-clock milliseconds since the epoch, like `System.currentTimeMillis()`. */
    fun wallClockMs(): Long
}

/** One GPS fix as the platform hands it over. Speeds in metres per second. */
data class Fix(
    /** Fix time in monotonic milliseconds (`Location.getElapsedRealtimeNanos() / 1_000_000`). */
    val elapsedRealtimeMs: Long,
    /** Monotonic time at which the callback ran. A fix that arrives late is stale. */
    val arrivalMs: Long,
    /** `Location.getSpeed()`, a Float on Android. */
    val speedMps: Float,
    val hasSpeed: Boolean,
    /** Null when the fix reports no speed accuracy. */
    val speedAccuracyMps: Float?,
    /** Null when the fix reports no horizontal accuracy. */
    val accuracyM: Float?,
    val latitude: Double,
    val longitude: Double,
)

/** What the surroundings look like when a fix arrives. The session reads, never queries. */
data class Environment(
    val headphonesConnected: Boolean,
    val musicPlaying: Boolean,
    val budsConnected: Boolean,
    /** False while the rider has taken manual control of the earbuds. */
    val autoBuds: Boolean,
    /** The earbud mode last acknowledged by the earbuds. */
    val budsMode: Int,
)

/** Route point as stored: offset from the first moving fix, then lat/lon x 1e5 and speed x 10. */
data class RoutePoint(val offsetMs: Long, val lat1e5: Long, val lon1e5: Long, val speed10: Long)

/** Immutable view of the ride after the latest accepted fix. */
data class RideSnapshot(
    val armedAtMs: Long,
    val lastFixMs: Long,
    val speedKmh: Double,
    /** Zero until the first fix above 2 km/h. */
    val movingSinceMs: Long,
    val rideStartWallMs: Long,
    val distanceKm: Double,
    val averageKmh: Double,
    /** Milliseconds of contiguous riding that the average is taken over. */
    val observedMs: Long,
    val topKmh: Double,
    val fuelLitres: Double,
    val dialMax: Int,
    val routePointCount: Int,
    /** Earbud mode waiting out its delay, only when automation could act on it. */
    val budsPendingMode: Int?,
    val budsSwitchAtMs: Long,
) {
    val moving: Boolean get() = movingSinceMs != 0L
}

/** The policy view for one accepted fix. */
data class FixDecision(
    val target: SpeedPolicy.Band?,
    val pendingBand: SpeedPolicy.Band?,
    /** When the pending band would settle, or zero. */
    val pendingSwitchAtMs: Long,
    val canApply: Boolean,
)

/** Things the service must do because of a fix, in the order the Java service did them. */
sealed interface Effect {
    data class MovingStarted(val elapsedRealtimeMs: Long, val wallClockMs: Long) : Effect
    data class SegmentIntegrated(val distanceKm: Double, val litres: Double) : Effect
    data class RoutePointAdded(val point: RoutePoint) : Effect
    data class SpeedObserved(val speedKmh: Double, val elapsedRealtimeMs: Long) : Effect
    data object HeadphonesDisconnected : Effect
    data object MusicInactive : Effect
    data object PauseAtStop : Effect
    data class ApplyVolume(val percent: Int) : Effect
    data class RequestBudsMode(val band: SpeedPolicy.Band) : Effect {
        val mode: Int get() = band.mode
    }

    /** A new status message, or null to clear it. */
    data class StatusChanged(val message: String?) : Effect
}

class FixResult(
    val accepted: Boolean,
    val snapshot: RideSnapshot,
    val decision: FixDecision?,
    val effects: List<Effect>,
)

/** Totals at the end of a ride. */
class RideSummary(
    val rideStartWallMs: Long,
    val durationMs: Long,
    val distanceKm: Double,
    val averageKmh: Double,
    val topKmh: Double,
    val fuelLitres: Double,
    val route: List<RoutePoint>,
)

/**
 * Per-fix ride logic, extracted from `SpeedService.onLocationChanged`. It performs no I/O.
 * Fix acceptance, integration, route capture, dial range, earbud policy and fuel use all run
 * here, and anything that touches the outside world comes back as an [Effect].
 *
 * The earbud acknowledgement is an input: after a [Effect.RequestBudsMode], call [onBudsResult].
 * Not thread safe. Call it from one thread.
 */
class RideSession(
    private val armedAtMs: Long,
    private val economyKmpl: Float,
    private val fastKmpl: Float,
    private val clock: Clock,
) {
    private val policy = SpeedPolicy()
    private val dialRange = DialRange()
    private val routePoints = ArrayList<RoutePoint>()
    private var lastRoutePoint = -1L
    private var lastFix = 0L
    private var lastAttempt = 0L
    private var observedMs = 0L
    private var movingSince = 0L
    private var rideStartWallMs = 0L
    private var sum = 0.0
    private var previousSpeed = 0.0
    private var top = 0.0
    private var distanceKm = 0.0
    private var fuelUsed = 0.0
    private var dial = DialRange.LOW
    private var applied: SpeedPolicy.Band? = null
    private var volumeApplied: SpeedPolicy.Band? = null
    private var busy = false
    private var pauseSent = false
    private var closed = false
    private var lastSpeed = 0.0
    private var budsPendingMode: Int? = null
    private var budsSwitchAt = 0L

    val route: List<RoutePoint> get() = routePoints

    fun snapshot(): RideSnapshot = RideSnapshot(
        armedAtMs = armedAtMs,
        lastFixMs = lastFix,
        speedKmh = lastSpeed,
        movingSinceMs = movingSince,
        rideStartWallMs = rideStartWallMs,
        distanceKm = distanceKm,
        averageKmh = if (observedMs > 0) sum / observedMs else 0.0,
        observedMs = observedMs,
        topKmh = top,
        fuelLitres = fuelUsed,
        dialMax = dial,
        routePointCount = routePoints.size,
        budsPendingMode = budsPendingMode,
        budsSwitchAtMs = budsSwitchAt,
    )

    fun onFix(fix: Fix, env: Environment): FixResult {
        val now = fix.elapsedRealtimeMs
        val accuracy = fix.speedAccuracyMps
        if (!fix.hasSpeed || (accuracy != null && accuracy > 2) ||
            now < armedAtMs || fix.arrivalMs - now > 3000 || now <= lastFix
        ) {
            return FixResult(false, snapshot(), null, emptyList())
        }
        val effects = ArrayList<Effect>()
        val speed: Double = Math.round(fix.speedMps * 3600.0) / 1000.0
        val contiguous = lastFix != 0L && now - lastFix <= 5000
        val continuousDial = contiguous && now - lastFix <= 2000
        if (!contiguous) policy.resetCandidate()
        if (movingSince == 0L && speed > 2) {
            movingSince = now
            rideStartWallMs = clock.wallClockMs() - (fix.arrivalMs - now)
            effects += Effect.MovingStarted(movingSince, rideStartWallMs)
        }
        if (movingSince != 0L && lastFix >= movingSince && contiguous) {
            val interval = now - lastFix
            val segmentSpeed = (previousSpeed + speed) / 2
            val segmentSpeedMillis = segmentSpeed * interval
            sum += segmentSpeedMillis
            distanceKm = sum / 3600000
            observedMs += interval
            val consumed = FuelEstimate.segmentLitres(
                previousSpeed, speed, interval, economyKmpl.toDouble(), fastKmpl.toDouble(),
            )
            fuelUsed += consumed
            effects += Effect.SegmentIntegrated(segmentSpeedMillis / 3600000, consumed)
        }
        previousSpeed = speed
        lastSpeed = speed
        lastFix = now
        if (movingSince != 0L) {
            val horizontal = fix.accuracyM
            if (horizontal != null && horizontal <= 30 &&
                (lastRoutePoint < 0 || now - lastRoutePoint >= 2000)
            ) {
                val point = RoutePoint(
                    now - movingSince,
                    Math.round(fix.latitude * 100000),
                    Math.round(fix.longitude * 100000),
                    Math.round(speed * 10),
                )
                routePoints += point
                lastRoutePoint = now
                effects += Effect.RoutePointAdded(point)
            }
            top = Math.max(top, speed)
            dial = dialRange.update(speed, now, continuousDial)
        }
        val target = policy.update(speed, now)
        val pending = policy.pendingBand(now)
        val budsConnected = env.budsConnected
        val autoBuds = env.autoBuds
        if (!budsConnected) applied = null
        if (budsConnected && autoBuds && pending != null && env.budsMode != pending.mode) {
            budsPendingMode = pending.mode
            budsSwitchAt = policy.switchAt(now)
        } else {
            budsPendingMode = null
            budsSwitchAt = 0
        }
        val decision = FixDecision(
            target = target,
            pendingBand = pending,
            pendingSwitchAtMs = if (pending != null && env.budsMode != pending.mode) policy.switchAt(now) else 0,
            canApply = target != null && policy.canApply(target),
        )
        val result = { FixResult(true, snapshot(), decision, effects) }

        effects += Effect.SpeedObserved(speed, now)
        if (speed > 2) pauseSent = false
        val headphones = env.headphonesConnected
        if (!headphones) effects += Effect.HeadphonesDisconnected
        val musicActive = headphones && env.musicPlaying
        if (!musicActive) {
            volumeApplied = null
            effects += Effect.MusicInactive
        }
        if (target == null || !decision.canApply) return result()
        if (target == SpeedPolicy.Band.STOPPED && movingSince != 0L && !pauseSent && musicActive) {
            pauseSent = true
            effects += Effect.PauseAtStop
        }
        if (target == SpeedPolicy.Band.STOPPED) {
            volumeApplied = null
        } else if (musicActive && target != volumeApplied) {
            effects += Effect.ApplyVolume(target.volume)
            volumeApplied = target
        }
        if (!autoBuds || !budsConnected) {
            applied = null
            return result()
        }
        if (target == applied && env.budsMode == target.mode) return result()
        if (busy || now - lastAttempt < 5000) return result()
        busy = true
        lastAttempt = now
        effects += Effect.RequestBudsMode(target)
        return result()
    }

    /**
     * Report the outcome of a [Effect.RequestBudsMode]. [manualOverride] is the rider's current
     * override state. Returns the status change to publish, if any.
     */
    fun onBudsResult(
        band: SpeedPolicy.Band,
        acknowledged: Boolean,
        message: String?,
        manualOverride: Boolean,
    ): List<Effect> {
        busy = false
        if (closed || manualOverride) return emptyList()
        if (!acknowledged) return listOf(Effect.StatusChanged(message))
        applied = band
        return listOf(Effect.StatusChanged(null))
    }

    /** Stop applying earbud results, as the Java service did once destroyed. */
    fun close() {
        closed = true
    }

    /** Totals if the bike has moved, otherwise null. Duration runs to the clock's current time. */
    fun summary(): RideSummary? {
        if (movingSince == 0L) return null
        return RideSummary(
            rideStartWallMs = rideStartWallMs,
            durationMs = Math.max(0L, clock.elapsedRealtimeMs() - movingSince),
            distanceKm = distanceKm,
            averageKmh = if (observedMs > 0) sum / observedMs else 0.0,
            topKmh = top,
            fuelLitres = fuelUsed,
            route = routePoints.toList(),
        )
    }
}
