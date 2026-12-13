package com.example.rideassistant.domain

/** Petrol use and range estimates. Port of the Java `FuelEstimate`, same curves and defaults. */
object FuelEstimate {
    const val DEFAULT_PRICE = 111f
    const val DEFAULT_REMINDER_KM = 30f
    const val DAILY_DISTANCE_KM = 40
    const val DEFAULT_ECONOMY = 62.5f
    const val DEFAULT_FAST = 55f
    private const val RESERVE_MILEAGE = 55.0
    private const val MAX_ACCELERATION_KMH_PER_SEC = 45.0
    private const val RANGE_WARMUP_KM = 5.0

    fun mileage(kmh: Double): Double = mileage(kmh, DEFAULT_ECONOMY.toDouble(), DEFAULT_FAST.toDouble())

    fun mileage(kmh: Double, economy: Double, fast: Double): Double {
        val speed = Math.max(0.0, kmh)
        val at65 = economy / 1.04
        val at70 = Math.min(at65, fast)
        if (speed <= 50) {
            val belowPeak = (50 - speed) / 50
            return economy / (1 + 0.32 * belowPeak * belowPeak)
        }
        if (speed <= 65) {
            val abovePeak = (speed - 50) / 15
            return economy / (1 + 0.04 * abovePeak * abovePeak)
        }
        if (speed < 70) {
            val blend = (speed - 65) / 5
            return 1 / ((1 - blend) / at65 + blend / at70)
        }
        val speedRatio = speed / 70
        return at70 / (1 + 0.35 * (speedRatio * speedRatio - 1))
    }

    fun litres(distanceKm: Double, kmh: Double): Double = distanceKm / mileage(kmh)

    fun litres(distanceKm: Double, kmh: Double, economy: Double, fast: Double): Double =
        distanceKm / mileage(kmh, economy, fast)

    fun segmentLitres(
        fromKmh: Double,
        toKmh: Double,
        elapsedMs: Long,
        economy: Double,
        fast: Double,
    ): Double {
        if (elapsedMs <= 0 || elapsedMs > 5000) return 0.0
        val meanSpeed = (fromKmh + toKmh) / 2
        // Blend endpoint and midpoint fuel rates so crossing a speed band is gradual.
        val steady = elapsedMs / 21_600_000.0 * (
            fromKmh / mileage(fromKmh, economy, fast) +
                4 * meanSpeed / mileage(meanSpeed, economy, fast) +
                toKmh / mileage(toKmh, economy, fast)
            )
        val gain = toKmh - fromKmh
        val rate = gain * 1000 / elapsedMs
        if (gain <= 1 || rate <= 2 || rate > MAX_ACCELERATION_KMH_PER_SEC || elapsedMs > 3000) {
            return steady
        }
        // Kinetic energy rises with speed squared. The coefficient approximates
        // fuel for that extra work and rises further during hard acceleration.
        val confidence = Math.min(1.0, (rate - 2) / 3)
        val effort = Math.max(0.0, Math.min(1.0, (rate - 4) / 10))
        val energyGain = (gain - 1) * (fromKmh + toKmh)
        return steady + confidence * energyGain * (0.00000075 + 0.00000065 * effort)
    }

    fun remainingRange(litres: Double): Double = litres * RESERVE_MILEAGE

    fun remainingRange(litres: Double, fastMileage: Double): Double = litres * fastMileage

    fun tankMileage(km: Double, litresUsed: Double, fallback: Double): Double {
        if (km <= 0 || litresUsed <= 0) return fallback
        val fallbackKm = Math.max(0.0, RANGE_WARMUP_KM - km)
        return (km + fallbackKm) / (litresUsed + fallbackKm / fallback)
    }

    fun daysRemaining(remainingLitres: Double, recentKmPerLitre: Double): Double {
        if (remainingLitres < 0) return Double.NaN
        val mileage =
            if (recentKmPerLitre > 0 && recentKmPerLitre.isFinite()) recentKmPerLitre else RESERVE_MILEAGE
        return remainingLitres * mileage / DAILY_DISTANCE_KM
    }

    fun daysRemaining(remainingLitres: Double, recentKmPerLitre: Double, dailyKm: Double): Double {
        if (dailyKm <= 0 || remainingLitres < 0) return Double.NaN
        return remainingLitres * recentKmPerLitre / dailyKm
    }

    fun needsRefill(litres: Double, reminderKm: Double): Boolean =
        litres >= 0 && remainingRange(litres) <= reminderKm

    fun tankFraction(litres: Double, capacity: Double): Float {
        if (capacity <= 0 || litres < 0) return 0f
        return Math.min(1.0, litres / capacity).toFloat()
    }

    fun refillLitres(byAmount: Boolean, entered: Double, price: Double): Double =
        if (byAmount) entered / price else entered
}
