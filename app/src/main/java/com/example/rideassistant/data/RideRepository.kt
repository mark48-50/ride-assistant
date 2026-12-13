package com.example.rideassistant.data

import androidx.room.withTransaction
import com.example.rideassistant.domain.RideSnapshot
import com.example.rideassistant.domain.RideSummary
import com.example.rideassistant.domain.RoutePoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** A ride ready to be stored. */
class NewRide(
    val startWallMs: Long,
    val endWallMs: Long,
    val durationMs: Long,
    val distanceKm: Double,
    val averageKmh: Double,
    val topKmh: Double,
    /** Litres used, or null when the ride has no fuel data. */
    val fuelLitres: Double?,
    val fuelPrice: Float,
    val route: List<RoutePoint>,
)

/** What an interrupted ride left behind, for the "last ride" screen. */
class RecoveredRide(val durationMs: Long, val distanceKm: Double, val averageKmh: Double, val topKmh: Double)

/**
 * Every write the app makes to ride data. Finishing a ride, taking its fuel off the tank and
 * removing the in-progress checkpoint happen in one transaction, so a crash or a refill can
 * never debit the tank twice or leave a ride half saved.
 *
 * [failureHook] is called at named points inside transactions. Tests throw from it to prove
 * that a failure rolls everything back. Production leaves it empty.
 */
class RideRepository(
    private val db: RideDatabase,
    private val failureHook: (String) -> Unit = {},
) {
    private val rides get() = db.rides()
    private val checkpoints get() = db.checkpoint()
    private val ledgers get() = db.ledger()

    val allRides: Flow<List<RideEntity>> get() = rides.observeAll()
    val rideRows: Flow<List<RideRow>> get() = rides.observeSummaries()

    /** The saved route of one ride, decoded off the main thread by the caller. */
    suspend fun routeOf(id: Long): List<com.example.rideassistant.domain.RoutePoint> =
        rides.routeOf(id)?.let { RouteCodec.decode(it) } ?: emptyList()
    val ledger: Flow<FuelLedger> get() = ledgers.observe().map { it?.toLedger() ?: FuelLedger() }
    val checkpoint: Flow<CheckpointEntity?> get() = checkpoints.observe()

    suspend fun rideList(): List<RideEntity> = rides.all()
    suspend fun currentLedger(): FuelLedger = ledgers.get()?.toLedger() ?: FuelLedger()
    suspend fun currentCheckpoint(): CheckpointEntity? = checkpoints.get()

    /** Distance data in the shape the fuel-usage maths wants. */
    suspend fun usage(): List<RideUsage> = rides.all().map { RideUsage(it.startWallMs, it.endWallMs, it.distanceKm) }

    // ---- ride in progress ------------------------------------------------------------

    /** Record that a ride was armed. Replaces any stale checkpoint. */
    suspend fun beginRide(armedAtMs: Long, fuelPrice: Float, wallNowMs: Long) {
        checkpoints.upsert(
            CheckpointEntity(
                armedAtMs = armedAtMs, movingSinceMs = 0, rideStartWallMs = 0, lastFixMs = 0,
                distanceKm = 0.0, averageKmh = 0.0, topKmh = 0.0, fuelLitres = null,
                fuelPrice = fuelPrice, fuelModel = FuelTracking.FUEL_MODEL,
                settledKm = 0.0, settledLitres = 0.0, savedAtWallMs = wallNowMs,
            ),
        )
    }

    /** Write progress. Keeps the settled amounts a mid-ride refill recorded. */
    suspend fun saveProgress(snapshot: RideSnapshot, fuelPrice: Float, wallNowMs: Long) {
        db.withTransaction {
            val existing = checkpoints.get()
            checkpoints.upsert(
                CheckpointEntity(
                    armedAtMs = snapshot.armedAtMs,
                    movingSinceMs = snapshot.movingSinceMs,
                    rideStartWallMs = snapshot.rideStartWallMs,
                    lastFixMs = snapshot.lastFixMs,
                    distanceKm = snapshot.distanceKm,
                    averageKmh = snapshot.averageKmh,
                    topKmh = snapshot.topKmh,
                    fuelLitres = if (snapshot.moving) snapshot.fuelLitres else null,
                    fuelPrice = fuelPrice,
                    fuelModel = FuelTracking.FUEL_MODEL,
                    settledKm = existing?.settledKm ?: 0.0,
                    settledLitres = existing?.settledLitres ?: 0.0,
                    savedAtWallMs = wallNowMs,
                ),
            )
        }
    }

    /**
     * Save the finished ride, take the fuel it used off the tank and remove the checkpoint,
     * all or nothing. Returns the new ride's id.
     */
    suspend fun finalizeRide(ride: NewRide): Long = db.withTransaction {
        val checkpoint = checkpoints.get()
        val id = rides.insert(toEntity(ride))
        failureHook("after-ride-insert")
        val settledKm = checkpoint?.settledKm ?: 0.0
        val settledLitres = checkpoint?.settledLitres ?: 0.0
        val km = Math.max(0.0, ride.distanceKm - settledKm)
        val litres = Math.max(0.0, (ride.fuelLitres ?: 0.0) - settledLitres)
        val before = currentLedger()
        ledgers.upsert(FuelTracking.recordSegment(before, km, litres).toEntity())
        failureHook("after-ledger")
        checkpoints.delete()
        failureHook("after-checkpoint-delete")
        id
    }

    /** Convenience for the service: finalise from the session's totals. */
    suspend fun finalizeRide(summary: RideSummary, fuelPrice: Float, endWallMs: Long): Long =
        finalizeRide(
            NewRide(
                startWallMs = summary.rideStartWallMs,
                endWallMs = endWallMs,
                durationMs = summary.durationMs,
                distanceKm = summary.distanceKm,
                averageKmh = summary.averageKmh,
                topKmh = summary.topKmh,
                fuelLitres = summary.fuelLitres,
                fuelPrice = fuelPrice,
                route = summary.route,
            ),
        )

    /** A ride that never moved leaves nothing behind. */
    suspend fun discardCheckpoint() = checkpoints.delete()

    /**
     * Finish a ride a crash or kill interrupted. Does nothing while [sessionRunning]. Salvages
     * the totals (no route points, they were in memory) when the bike had moved, then removes
     * the checkpoint. Returns the totals for the "last ride" screen, or null.
     */
    suspend fun recoverInterruptedRide(
        sessionRunning: Boolean,
        elapsedNowMs: Long,
        wallNowMs: Long,
    ): RecoveredRide? {
        if (sessionRunning) return null
        return db.withTransaction {
            val checkpoint = checkpoints.get() ?: return@withTransaction null
            val recovered = RideRecovery.recover(checkpoint, elapsedNowMs, wallNowMs)
            if (recovered == null) {
                checkpoints.delete()
                return@withTransaction null
            }
            if (recovered.ride != null) {
                val ride = recovered.ride
                rides.insert(toEntity(ride))
                failureHook("recover-after-ride-insert")
                val km = Math.max(0.0, ride.distanceKm - checkpoint.settledKm)
                val litres = Math.max(0.0, (ride.fuelLitres ?: 0.0) - checkpoint.settledLitres)
                ledgers.upsert(FuelTracking.recordSegment(currentLedger(), km, litres).toEntity())
            }
            checkpoints.delete()
            recovered.totals
        }
    }

    // ---- the tank ----------------------------------------------------------------------

    /**
     * Log a refill. If a ride is in progress its fuel used so far is settled onto the tank
     * first, so the rest of the ride debits the new fill, as the Java per-fix accounting did.
     */
    suspend fun logRefill(added: Double, startingFuel: Double, nowMs: Long): TankStretch {
        return db.withTransaction {
            val checkpoint = checkpoints.get()
            var ledger = currentLedger()
            if (checkpoint != null) {
                val km = Math.max(0.0, checkpoint.distanceKm - checkpoint.settledKm)
                val litres = Math.max(0.0, (checkpoint.fuelLitres ?: 0.0) - checkpoint.settledLitres)
                ledger = FuelTracking.recordSegment(ledger, km, litres)
                checkpoints.upsert(
                    checkpoint.copy(settledKm = checkpoint.distanceKm, settledLitres = checkpoint.fuelLitres ?: 0.0),
                )
            }
            failureHook("refill-before-ledger")
            ledgers.upsert(FuelTracking.logRefill(ledger, added, startingFuel, nowMs).toEntity())
            TankStretch(ledger.kmSinceRefill, ledger.litresSinceRefill)
        }
    }

    suspend fun correctTankLevel(litres: Double, nowMs: Long) {
        db.withTransaction { ledgers.upsert(FuelTracking.correctTankLevel(currentLedger(), litres, nowMs).toEntity()) }
    }

    suspend fun setTankCapacity(litres: Float?) {
        db.withTransaction { ledgers.upsert(currentLedger().copy(capacityL = litres).toEntity()) }
    }

    suspend fun setWarned(warned: Boolean) {
        db.withTransaction { ledgers.upsert(currentLedger().copy(warned = warned).toEntity()) }
    }

    // ---- erase ---------------------------------------------------------------------------

    /** Remove every ride, the in-progress checkpoint and the tank, in one transaction. */
    suspend fun deleteAllRideData() {
        db.withTransaction {
            rides.deleteAll()
            checkpoints.delete()
            failureHook("delete-before-ledger")
            ledgers.delete()
        }
    }

    private fun toEntity(ride: NewRide) = RideEntity(
        startWallMs = ride.startWallMs,
        endWallMs = ride.endWallMs,
        durationMs = ride.durationMs,
        distanceKm = ride.distanceKm,
        averageKmh = ride.averageKmh,
        topKmh = ride.topKmh,
        fuelLitres = ride.fuelLitres,
        fuelCost = ride.fuelLitres?.let { it * ride.fuelPrice },
        fuelModel = if (ride.fuelLitres != null) FuelTracking.FUEL_MODEL else null,
        route = RouteCodec.encode(ride.route),
    )
}
