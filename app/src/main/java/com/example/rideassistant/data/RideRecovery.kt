package com.example.rideassistant.data

/** The outcome of reading an interrupted ride's checkpoint. [ride] is null when it cannot be dated. */
class Recovery(val totals: RecoveredRide, val ride: NewRide?)

/**
 * Port of the decision in `RideHistory.recoverInterruptedRide`. Pure, so it can be tested
 * without a database.
 *
 * Totals are salvageable when the bike had moved and a fix came after that. The duration is
 * from the first moving fix to the last one seen. The start time is the saved wall-clock
 * start, or rebuilt from the monotonic clock if that is unknown and the clock has not been
 * reset by a reboot. Without a start time the totals are still reported but no ride is stored.
 * Route points lived only in memory, so a recovered ride has none.
 */
object RideRecovery {
    fun recover(checkpoint: CheckpointEntity, elapsedNowMs: Long, wallNowMs: Long): Recovery? {
        val movement = checkpoint.movingSinceMs
        val fix = checkpoint.lastFixMs
        if (!(movement > 0 && fix >= movement)) return null
        val duration = fix - movement
        var start = if (checkpoint.rideStartWallMs > 0) checkpoint.rideStartWallMs else -1L
        if (start < 0 && fix <= elapsedNowMs) start = wallNowMs - (elapsedNowMs - movement)
        val totals = RecoveredRide(duration, checkpoint.distanceKm, checkpoint.averageKmh, checkpoint.topKmh)
        val ride = if (start > 0) {
            NewRide(
                startWallMs = start,
                endWallMs = start + duration,
                durationMs = duration,
                distanceKm = checkpoint.distanceKm,
                averageKmh = checkpoint.averageKmh,
                topKmh = checkpoint.topKmh,
                fuelLitres = checkpoint.fuelLitres,
                fuelPrice = checkpoint.fuelPrice,
                route = emptyList(),
            )
        } else {
            null
        }
        return Recovery(totals, ride)
    }
}
