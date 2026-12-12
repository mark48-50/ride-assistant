package com.example.rideassistant.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import com.example.rideassistant.RideApplication
import com.example.rideassistant.bluetooth.BluetoothAudio
import com.example.rideassistant.bluetooth.T200Controller
import com.example.rideassistant.data.AppContainer
import com.example.rideassistant.data.CheckpointRecorder
import com.example.rideassistant.data.FuelLedger
import com.example.rideassistant.data.FuelSettings
import com.example.rideassistant.data.FuelTracking
import com.example.rideassistant.data.LastRideTotals
import com.example.rideassistant.data.RideRepository
import com.example.rideassistant.data.StoreState
import com.example.rideassistant.domain.Clock
import com.example.rideassistant.domain.RideSnapshot
import com.example.rideassistant.domain.SpeedPolicy
import com.example.rideassistant.media.AndroidPlayer
import com.example.rideassistant.media.RideAudio
import com.example.rideassistant.media.Transport
import com.example.rideassistant.notification.AudioLine
import com.example.rideassistant.notification.FuelLine
import com.example.rideassistant.notification.RideNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Foreground location service. A thin shell: GPS fixes arrive on the `ride-gps` thread and are
 * handed to one `ride-engine` thread that runs [RideEngine]. The ride is saved before the
 * foreground notification goes away, waiting at most [FINALISE_WAIT_MS]; if that runs out the
 * checkpoint stays and the totals are recovered at the next launch.
 */
class SpeedService : Service() {
    private lateinit var container: AppContainer
    private lateinit var engineThread: HandlerThread
    private lateinit var handler: Handler
    private lateinit var scope: CoroutineScope

    private var started = false
    private var armedAt = 0L
    private var engine: RideEngine? = null
    private var source: LocationSource? = null
    private var audio: RideAudio? = null
    private var notification: RideNotification? = null
    private var recorder: CheckpointRecorder? = null
    private var repository: RideRepository? = null
    private var refresh: Job? = null
    private var fuel = FuelSettings()
    private var holdingBluetooth = false

    private object SystemClockSource : Clock {
        override fun elapsedRealtimeMs() = SystemClock.elapsedRealtime()
        override fun wallClockMs() = System.currentTimeMillis()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != null) {
            if (!started) {
                stopSelf(startId)
            } else if (intent.getLongExtra(RideNotification.RIDE_ID, -1) == armedAt && container.bluetooth.hasHeadphoneOutput()) {
                handler.post {
                    audio?.machine?.userControl()
                    Transport.control(container.music.current(), action)
                }
            }
            return START_NOT_STICKY
        }
        if (started) return START_NOT_STICKY
        started = true
        container = (application as RideApplication).container
        armedAt = SystemClock.elapsedRealtime()
        container.session.arm()
        engineThread = HandlerThread("ride-engine").also { it.start() }
        handler = Handler(engineThread.looper)
        scope = CoroutineScope(SupervisorJob() + handler.asCoroutineDispatcher("ride-engine"))
        val note = RideNotification(this, armedAt, SpeedService::class.java) { packageManager.getLaunchIntentForPackage(packageName) }
        notification = note
        startForeground(RideNotification.ID, note.build(null, FuelLine(null, false), audioLine(0), null, false))
        scope.launch { arm() }
        return START_NOT_STICKY
    }

    /** Runs on the engine thread. */
    private suspend fun arm() {
        val overrides = container.overrides
        fuel = withTimeoutOrNull(1_000) { container.settings.fuelSettings.first() } ?: FuelSettings()
        val bluetooth = container.bluetooth
        val music = container.music
        val t200 = T200Controller()
        val ride = RideAudio(
            this, music, bluetooth::hasHeadphoneOutput, { container.selectedMusicPackage }, handler,
        ) { until -> container.session.setResumeUntil(until ?: 0L) }
        bluetooth.acquire()
        holdingBluetooth = true
        scope.launch { container.session.userControls.collect { ride.machine.userControl() } }
        audio = ride
        val probe = overrides?.probe ?: object : EnvironmentProbe {
            private val manager = getSystemService(AudioManager::class.java)
            override fun headphonesConnected() = bluetooth.hasHeadphoneOutput()
            override fun musicActive() = manager.isMusicActive
            override fun budsConnected() = bluetooth.isT200Connected()
        }
        val actions = overrides?.actions ?: AndroidActions(ride, bluetooth, t200, scope, ::currentEngine)

        // Saving is optional: if the encrypted store cannot open, the ride still works.
        val state = withContext(Dispatchers.IO) { container.store.open() }
        val repo = (state as? StoreState.Ready)?.repository
        repository = repo
        if (repo != null) {
            // Finish an interrupted earlier ride before this one replaces its checkpoint.
            withContext(Dispatchers.IO) { repo.recoverInterruptedRide(false, SystemClock.elapsedRealtime(), System.currentTimeMillis()) }
            recorder = CheckpointRecorder(container.ioScope, container.session, repo, { fuel.pricePerL }, System::currentTimeMillis)
                .also { it.start(armedAt) }
        }
        val running = RideEngine(
            armedAt, SystemClockSource, fuel,
            publish = { container.session.publish(it) },
            probe = probe, actions = actions,
            status = { container.session.setStatus(it ?: "") },
            onEffect = { effect, at -> overrides?.onEffect?.invoke(effect, at) },
            onBudsMode = { container.session.setBudsMode(it) },
        )
        engine = running
        // The rider's Auto switch lives in the session so the screen can flip it.
        scope.launch { container.session.manualOverride.collect { running.manualOverride = it } }
        val gps = overrides?.locationSource?.invoke(armedAt) ?: PlatformLocationSource(this)
        source = gps
        refresh = scope.launch { refreshLoop() }
        gps.start(
            onFix = { fix -> scope.launch { running.onFix(fix) } },
            onError = { scope.launch { stopSelf() } },
        )
    }

    private fun currentEngine() = engine

    private fun audioLine(budsMode: Int): AudioLine {
        val bluetooth = container.bluetooth
        return AudioLine(bluetooth.connectedAudioName(), bluetooth.isT200Connected(), budsMode)
    }

    /** Once a second, only while the notification is visible. */
    private suspend fun refreshLoop() {
        val note = notification ?: return
        while (scope.isActive) {
            if (note.visible()) {
                val snapshot = container.session.snapshot.value
                val line = audioLine(engine?.budsMode ?: 0)
                val headphones = container.bluetooth.hasHeadphoneOutput()
                val player = container.music.current()
                note.update(snapshot, fuelLine(snapshot), line, player, headphones)
            }
            delay(1000)
        }
    }

    private suspend fun fuelLine(snapshot: RideSnapshot?): FuelLine {
        val repo = repository ?: return FuelLine(null, false)
        val ledger: FuelLedger = repo.currentLedger()
        if ((ledger.remainingL ?: -1f) < 0) return FuelLine(null, false)
        val checkpoint = repo.currentCheckpoint()
        var live = ledger
        if (snapshot != null && snapshot.moving) {
            val km = Math.max(0.0, snapshot.distanceKm - (checkpoint?.settledKm ?: 0.0))
            val litres = Math.max(0.0, snapshot.fuelLitres - (checkpoint?.settledLitres ?: 0.0))
            live = FuelTracking.recordSegment(ledger, km, litres)
        }
        return FuelLine(Math.floor(FuelTracking.remainingRange(live, fuel)).toInt(), FuelTracking.needsRefill(live, fuel))
    }

    override fun onDestroy() {
        if (started) {
            refresh?.cancel()
            source?.stop()
            finish()
            audio?.machine?.let { handler.post { it.close() } }
            engine?.close()
            if (holdingBluetooth) container.bluetooth.release()
            scope.cancel()
            engineThread.quitSafely()
            container.session.clear()
        }
        super.onDestroy()
    }

    /** Save the ride, bounded by [FINALISE_WAIT_MS], before the notification goes away. */
    private fun finish() {
        val repo = repository
        val finished = engine
        val saved = runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(FINALISE_WAIT_MS) {
                val summary = withContext(handler.asCoroutineDispatcher()) { finished?.summary() }
                recorder?.stop()
                if (repo != null) {
                    if (summary == null) {
                        repo.discardCheckpoint()
                    } else {
                        repo.finalizeRide(summary, fuel.pricePerL, System.currentTimeMillis())
                        container.settings.setLastRide(
                            LastRideTotals(
                                summary.durationMs, summary.distanceKm.toFloat(), summary.averageKmh.toFloat(), summary.topKmh.toFloat(),
                            ),
                        )
                    }
                }
                true
            }
        }
        // On timeout the checkpoint is left in place and recovered at the next launch.
        if (saved == null) android.util.Log.w("RideAssistant", "Ride save timed out; checkpoint kept for recovery")
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private class AndroidActions(
        private val audio: RideAudio,
        private val bluetooth: BluetoothAudio,
        private val t200: T200Controller,
        private val scope: CoroutineScope,
        private val engine: () -> RideEngine?,
    ) : RideActions {
        override fun onSpeed(speedKmh: Double, fixTimeMs: Long) = audio.machine.onSpeed(speedKmh, fixTimeMs)
        override fun headphonesDisconnected() = audio.machine.headphonesDisconnected()
        override fun musicInactive() = audio.machine.musicInactive()
        override fun pauseAtStop() = audio.machine.pauseAtStop()
        override fun applyVolume(percent: Int) = audio.machine.applyPercent(percent)

        override fun requestBudsMode(band: SpeedPolicy.Band, stillRequested: () -> Boolean, onResult: (String) -> Unit) {
            scope.launch {
                val message = try {
                    val transport = bluetooth.transport()
                    if (transport == null) "Connect your realme Buds T200 first." else t200.setMode(transport, band.mode, stillRequested)
                } catch (_: SecurityException) {
                    "Allow Nearby devices in Ride Assistant first."
                }
                onResult(message)
            }
        }
    }

    companion object {
        const val FINALISE_WAIT_MS = 2_000L
    }
}
