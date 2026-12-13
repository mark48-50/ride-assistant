package com.example.rideassistant.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.rideassistant.domain.RoutePoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Random

/** The repository against a real Room database held in memory. Failures are injected inside transactions. */
@RunWith(AndroidJUnit4::class)
class RideRepositoryTest {
    private lateinit var db: RideDatabase
    private lateinit var repo: RideRepository
    private var failAt: String? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, RideDatabase::class.java).build()
        repo = RideRepository(db) { point -> if (point == failAt) throw IllegalStateException("injected failure at $point") }
    }

    @After
    fun tearDown() = db.close()

    private fun route(seed: Long = 1, size: Int = 40): List<RoutePoint> {
        val random = Random(seed)
        var t = 0L
        return List(size) { i ->
            t += 1000L + random.nextInt(1500)
            RoutePoint(t, 1_297_000L + i * 9, 7_759_000L + i * 7 - random.nextInt(5), random.nextInt(1200).toLong())
        }
    }

    private fun ride(km: Double = 10.0, litres: Double? = 0.2, start: Long = 1_700_000_000_000, route: List<RoutePoint> = route()) =
        NewRide(start, start + 1_200_000, 1_200_000, km, 30.0, 70.0, litres, 111f, route)

    private suspend fun tank(litres: Double = 5.0) = repo.correctTankLevel(litres, 1000)

    private suspend fun beginAndProgress(distance: Double, litres: Double) {
        repo.beginRide(500, 111f, 2000)
        repo.saveProgress(snapshot(distance, litres), 111f, 3000)
    }

    private fun snapshot(distance: Double, litres: Double) = com.example.rideassistant.domain.RideSnapshot(
        armedAtMs = 500, lastFixMs = 90_000, speedKmh = 40.0, movingSinceMs = 30_000, rideStartWallMs = 1_700_000_000_000,
        distanceKm = distance, averageKmh = 38.0, observedMs = 60_000, topKmh = 61.0, fuelLitres = litres,
        dialMax = 100, routePointCount = 10, budsPendingMode = null, budsSwitchAtMs = 0,
    )

    @Test
    fun finalizeStoresTheRideDebitsTheTankAndRemovesTheCheckpoint() = runBlocking {
        tank(5.0)
        beginAndProgress(10.0, 0.2)
        val id = repo.finalizeRide(ride(10.0, 0.2))
        val rides = repo.rideList()
        assertEquals(1, rides.size)
        assertEquals(id, rides[0].id)
        assertEquals(0.2 * 111f, rides[0].fuelCost!!, 1e-4)
        assertEquals(1, rides[0].fuelModel)
        assertNull(repo.currentCheckpoint())
        val ledger = repo.currentLedger()
        assertEquals(4.8f, ledger.remainingL!!, 1e-4f)
        assertEquals(10f, ledger.kmSinceRefill, 1e-4f)
        assertEquals(0.2f, ledger.litresSinceRefill, 1e-4f)
    }

    @Test
    fun aRideWithNoFuelDataLeavesTheFuelColumnsEmptyAndTheTankAlone() = runBlocking {
        tank(5.0)
        repo.finalizeRide(ride(litres = null))
        val stored = repo.rideList().single()
        assertNull(stored.fuelLitres); assertNull(stored.fuelCost); assertNull(stored.fuelModel)
        assertEquals(5f, repo.currentLedger().remainingL!!, 1e-6f)
    }

    @Test
    fun theLedgerAlwaysEqualsTheRidesBookedAgainstIt() = runBlocking {
        tank(10.0)
        val random = Random(5)
        var km = 0.0; var litres = 0.0
        repeat(25) { n ->
            val d = 1.0 + random.nextInt(400) / 10.0
            val l = d / (40.0 + random.nextInt(30))
            repo.finalizeRide(ride(d, l, start = 1_700_000_000_000 + n * 3_600_000L, route = route(n.toLong(), 5)))
            km += d; litres += l
        }
        val ledger = repo.currentLedger()
        assertEquals(25, repo.rideList().size)
        assertEquals(km, ledger.kmSinceRefill.toDouble(), 0.05)
        assertEquals(litres, ledger.litresSinceRefill.toDouble(), 0.01)
        assertEquals(Math.max(0.0, 10.0 - litres), ledger.remainingL!!.toDouble(), 0.01)
        assertEquals(km, repo.rideList().sumOf { it.distanceKm }, 1e-9)
    }

    @Test
    fun aFailureAtAnyPointInFinalisationRollsEverythingBack() = runBlocking {
        for (point in listOf("after-ride-insert", "after-ledger", "after-checkpoint-delete")) {
            db.clearAllTables()
            tank(5.0)
            beginAndProgress(10.0, 0.2)
            val ledgerBefore = repo.currentLedger()
            val checkpointBefore = repo.currentCheckpoint()
            failAt = point
            try { repo.finalizeRide(ride(10.0, 0.2)); fail("no failure at $point") } catch (_: IllegalStateException) { }
            assertEquals("$point: ride saved", 0, repo.rideList().size)
            assertEquals("$point: ledger moved", ledgerBefore, repo.currentLedger())
            assertEquals("$point: checkpoint lost", checkpointBefore, repo.currentCheckpoint())
            failAt = null
            repo.finalizeRide(ride(10.0, 0.2))
            assertEquals("$point: duplicate ride", 1, repo.rideList().size)
            assertEquals("$point: double debit", 4.8f, repo.currentLedger().remainingL!!, 1e-4f)
            assertNull(repo.currentCheckpoint())
        }
    }

    @Test
    fun aRefillInTheMiddleOfARideIsNotDebitedTwice() = runBlocking {
        tank(5.0)
        beginAndProgress(4.0, 0.1)                       // 0.1 L used before the refill
        repo.logRefill(added = 3.0, startingFuel = 0.0, nowMs = 5000)
        val afterRefill = repo.currentLedger()
        assertEquals(7.9f, afterRefill.remainingL!!, 1e-4f) // 5 - 0.1 + 3
        assertEquals(0f, afterRefill.kmSinceRefill)         // a new tank baseline
        repo.saveProgress(snapshot(10.0, 0.25), 111f, 6000)
        repo.finalizeRide(ride(10.0, 0.25))                // only the 0.15 L after the refill is new
        val ledger = repo.currentLedger()
        assertEquals(7.75f, ledger.remainingL!!, 1e-4f)
        assertEquals(6f, ledger.kmSinceRefill, 1e-4f)
        assertEquals(0.15f, ledger.litresSinceRefill, 1e-4f)
    }

    @Test
    fun aRefillReturnsTheRidingSinceTheLastFillSoMileageCanBeLearned() = runBlocking {
        tank(10.0)                                             // a full tank is the starting point
        beginAndProgress(60.0, 1.0)                            // 60 km, the estimate says 1.0 L
        repo.finalizeRide(ride(60.0, 1.0))
        val stretch = repo.logRefill(added = 1.2, startingFuel = 0.0, nowMs = 5000)
        assertEquals(60f, stretch.km, 1e-3f)
        assertEquals(1.0f, stretch.estimatedLitres, 1e-3f)
        val learned = (com.example.rideassistant.domain.MileageLearning.fromFullTanks(62.5f, 55f, stretch.km, stretch.estimatedLitres, 1.2f)
            as com.example.rideassistant.domain.MileageLearning.Result.Success).learned
        assertEquals(50f, learned.kmpl, 0.05f)                 // 60 km on 1.2 L
        assertEquals(0f, repo.currentLedger().kmSinceRefill)   // the next stretch starts from zero
    }

    @Test
    fun aKillDuringARefillChangesNothing() = runBlocking {
        tank(5.0)
        beginAndProgress(4.0, 0.1)
        val ledgerBefore = repo.currentLedger()
        val checkpointBefore = repo.currentCheckpoint()
        failAt = "refill-before-ledger"
        try { repo.logRefill(3.0, 0.0, 5000); fail() } catch (_: IllegalStateException) { }
        assertEquals(ledgerBefore, repo.currentLedger())
        assertEquals(checkpointBefore, repo.currentCheckpoint())
        failAt = null
        repo.logRefill(3.0, 0.0, 5000)
        repo.saveProgress(snapshot(10.0, 0.25), 111f, 6000)
        repo.finalizeRide(ride(10.0, 0.25))
        assertEquals(7.75f, repo.currentLedger().remainingL!!, 1e-4f)   // 5 + 3 - 0.25, once
    }

    @Test
    fun anInterruptedRideIsRecoveredOnceWithItsTotals() = runBlocking {
        tank(5.0)
        beginAndProgress(12.5, 0.3)
        assertNull("a running session must not be recovered", repo.recoverInterruptedRide(true, 200_000, 9_000_000))
        assertEquals(0, repo.rideList().size)
        val recovered = repo.recoverInterruptedRide(false, 200_000, 9_000_000)
        assertNotNull(recovered)
        assertEquals(12.5, recovered!!.distanceKm, 1e-9)
        assertEquals(60_000L, recovered.durationMs)                       // 90_000 - 30_000
        assertEquals(1, repo.rideList().size)
        assertEquals(0, RouteCodec.decode(repo.rideList()[0].route).size)  // route points were in memory only
        assertNull(repo.currentCheckpoint())
        assertEquals(4.7f, repo.currentLedger().remainingL!!, 1e-4f)
        assertNull(repo.recoverInterruptedRide(false, 200_000, 9_000_000)) // second launch: nothing to do
        assertEquals(1, repo.rideList().size)
        assertEquals(4.7f, repo.currentLedger().remainingL!!, 1e-4f)
    }

    @Test
    fun aFailureWhileRecoveringLeavesTheCheckpointForTheNextLaunch() = runBlocking {
        tank(5.0)
        beginAndProgress(12.5, 0.3)
        failAt = "recover-after-ride-insert"
        try { repo.recoverInterruptedRide(false, 200_000, 9_000_000); fail() } catch (_: IllegalStateException) { }
        assertEquals(0, repo.rideList().size)
        assertNotNull(repo.currentCheckpoint())
        assertEquals(5f, repo.currentLedger().remainingL!!, 1e-6f)
        failAt = null
        assertNotNull(repo.recoverInterruptedRide(false, 200_000, 9_000_000))
        assertEquals(1, repo.rideList().size)
        assertEquals(4.7f, repo.currentLedger().remainingL!!, 1e-4f)
    }

    @Test
    fun aRideThatNeverMovedLeavesNothingBehind() = runBlocking {
        tank(5.0)
        repo.beginRide(500, 111f, 2000)
        assertNull(repo.recoverInterruptedRide(false, 200_000, 9_000_000))
        assertNull(repo.currentCheckpoint())
        assertEquals(0, repo.rideList().size)
    }

    @Test
    fun deleteAllRemovesRidesCheckpointAndTankTogether() = runBlocking {
        tank(5.0)
        repo.finalizeRide(ride())
        beginAndProgress(1.0, 0.01)
        repo.deleteAllRideData()
        assertEquals(0, repo.rideList().size)
        assertNull(repo.currentCheckpoint())
        assertEquals(FuelLedger(), repo.currentLedger())
        assertTrue(repo.allRides.first().isEmpty())
    }

    @Test
    fun aFailedDeleteAllDeletesNothing() = runBlocking {
        tank(5.0)
        repo.finalizeRide(ride())
        beginAndProgress(1.0, 0.01)
        val ledger = repo.currentLedger()
        failAt = "delete-before-ledger"
        try { repo.deleteAllRideData(); fail() } catch (_: IllegalStateException) { }
        assertEquals(1, repo.rideList().size)
        assertNotNull(repo.currentCheckpoint())
        assertEquals(ledger, repo.currentLedger())
    }

    @Test
    fun ridesComeBackOldestFirstWithTheirRoutesIntact() = runBlocking {
        val first = route(1, 120); val second = route(2, 80)
        repo.finalizeRide(ride(route = first, start = 1_700_000_000_000))
        repo.finalizeRide(ride(route = second, start = 1_700_100_000_000))
        val all = repo.allRides.first()
        assertEquals(listOf(1_700_000_000_000, 1_700_100_000_000), all.map { it.startWallMs })
        assertEquals(first, RouteCodec.decode(all[0].route))
        assertEquals(second, RouteCodec.decode(all[1].route))
    }

    /**
     * The decoded route gives the route views the arrays the Java route view built from the old JSON:
     * offsets as longs, positions as the stored 1e5 integers widened to double, speed as tenths of km/h.
     * The Java class is gone, so the rule is written out here (it is also pinned in RouteCodecTest).
     */
    @Test
    fun decodedRouteHasTheArraysTheOldRouteViewBuilt() = runBlocking {
        val points = route(9, 300)
        repo.finalizeRide(ride(route = points))
        val arrays = RouteCodec.toArrays(RouteCodec.decode(repo.rideList().single().route))
        assertArrayEquals(LongArray(points.size) { points[it].offsetMs }, arrays.times)
        assertArrayEquals(DoubleArray(points.size) { points[it].lat1e5.toDouble() }, arrays.lat, 0.0)
        assertArrayEquals(DoubleArray(points.size) { points[it].lon1e5.toDouble() }, arrays.lon, 0.0)
        assertArrayEquals(DoubleArray(points.size) { points[it].speed10 / 10.0 }, arrays.speed, 0.0)
    }
}
