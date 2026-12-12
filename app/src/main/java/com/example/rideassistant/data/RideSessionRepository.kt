package com.example.rideassistant.data

import com.example.rideassistant.domain.RideSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The live ride, in memory. It replaces the SharedPreferences "bus" the service wrote and the
 * screen polled: the service publishes a [RideSnapshot] after each fix, and any screen
 * collects [snapshot]. Null means no ride is armed. Nothing here touches the disk.
 */
class RideSessionRepository {
    private val state = MutableStateFlow<RideSnapshot?>(null)
    val snapshot: StateFlow<RideSnapshot?> = state.asStateFlow()

    private val armedState = MutableStateFlow(false)

    /** True from arming until the ride ends, even before the first fix. */
    val armedFlow: StateFlow<Boolean> = armedState.asStateFlow()

    /** True from arming until the ride ends, even before the first fix. Replaces `SpeedService.hasRunningSession()`. */
    val running: Boolean get() = armedState.value

    private val budsModeState = MutableStateFlow(0)
    private val manualState = MutableStateFlow(false)
    private val statusState = MutableStateFlow("")
    private val resumeState = MutableStateFlow(0L)

    /** The earbud mode last confirmed by the buds, or 0. */
    val budsMode: StateFlow<Int> = budsModeState.asStateFlow()

    /** True when the rider chose a mode by hand, so automation stays out of the way. */
    val manualOverride: StateFlow<Boolean> = manualState.asStateFlow()

    /** The ride's current status line (an earbud result, for instance), or empty. */
    val status: StateFlow<String> = statusState.asStateFlow()

    /** Elapsed-realtime moment when the music resume window ends, or 0 when there is none. */
    val resumeUntilMs: StateFlow<Long> = resumeState.asStateFlow()

    private val controlEvents = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** Fires when the rider takes manual control of the music, so the ride clears its pause. */
    val userControls: kotlinx.coroutines.flow.SharedFlow<Unit> = controlEvents

    fun userControl() { controlEvents.tryEmit(Unit) }

    fun arm() {
        armedState.value = true
    }

    fun publish(snapshot: RideSnapshot) {
        state.value = snapshot
    }

    fun setBudsMode(mode: Int) { budsModeState.value = mode }
    fun setManualOverride(manual: Boolean) { manualState.value = manual }
    fun setStatus(message: String) { statusState.value = message }
    fun setResumeUntil(untilMs: Long) { resumeState.value = untilMs }

    /** The ride ended: no longer armed, no live snapshot, nothing left of the ride's side state. */
    fun clear() {
        armedState.value = false
        state.value = null
        budsModeState.value = 0
        manualState.value = false
        statusState.value = ""
        resumeState.value = 0L
    }
}

/**
 * Writes the live ride to the encrypted checkpoint every [intervalMs] while it changes, off
 * the main thread, and once more on [stop]. Only the latest snapshot is ever written, so a
 * slow disk never queues work. A kill loses at most one interval of riding.
 *
 * The caller supplies a scope on a background dispatcher. [fuelPrice] and [wallClock] are read
 * at write time.
 */
class CheckpointRecorder(
    private val scope: CoroutineScope,
    private val session: RideSessionRepository,
    private val repository: RideRepository,
    private val fuelPrice: () -> Float,
    private val wallClock: () -> Long,
    private val intervalMs: Long = DEFAULT_INTERVAL_MS,
) {
    private var job: Job? = null
    private var lastSaved: RideSnapshot? = null

    init {
        require(intervalMs in MIN_INTERVAL_MS..MAX_INTERVAL_MS) { "Checkpoint interval out of range" }
    }

    /** Record that a ride was armed, then start the periodic writer. */
    fun start(armedAtMs: Long) {
        stopLoop()
        lastSaved = null
        job = scope.launch {
            repository.beginRide(armedAtMs, fuelPrice(), wallClock())
            while (isActive) {
                delay(intervalMs)
                saveLatest()
            }
        }
    }

    /** Stop the writer after one last save of the latest snapshot. Safe to call twice. */
    suspend fun stop() {
        stopLoop()
        saveLatest()
    }

    private fun stopLoop() {
        job?.cancel()
        job = null
    }

    private suspend fun saveLatest() {
        val current = session.snapshot.value ?: return
        if (current == lastSaved) return
        repository.saveProgress(current, fuelPrice(), wallClock())
        lastSaved = current
    }

    companion object {
        const val DEFAULT_INTERVAL_MS = 3_000L
        const val MIN_INTERVAL_MS = 2_000L
        const val MAX_INTERVAL_MS = 5_000L
    }
}
