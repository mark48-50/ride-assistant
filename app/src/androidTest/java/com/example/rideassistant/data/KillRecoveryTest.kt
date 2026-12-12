package com.example.rideassistant.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.rideassistant.domain.Clock
import com.example.rideassistant.domain.Environment
import com.example.rideassistant.domain.Fix
import com.example.rideassistant.domain.RideSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The process-kill test. It runs only when asked, in two separate instrumentation runs with a
 * real `force-stop` between them, using the app's own production store:
 *
 *   -e killPhase A   replays a ride, waits until a checkpoint holds it, then waits to be killed
 *   (host runs `adb shell am force-stop <debug package>`)
 *   -e killPhase B   relaunches, recovers, and checks the totals, the single ride and the tank
 *   -e killPhase C   leaves a finished ride with coordinates in the production database for inspection
 */
@RunWith(AndroidJUnit4::class)
class KillRecoveryTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val phase: String? get() = InstrumentationRegistry.getArguments().getString("killPhase")
    private val marker get() = File(context.filesDir, "kill-phase-a.txt")

    private class TestClock(var elapsed: Long = 0) : Clock {
        override fun elapsedRealtimeMs() = elapsed
        override fun wallClockMs() = 1_700_000_000_000 + elapsed
    }

    private val env = Environment(headphonesConnected = false, musicPlaying = false, budsConnected = false, autoBuds = false, budsMode = 0)

    private fun fix(t: Long, i: Int) = Fix(t, t, 10f, true, 0.5f, null, 12.97160 + i * 0.00009, 77.59460 + i * 0.00005)

    @Test
    fun phaseA_rideInProgressThenWaitToBeKilled() = runBlocking {
        assumeTrue(phase == "A")
        val container = AppContainer(context)
        val repo = (container.store.open() as StoreState.Ready).repository
        repo.deleteAllRideData()
        marker.delete()
        repo.correctTankLevel(5.0, 1000)
        val clock = TestClock(elapsed = 10_000)
        val session = RideSession(armedAtMs = 10_000, economyKmpl = 62.5f, fastKmpl = 55f, clock = clock)
        val recorder = CheckpointRecorder(container.ioScope, container.session, repo, { 111f }, { System.currentTimeMillis() }, 2000)
        recorder.start(10_000)
        for (i in 1..150) {
            clock.elapsed = 10_000 + i * 1000L
            session.onFix(fix(clock.elapsed, i), env)
            container.session.publish(session.snapshot())
            delay(40)
        }
        delay(2600)                                            // let the recorder write the final state
        val saved = repo.currentCheckpoint()!!
        assertTrue("checkpoint never saw movement", saved.movingSinceMs > 0)
        marker.writeText("${saved.lastFixMs - saved.movingSinceMs},${saved.distanceKm},${saved.averageKmh},${saved.topKmh},${saved.fuelLitres}")
        delay(300_000)                                         // the host kills this process now
    }

    @Test
    fun phaseB_recoverAfterTheKill() = runBlocking {
        assumeTrue(phase == "B")
        val (duration, distance, average, top, litres) = marker.readText().trim().split(",")
        val container = AppContainer(context)
        val repo = (container.store.open() as StoreState.Ready).repository
        assertEquals("no ride may exist before recovery", 0, repo.rideList().size)
        assertNotNull(repo.currentCheckpoint())
        val before = repo.currentLedger().remainingL!!
        val recovered = repo.recoverInterruptedRide(container.session.running, android.os.SystemClock.elapsedRealtime(), System.currentTimeMillis())
        assertNotNull(recovered)
        assertEquals(duration.toLong(), recovered!!.durationMs)
        assertEquals(distance.toDouble(), recovered.distanceKm, 1e-9)
        assertEquals(average.toDouble(), recovered.averageKmh, 1e-9)
        assertEquals(top.toDouble(), recovered.topKmh, 1e-9)
        assertTrue(recovered.distanceKm > 0.5)
        assertEquals("exactly one ride", 1, repo.rideList().size)
        assertNull(repo.currentCheckpoint())
        assertEquals(before - litres.toFloat(), repo.currentLedger().remainingL!!, 1e-4f)
        // A second launch finds nothing to recover: no duplicate ride, no second debit.
        assertNull(repo.recoverInterruptedRide(false, android.os.SystemClock.elapsedRealtime(), System.currentTimeMillis()))
        assertEquals(1, repo.rideList().size)
        assertEquals(before - litres.toFloat(), repo.currentLedger().remainingL!!, 1e-4f)
    }

    @Test
    fun phaseC_leaveARideWithCoordinatesInTheProductionDatabase() = runBlocking {
        assumeTrue(phase == "C")
        val repo = (AppContainer(context).store.open() as StoreState.Ready).repository
        repo.finalizeRide(
            NewRide(1_700_000_000_000, 1_700_000_600_000, 600_000, 5.0, 30.0, 61.0, 0.1, 111f,
                List(80) { com.example.rideassistant.domain.RoutePoint(it * 1000L, 1_297_160L + it * 9, 7_759_460L + it * 5, 300) }),
        )
        assertTrue(repo.rideList().isNotEmpty())
    }
}

private operator fun <T> List<T>.component4() = this[3]
private operator fun <T> List<T>.component5() = this[4]
