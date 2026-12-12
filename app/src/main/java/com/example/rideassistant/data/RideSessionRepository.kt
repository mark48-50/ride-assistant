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

    @Volatile
    private var armed = false

    /** True from arming until the ride ends, even before the first fix. Replaces `SpeedService.hasRunningSession()`. */
    val running: Boolean get() = armed

    fun arm() {
        armed = true
    }

    fun publish(snapshot: RideSnapshot) {
        state.value = snapshot
    }

    /** The ride ended: no longer armed, no live snapshot. */
    fun clear() {
        armed = false
        state.value = null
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
