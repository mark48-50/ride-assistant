package com.example.rideassistant.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MileageLearningTest {
    private fun success(r: MileageLearning.Result) = (r as MileageLearning.Result.Success).learned

    @Test fun measuresKmPerLitreFromTheDistanceAndTheLitresTheSecondFillTook() {
        // 200 km, the estimate said 3.6 L, the pump gave 4.0 L: the bike did 50 km/L.
        val learned = success(MileageLearning.fromFullTanks(62.5f, 55f, 200f, 3.6f, 4.0f))
        assertEquals(50.0f, learned.kmpl, 0.05f)
        assertEquals(200f, learned.km, 0f)
    }

    @Test fun scalesBothFiguresByHowFarTheEstimateWasOff() {
        // The estimate expected 3.6 L but the bike took 4.0 L: it is 10% thirstier than estimated.
        val learned = success(MileageLearning.fromFullTanks(62.5f, 55f, 200f, 3.6f, 4.0f))
        assertEquals(56.3f, learned.economy, 0.15f)
        assertEquals(49.5f, learned.fast, 0.06f)
    }

    @Test fun anEstimateThatWasRightChangesNothing() {
        val learned = success(MileageLearning.fromFullTanks(62.5f, 55f, 125f, 2.0f, 2.0f))
        assertEquals(62.5f, learned.economy, 0.01f)
        assertEquals(55f, learned.fast, 0.01f)
    }

    @Test fun refusesToLearnFromTooLittleRiding() {
        val result = MileageLearning.fromFullTanks(62.5f, 55f, 12f, 0.2f, 0.3f)
        assertTrue(result is MileageLearning.Result.Refused)
        assertEquals(MileageLearning.Refusal.TooLittleRiding, (result as MileageLearning.Result.Refused).reason)
        assertEquals(12f, result.km, 0f)
    }

    @Test fun refusesWhenNothingWasTrackedOrNothingWasAdded() {
        assertTrue(MileageLearning.fromFullTanks(62.5f, 55f, 0f, 0f, 3f) is MileageLearning.Result.Refused)
        assertTrue(MileageLearning.fromFullTanks(62.5f, 55f, 100f, 1.6f, 0f) is MileageLearning.Result.Refused)
        assertTrue(MileageLearning.fromFullTanks(62.5f, 55f, Float.NaN, 1.6f, 2f) is MileageLearning.Result.Refused)
    }

    @Test fun refusesFiguresNoBikeCouldGive() {
        // 300 km on 0.5 L would be 600 km/L; 50 km on 12 L would be 4 km/L.
        val tooGood = MileageLearning.fromFullTanks(62.5f, 55f, 300f, 4.8f, 0.5f)
        val tooBad = MileageLearning.fromFullTanks(62.5f, 55f, 50f, 0.8f, 12f)
        assertEquals(MileageLearning.Refusal.DoesNotAddUp, (tooGood as MileageLearning.Result.Refused).reason)
        assertEquals(MileageLearning.Refusal.DoesNotAddUp, (tooBad as MileageLearning.Result.Refused).reason)
    }

    @Test fun aSingleTypedMileageKeepsTheDefaultsRatioForTheFastFigure() {
        assertEquals(55f, MileageLearning.fastFor(62.5f), 0.01f)
        assertEquals(44f, MileageLearning.fastFor(50f), 0.01f)
    }
}
