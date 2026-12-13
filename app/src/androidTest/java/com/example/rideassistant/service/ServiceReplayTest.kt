package com.example.rideassistant.service

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.rideassistant.RideApplication
import com.example.rideassistant.data.AppContainer
import com.example.rideassistant.data.StoreState
import com.example.rideassistant.notification.RideNotification
import com.example.rideassistant.replay.ReplayLocationSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The real [SpeedService] driven by the golden fixtures through [ReplayLocationSource], with every
 * device present and every earbud command acknowledged, as the golden harness assumed. The
 * effects it performs must equal the events in `tests/golden/summary.txt`.
 */
@RunWith(AndroidJUnit4::class)
class ServiceReplayTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val container: AppContainer get() = (context as RideApplication).container
    private val args get() = InstrumentationRegistry.getArguments()

    @Before
    fun clean() {
        context.stopService(Intent(context, SpeedService::class.java))
        Thread.sleep(500)
        val repo = (container.store.open() as StoreState.Ready).repository
        runBlocking { repo.deleteAllRideData() }
    }

    @After
    fun reset() {
        container.overrides = null
        context.stopService(Intent(context, SpeedService::class.java))
    }

    private fun expectedEvents(): List<String> =
        context.assets.open("summary.txt").bufferedReader().readLines().dropWhile { it != "events:" }.drop(1).map { it.trim() }

    private fun serviceRunning() = @Suppress("DEPRECATION")
    (context.getSystemService(ActivityManager::class.java).getRunningServices(100)
        .any { it.service.className == SpeedService::class.java.name })

    private fun waitFor(timeoutMs: Long, what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (condition()) return; Thread.sleep(100) }
        throw AssertionError("Timed out waiting for $what")
    }

    private fun threadNames(): Set<String> =
        File("/proc/self/task").listFiles().orEmpty().mapNotNull { runCatching { File(it, "comm").readText().trim() }.getOrNull() }.toSet()

    @Test
    fun replayThroughTheRealServiceMatchesTheGoldenEvents() {
        val speed = args.getString("replaySpeed")?.toDouble() ?: 8.0
        val loops = args.getString("replayLoops")?.toInt() ?: 1
        val events = mutableListOf<String>()
        container.overrides = ReplayLocationSource.overrides(context, speed, loops, events)
        context.startForegroundService(Intent(context, SpeedService::class.java))
        waitFor(10_000, "service armed") { container.session.running }
        val expected = expectedEvents()
        waitFor((141_000 * loops / speed).toLong() + 20_000, "all replay events") { synchronized(events) { events.size >= expected.size * loops } }
        val names = threadNames()
        assertTrue("no ride-gps thread: $names", "ride-gps" in names)
        assertTrue("no ride-engine thread: $names", "ride-engine" in names)
        assertTrue(serviceRunning())
        synchronized(events) { assertEquals(expected, events.take(expected.size)) }
        context.stopService(Intent(context, SpeedService::class.java))
        waitFor(10_000, "service stopped") { !container.session.running }
        // The ride was saved before the notification went away.
        val repo = (container.store.open() as StoreState.Ready).repository
        runBlocking {
            assertEquals(1, repo.rideList().size)
            assertEquals(null, repo.currentCheckpoint())
            if (loops == 1) assertEquals(1.328941, repo.rideList()[0].distanceKm, 0.001)
        }
        File(context.filesDir, "replay-ok.txt").writeText("events=${expected.size * loops}")
    }

    @Test
    fun aControlIntentWithNoRideArmedMakesTheServiceStopItself() {
        assertFalse(container.session.running)
        context.startService(Intent(context, SpeedService::class.java).setAction("com.example.rideassistant.PAUSE")
            .putExtra(RideNotification.RIDE_ID, 1L))
        waitFor(5_000, "service stopped itself") { !serviceRunning() }
        assertFalse(container.session.running)
    }

    @Test
    fun aControlIntentWithTheWrongRideIdIsIgnoredAndTheRideContinues() {
        val events = mutableListOf<String>()
        container.overrides = ReplayLocationSource.overrides(context, 8.0, 1, events)
        context.startForegroundService(Intent(context, SpeedService::class.java))
        waitFor(10_000, "armed") { container.session.running }
        context.startService(Intent(context, SpeedService::class.java).setAction("com.example.rideassistant.PAUSE")
            .putExtra(RideNotification.RIDE_ID, 12345L))
        Thread.sleep(1500)
        assertTrue(serviceRunning()); assertTrue(container.session.running)
    }

    @Test
    fun theRealGpsPathRunsOnItsOwnThreadNotTheMainLooper() {
        container.overrides = null
        context.startForegroundService(Intent(context, SpeedService::class.java))
        waitFor(10_000, "armed") { container.session.running }
        waitFor(5_000, "ride-gps thread") { "ride-gps" in threadNames() }
        assertTrue("ride-engine" in threadNames())
    }
}
