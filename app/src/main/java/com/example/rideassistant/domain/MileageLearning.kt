package com.example.rideassistant.domain

/**
 * Works out the bike's real mileage from two fills to the top. The kilometres Ride Assistant tracked
 * between them, divided by the litres the second fill took, is the bike's km/L over that stretch.
 *
 * The fuel estimate runs on two figures (steady mileage near 50 and at 70 km/h), so both are scaled by
 * the same factor: how much more or less petrol the bike really used than the estimate said it would.
 * That keeps the shape of the speed curve and only moves its level.
 */
object MileageLearning {
    /** Less riding than this says too little about the bike. */
    const val MIN_KM = 30f
    private const val MIN_LITRES = 0.5f
    private const val PLAUSIBLE_MIN_KMPL = 8f
    private const val PLAUSIBLE_MAX_KMPL = 150f

    /** What was learned: the measured km/L, over [km], and the two scaled estimate figures. */
    data class Learned(val kmpl: Float, val km: Float, val economy: Float, val fast: Float)

    /** Why nothing was learned. */
    enum class Refusal { TooLittleRiding, DoesNotAddUp }

    sealed interface Result {
        data class Success(val learned: Learned) : Result
        data class Refused(val reason: Refusal, val km: Float) : Result
    }

    /**
     * [km] is the distance tracked since the last fill, [estimatedLitres] what the estimate said it
     * used, and [addedLitres] what the second fill actually took.
     */
    fun fromFullTanks(economy: Float, fast: Float, km: Float, estimatedLitres: Float, addedLitres: Float): Result {
        if (!(km >= MIN_KM) || !(addedLitres >= MIN_LITRES) || !(estimatedLitres > 0f)) {
            return Result.Refused(Refusal.TooLittleRiding, if (km.isFinite()) km else 0f)
        }
        val measured = km / addedLitres
        if (!(measured in PLAUSIBLE_MIN_KMPL..PLAUSIBLE_MAX_KMPL)) return Result.Refused(Refusal.DoesNotAddUp, km)
        val scale = estimatedLitres / addedLitres
        val newEconomy = round1(economy * scale).coerceIn(5f, 300f)
        val newFast = round1(fast * scale).coerceIn(5f, 300f)
        return Result.Success(Learned(round1(measured), km, newEconomy, newFast))
    }

    /** The "fast" figure that goes with a single mileage the rider typed, in the ratio of the defaults. */
    fun fastFor(economy: Float): Float = round1(economy * (FuelEstimate.DEFAULT_FAST / FuelEstimate.DEFAULT_ECONOMY))

    private fun round1(v: Float) = Math.round(v * 10f) / 10f
}
