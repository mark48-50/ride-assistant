package com.example.rideassistant.service

import com.example.rideassistant.domain.Effect
import com.example.rideassistant.domain.Environment
import com.example.rideassistant.domain.Fix
import com.example.rideassistant.domain.RideSession
import com.example.rideassistant.domain.RideSnapshot
import com.example.rideassistant.domain.RideSummary
import com.example.rideassistant.domain.SpeedPolicy
import com.example.rideassistant.domain.Clock
import com.example.rideassistant.data.FuelSettings

/** What the surroundings are right now. Read on every fix. */
interface EnvironmentProbe {
    fun headphonesConnected(): Boolean
    fun musicActive(): Boolean
    fun budsConnected(): Boolean
}

/** What the ride does to the outside world. The real one drives audio and Bluetooth. */
interface RideActions {
    fun onSpeed(speedKmh: Double, fixTimeMs: Long)
    fun headphonesDisconnected()
    fun musicInactive()
    fun pauseAtStop()
    fun applyVolume(percent: Int)

    /** Ask the earbuds for [band]'s mode. [onResult] gets the outcome text. */
    fun requestBudsMode(band: SpeedPolicy.Band, stillRequested: () -> Boolean, onResult: (String) -> Unit)
}

/**
 * Runs each fix through [RideSession], publishes the snapshot and carries out the effects in
 * order. All methods must be called from the single engine thread.
 */
class RideEngine(
    armedAtMs: Long,
    clock: Clock,
    fuel: FuelSettings,
    private val publish: (RideSnapshot) -> Unit,
    private val probe: EnvironmentProbe,
    private val actions: RideActions,
    private val status: (String?) -> Unit,
    private val onEffect: (Effect, Long) -> Unit = { _, _ -> },
    private val onBudsMode: (Int) -> Unit = {},
) {
    private val session = RideSession(armedAtMs, fuel.economyKmpl, fuel.fastKmpl, clock)
    private var closed = false

    /** Set from the UI. Manual choice overrides automation until Auto is back on or the ride ends. */
    @Volatile
    var manualOverride = false

    @Volatile
    var budsMode = 0
        private set

    fun onFix(fix: Fix) {
        if (closed) return
        val env = Environment(
            headphonesConnected = probe.headphonesConnected(),
            musicPlaying = probe.musicActive(),
            budsConnected = probe.budsConnected(),
            autoBuds = !manualOverride,
            budsMode = budsMode,
        )
        val result = session.onFix(fix, env)
        if (!result.accepted) return
        publish(result.snapshot)
        for (effect in result.effects) {
            onEffect(effect, fix.elapsedRealtimeMs)
            when (effect) {
                is Effect.SpeedObserved -> actions.onSpeed(effect.speedKmh, effect.elapsedRealtimeMs)
                Effect.HeadphonesDisconnected -> actions.headphonesDisconnected()
                Effect.MusicInactive -> actions.musicInactive()
                Effect.PauseAtStop -> actions.pauseAtStop()
                is Effect.ApplyVolume -> actions.applyVolume(effect.percent)
                is Effect.RequestBudsMode -> actions.requestBudsMode(
                    effect.band,
                    stillRequested = { !closed && !manualOverride },
                ) { message -> budsResult(effect.band, message) }
                is Effect.StatusChanged -> status(effect.message)
                is Effect.MovingStarted, is Effect.SegmentIntegrated, is Effect.RoutePointAdded -> Unit
            }
        }
    }

    /** Must be called on the engine thread, whatever thread the earbud command finished on. */
    fun budsResult(band: SpeedPolicy.Band, message: String) {
        if (closed) return
        val acknowledged = message == com.example.rideassistant.bluetooth.T200Protocol.ACKNOWLEDGED
        if (acknowledged) {
            budsMode = band.mode
            onBudsMode(band.mode)
        }
        for (effect in session.onBudsResult(band, acknowledged, message, manualOverride)) {
            if (effect is Effect.StatusChanged) status(effect.message)
        }
    }

    fun snapshot(): RideSnapshot = session.snapshot()

    /** Totals, or null if the bike never moved. */
    fun summary(): RideSummary? = session.summary()

    fun close() {
        closed = true
        session.close()
    }
}
