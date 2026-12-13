package com.example.rideassistant.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** A finished ride. [route] is [RouteCodec] bytes. The fuel columns are null for rides with no fuel data. */
@Entity(tableName = "rides", indices = [Index("startWallMs")])
data class RideEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startWallMs: Long,
    val endWallMs: Long,
    val durationMs: Long,
    val distanceKm: Double,
    val averageKmh: Double,
    val topKmh: Double,
    val fuelLitres: Double?,
    val fuelCost: Double?,
    val fuelModel: Int?,
    val route: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        other is RideEntity && id == other.id && startWallMs == other.startWallMs &&
            endWallMs == other.endWallMs && durationMs == other.durationMs &&
            distanceKm == other.distanceKm && averageKmh == other.averageKmh && topKmh == other.topKmh &&
            fuelLitres == other.fuelLitres && fuelCost == other.fuelCost && fuelModel == other.fuelModel &&
            route.contentEquals(other.route)

    override fun hashCode(): Int = 31 * id.hashCode() + startWallMs.hashCode() + route.contentHashCode()
}

/**
 * The ride in progress, rewritten every few seconds so a crash or kill loses almost nothing.
 * One row at most (id 1). Existing means a ride was armed and not yet finalised.
 *
 * [settledKm] and [settledLitres] are the part of this ride already taken off the fuel ledger
 * because the rider logged a refill mid-ride. Finalising only debits what is beyond them.
 */
@Entity(tableName = "ride_checkpoint")
data class CheckpointEntity(
    @PrimaryKey val id: Int = 1,
    val armedAtMs: Long,
    /** Zero until the first fix above 2 km/h. Monotonic milliseconds. */
    val movingSinceMs: Long,
    val rideStartWallMs: Long,
    val lastFixMs: Long,
    val distanceKm: Double,
    val averageKmh: Double,
    val topKmh: Double,
    val fuelLitres: Double?,
    val fuelPrice: Float,
    val fuelModel: Int,
    val settledKm: Double,
    val settledLitres: Double,
    val savedAtWallMs: Long,
)

/** The tank. One row (id 1). See [FuelLedger]. */
@Entity(tableName = "fuel_ledger")
data class FuelLedgerEntity(
    @PrimaryKey val id: Int = 1,
    val remainingL: Float?,
    val capacityL: Float?,
    val lastRefillL: Float,
    val refillAtMs: Long?,
    val kmSinceRefill: Float,
    val litresSinceRefill: Float,
    val warned: Boolean,
)

fun FuelLedgerEntity.toLedger() = FuelLedger(remainingL, capacityL, lastRefillL, refillAtMs, kmSinceRefill, litresSinceRefill, warned)
fun FuelLedger.toEntity() = FuelLedgerEntity(1, remainingL, capacityL, lastRefillL, refillAtMs, kmSinceRefill, litresSinceRefill, warned)

@Dao
interface RideDao {
    @Insert
    suspend fun insert(ride: RideEntity): Long

    /** Oldest first, the order the Java history array had. */
    @Query("SELECT * FROM rides ORDER BY id ASC")
    fun observeAll(): Flow<List<RideEntity>>

    @Query("SELECT * FROM rides ORDER BY id ASC")
    suspend fun all(): List<RideEntity>

    /** The list screen needs no route bytes, so it never loads them. */
    @Query("SELECT id, startWallMs, endWallMs, durationMs, distanceKm, averageKmh, topKmh, fuelLitres, fuelCost FROM rides ORDER BY id ASC")
    fun observeSummaries(): Flow<List<RideRow>>

    @Query("SELECT route FROM rides WHERE id = :id")
    suspend fun routeOf(id: Long): ByteArray?

    @Query("SELECT COUNT(*) FROM rides")
    suspend fun count(): Int

    @Query("DELETE FROM rides")
    suspend fun deleteAll()
}

@Dao
interface CheckpointDao {
    @Query("SELECT * FROM ride_checkpoint WHERE id = 1")
    suspend fun get(): CheckpointEntity?

    @Query("SELECT * FROM ride_checkpoint WHERE id = 1")
    fun observe(): Flow<CheckpointEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(checkpoint: CheckpointEntity)

    @Query("DELETE FROM ride_checkpoint")
    suspend fun delete()
}

@Dao
interface LedgerDao {
    @Query("SELECT * FROM fuel_ledger WHERE id = 1")
    suspend fun get(): FuelLedgerEntity?

    @Query("SELECT * FROM fuel_ledger WHERE id = 1")
    fun observe(): Flow<FuelLedgerEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(ledger: FuelLedgerEntity)

    @Query("DELETE FROM fuel_ledger")
    suspend fun delete()
}

@Database(
    entities = [RideEntity::class, CheckpointEntity::class, FuelLedgerEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class RideDatabase : RoomDatabase() {
    abstract fun rides(): RideDao
    abstract fun checkpoint(): CheckpointDao
    abstract fun ledger(): LedgerDao

    companion object {
        const val FILE_NAME = "rides.db"
    }
}

/** A ride as the list shows it: everything except the route bytes. */
data class RideRow(
    val id: Long,
    val startWallMs: Long,
    val endWallMs: Long,
    val durationMs: Long,
    val distanceKm: Double,
    val averageKmh: Double,
    val topKmh: Double,
    val fuelLitres: Double?,
    val fuelCost: Double?,
)
