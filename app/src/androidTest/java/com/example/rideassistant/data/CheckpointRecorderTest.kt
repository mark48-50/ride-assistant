package com.example.rideassistant.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.rideassistant.domain.RideSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CheckpointRecorderTest {
    private lateinit var db: RideDatabase
    private lateinit var repo: RideRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val session = RideSessionRepository()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RideDatabase::class.java).build()
        repo = RideRepository(db)
    }

    @After
    fun tearDown() { scope.cancel(); db.close() }

    private fun snap(km: Double) = RideSnapshot(
        armedAtMs = 500, lastFixMs = 90_000, speedKmh = 40.0, movingSinceMs = 30_000, rideStartWallMs = 1_700_000_000_000,
        distanceKm = km, averageKmh = 38.0, observedMs = 60_000, topKmh = 61.0, fuelLitres = km / 50,
        dialMax = 100, routePointCount = 10, budsPendingMode = null, budsSwitchAtMs = 0,
    )

    @Test
    fun theSessionStateFlowCarriesTheLatestSnapshotAndNullMeansNoRide() {
        assertNull(session.snapshot.value)
        assertTrue(!session.running)
        session.publish(snap(1.0)); session.publish(snap(2.0))
        assertEquals(2.0, session.snapshot.value!!.distanceKm, 0.0)
        assertTrue("armed is explicit, not implied by a snapshot", !session.running)
        session.arm()
        assertTrue(session.running)
        session.clear()
        assertNull(session.snapshot.value)
        assertTrue(!session.running)
    }

    @Test
    fun writesAreThrottledToTheIntervalAndTheLatestSnapshotWins() = runBlocking {
        val recorder = CheckpointRecorder(scope, session, repo, { 111f }, { System.currentTimeMillis() }, intervalMs = 2000)
        recorder.start(armedAtMs = 500)
        repeat(200) { session.publish(snap(it / 10.0)); delay(2) }   // 200 snapshots in about half a second
        assertEquals("a progress write happened inside the interval", 0.0, repo.currentCheckpoint()!!.distanceKm, 0.0)
        delay(2300)
        assertEquals(19.9, repo.currentCheckpoint()!!.distanceKm, 1e-9)
        session.publish(snap(25.0))
        recorder.stop()                                                // stop flushes without waiting for the timer
        assertEquals(25.0, repo.currentCheckpoint()!!.distanceKm, 1e-9)
        assertEquals(1, db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM ride_checkpoint").use { it.moveToFirst(); it.getInt(0) })
        recorder.stop()                                                // a second stop is harmless
        assertNotNull(repo.currentCheckpoint())
    }

    @Test
    fun anIntervalOutsideTwoToFiveSecondsIsRefused() {
        for (bad in listOf(500L, 1999L, 5001L, 60_000L)) {
            try {
                CheckpointRecorder(scope, session, repo, { 1f }, { 0L }, intervalMs = bad)
                org.junit.Assert.fail("accepted $bad")
            } catch (_: IllegalArgumentException) { }
        }
    }
}
