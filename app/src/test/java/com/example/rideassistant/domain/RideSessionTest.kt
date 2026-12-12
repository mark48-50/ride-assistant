package com.example.rideassistant.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Boundary and behaviour tests for [RideSession], one per rule in the migration table. */
class RideSessionTest {
    private class TestClock(var elapsed: Long = 0, var wall: Long = 1_000_000L) : Clock {
        override fun elapsedRealtimeMs() = elapsed
        override fun wallClockMs() = wall
    }

    private val clock = TestClock()
    private val session = RideSession(armedAtMs = 500, economyKmpl = 62.5f, fastKmpl = 55f, clock = clock)
    private val env = Environment(
        headphonesConnected = true, musicPlaying = true, budsConnected = true, autoBuds = true, budsMode = 0,
    )

    /** A fix at [t] ms for [kmh], with the float quantisation the platform applies. */
    private fun fix(
        t: Long,
        kmh: Double,
        arrival: Long = t,
        hasSpeed: Boolean = true,
        speedAccuracy: Float? = 0.5f,
        accuracy: Float? = 8f,
        lat: Double = 12.0,
        lon: Double = 77.0,
    ) = Fix(t, arrival, (kmh / 3.6).toFloat(), hasSpeed, speedAccuracy, accuracy, lat, lon)

    private fun accepted(f: Fix, e: Environment = env) = session.onFix(f, e).accepted

    // ---- acceptance ------------------------------------------------------------------

    @Test
    fun rejectsAFixWithoutSpeed() {
        assertFalse(accepted(fix(1000, 20.0, hasSpeed = false)))
        assertTrue(accepted(fix(1000, 20.0)))
    }

    @Test
    fun speedAccuracyOfExactlyTwoIsAcceptedAndJustAboveIsRejected() {
        assertTrue(accepted(fix(1000, 20.0, speedAccuracy = 2.0f)))
        assertFalse(accepted(fix(2000, 20.0, speedAccuracy = 2.01f)))
        // A fix with no speed accuracy at all is accepted.
        assertTrue(accepted(fix(3000, 20.0, speedAccuracy = null)))
    }

    @Test
    fun rejectsFixesBeforeTheRideWasArmed() {
        assertFalse(accepted(fix(499, 20.0)))
        assertTrue(accepted(fix(500, 20.0)))
    }

    @Test
    fun arrivalDelayOfExactlyThreeSecondsIsAcceptedAndOneMoreIsStale() {
        assertTrue(accepted(fix(1000, 20.0, arrival = 4000)))
        assertFalse(accepted(fix(2000, 20.0, arrival = 5001)))
    }

    @Test
    fun duplicateAndOlderTimestampsAreRejected() {
        assertTrue(accepted(fix(5000, 20.0)))
        assertFalse("duplicate time", accepted(fix(5000, 25.0, arrival = 5010)))
        assertFalse("older time", accepted(fix(4000, 25.0, arrival = 5020)))
        assertTrue(accepted(fix(5001, 25.0)))
    }

    @Test
    fun rejectedFixLeavesTheSnapshotUntouched() {
        session.onFix(fix(1000, 30.0), env)
        val before = session.snapshot()
        val result = session.onFix(fix(500, 30.0, speedAccuracy = 9f), env)
        assertFalse(result.accepted)
        assertNull(result.decision)
        assertTrue(result.effects.isEmpty())
        assertEquals(before, result.snapshot)
    }

    @Test
    fun speedIsRoundedToThousandthsFromTheFloatReading() {
        val f = fix(1000, 36.0)
        val result = session.onFix(f, env)
        assertEquals(Math.round(f.speedMps * 3600.0) / 1000.0, result.snapshot.speedKmh, 0.0)
    }

    // ---- ride start and integration --------------------------------------------------

    @Test
    fun movingStartsAboveTwoKmhAndTheFirstMovingFixIntegratesNothing() {
        assertTrue(session.onFix(fix(1000, 2.0), env).effects.none { it is Effect.MovingStarted })
        assertFalse(session.snapshot().moving)
        clock.wall = 90_000
        val first = session.onFix(fix(2000, 10.0, arrival = 2200), env)
        val started = first.effects.filterIsInstance<Effect.MovingStarted>().single()
        assertEquals(2000L, started.elapsedRealtimeMs)
        assertEquals(90_000L - 200L, started.wallClockMs)
        assertEquals(0.0, first.snapshot.distanceKm, 0.0)
        assertTrue(first.effects.none { it is Effect.SegmentIntegrated })
        val second = session.onFix(fix(3000, 10.0), env)
        assertTrue(second.snapshot.distanceKm > 0)
        assertEquals(1, second.effects.filterIsInstance<Effect.SegmentIntegrated>().size)
    }

    @Test
    fun aGapOfExactlyFiveSecondsIsIntegratedAndOneMillisecondMoreIsNot() {
        session.onFix(fix(1000, 36.0), env)
        val at5000 = session.onFix(fix(6000, 36.0), env)
        assertEquals(5000L, at5000.snapshot.observedMs)
        val after = session.onFix(fix(11001, 36.0), env)
        assertEquals("a 5001 ms gap adds nothing", 5000L, after.snapshot.observedMs)
        assertEquals(at5000.snapshot.distanceKm, after.snapshot.distanceKm, 0.0)
    }

    @Test
    fun segmentSpeedIsTheMeanOfTwoFixesAndDistanceIsKmh() {
        session.onFix(fix(1000, 36.0), env)
        val r = session.onFix(fix(2000, 36.0), env)
        // 1 s at about 36 km/h is about 10 m.
        assertEquals(0.01, r.snapshot.distanceKm, 0.0001)
        assertEquals(36.0, r.snapshot.averageKmh, 0.01)
    }

    @Test
    fun averageAndTopIgnoreStopsBeforeMovementButCountLaterOnes() {
        session.onFix(fix(1000, 0.0), env)
        session.onFix(fix(2000, 0.0), env)
        assertEquals(0.0, session.snapshot().averageKmh, 0.0)
        session.onFix(fix(3000, 40.0), env)
        session.onFix(fix(4000, 40.0), env)
        session.onFix(fix(5000, 0.0), env)
        session.onFix(fix(6000, 0.0), env)
        val s = session.snapshot()
        assertEquals(40.0, s.topKmh, 0.01)
        assertEquals(3000L, s.observedMs)
        assertTrue(s.averageKmh < 40.0 && s.averageKmh > 0.0)
    }

    // ---- route capture ----------------------------------------------------------------

    @Test
    fun routePointsAreSpacedAtLeastTwoSecondsApart() {
        session.onFix(fix(1000, 30.0), env) // moving starts, first point at once
        assertEquals(1, session.snapshot().routePointCount)
        session.onFix(fix(2999, 30.0), env) // 1999 ms later
        assertEquals(1, session.snapshot().routePointCount)
        session.onFix(fix(3000, 30.0), env) // exactly 2000 ms after the first point
        assertEquals(2, session.snapshot().routePointCount)
    }

    @Test
    fun routePointsNeedHorizontalAccuracyOfThirtyMetresOrBetter() {
        session.onFix(fix(1000, 30.0, accuracy = 30f), env)
        assertEquals(1, session.snapshot().routePointCount)
        session.onFix(fix(3000, 30.0, accuracy = 30.01f), env)
        assertEquals(1, session.snapshot().routePointCount)
        session.onFix(fix(5000, 30.0, accuracy = null), env)
        assertEquals(1, session.snapshot().routePointCount)
        session.onFix(fix(7000, 30.0, accuracy = 29f), env)
        assertEquals(2, session.snapshot().routePointCount)
    }

    @Test
    fun routePointEncodingIsOffsetThenFiveDecimalPlacesThenTenthsOfKmh() {
        session.onFix(fix(1000, 36.0, lat = 12.3456789, lon = 77.9876543), env)
        val p = session.route.single()
        assertEquals(0L, p.offsetMs)
        assertEquals(1234568L, p.lat1e5)
        assertEquals(7798765L, p.lon1e5)
        assertEquals(360L, p.speed10)
        session.onFix(fix(3000, 36.0, lat = 12.0, lon = 77.0), env)
        assertEquals(2000L, session.route.last().offsetMs)
    }

    @Test
    fun noRoutePointBeforeMovementStarts() {
        session.onFix(fix(1000, 1.0), env)
        session.onFix(fix(3000, 2.0), env)
        assertEquals(0, session.snapshot().routePointCount)
    }

    // ---- dial range --------------------------------------------------------------------

    @Test
    fun dialRangeIsOnlyEvaluatedOnceMoving() {
        session.onFix(fix(1000, 0.0), env)
        assertEquals(DialRange.LOW, session.snapshot().dialMax)
        // A first fix above 75 jumps straight to 120.
        val fresh = RideSession(0, 62.5f, 55f, clock)
        assertEquals(DialRange.HIGH, fresh.onFix(fix(1000, 80.0), env).snapshot.dialMax)
    }

    @Test
    fun dialContinuityNeedsGapsOfTwoSecondsOrLess() {
        // Held above 50 with 2000 ms gaps: 90 on the third fix (4000 ms after the first).
        val steady = RideSession(0, 62.5f, 55f, clock)
        steady.onFix(fix(1000, 55.0), env)
        steady.onFix(fix(3000, 55.0), env)
        assertEquals(DialRange.MID, steady.onFix(fix(5000, 55.0), env).snapshot.dialMax)
        // The same with 2001 ms gaps restarts the timer at every fix, so it never qualifies.
        val gappy = RideSession(0, 62.5f, 55f, clock)
        gappy.onFix(fix(1000, 55.0), env)
        gappy.onFix(fix(3001, 55.0), env)
        assertEquals(DialRange.LOW, gappy.onFix(fix(5002, 55.0), env).snapshot.dialMax)
    }

    // ---- policy, music and earbuds -----------------------------------------------------

    private fun runStopped(from: Long, to: Long, step: Long = 500) {
        var t = from
        while (t <= to) { session.onFix(fix(t, 0.0), env); t += step }
    }

    @Test
    fun pauseAtStopFiresOnceAndOnlyAfterFiveSecondsAndOnlyIfMoving() {
        // Stopped before ever moving never pauses.
        runStopped(1000, 12000)
        // Now move, then stop.
        session.onFix(fix(13000, 30.0), env)
        session.onFix(fix(14000, 30.0), env)
        val effects = ArrayList<Effect>()
        var t = 15000L
        var pausedAt = -1L
        while (t <= 22000) {
            val result = session.onFix(fix(t, 0.0), env)
            if (result.effects.any { it == Effect.PauseAtStop }) {
                effects += Effect.PauseAtStop
                if (pausedAt < 0) pausedAt = t
            }
            t += 500
        }
        assertEquals("pause only once per stop", 1, effects.size)
        assertEquals("pause 5000 ms after the first stopped fix", 20000L, pausedAt)
    }

    @Test
    fun anInvalidFixDuringAStopDoesNotRestartTheCountdown() {
        session.onFix(fix(1000, 30.0), env)
        session.onFix(fix(2000, 30.0), env)
        session.onFix(fix(3000, 0.0), env)
        session.onFix(fix(3500, 0.0, hasSpeed = false), env) // ignored
        session.onFix(fix(4000, 0.0), env)
        val result = session.onFix(fix(8000, 0.0), env)
        assertTrue(result.effects.any { it == Effect.PauseAtStop })
    }

    @Test
    fun volumeIsAppliedOncePerBandAndNeverAtAStop() {
        val first = session.onFix(fix(1000, 30.0), env)
        assertEquals(listOf(35), first.effects.filterIsInstance<Effect.ApplyVolume>().map { it.percent })
        val again = session.onFix(fix(2000, 31.0), env)
        assertTrue(again.effects.none { it is Effect.ApplyVolume })
        // Go fast, hold it for 5 s.
        var t = 3000L
        val volumes = ArrayList<Int>()
        while (t <= 10000) {
            volumes += session.onFix(fix(t, 60.0), env).effects.filterIsInstance<Effect.ApplyVolume>().map { it.percent }
            t += 1000
        }
        assertEquals(listOf(80), volumes)
        // The stopped band has volume 0 but it is never applied.
        var stoppedEffects = 0
        t = 11000
        while (t <= 20000) {
            stoppedEffects += session.onFix(fix(t, 0.0), env).effects.count { it is Effect.ApplyVolume }
            t += 1000
        }
        assertEquals(0, stoppedEffects)
    }

    @Test
    fun noMusicOrNoHeadphonesSuppressesPauseAndVolumeAndReportsWhy() {
        val silent = env.copy(musicPlaying = false)
        val r = session.onFix(fix(1000, 30.0), silent)
        assertTrue(r.effects.contains(Effect.MusicInactive))
        assertTrue(r.effects.none { it is Effect.ApplyVolume })
        val bare = env.copy(headphonesConnected = false)
        val r2 = session.onFix(fix(2000, 30.0), bare)
        assertTrue(r2.effects.contains(Effect.HeadphonesDisconnected))
        assertTrue(r2.effects.contains(Effect.MusicInactive))
        // The volume is applied once the music is back, since the marker was cleared.
        val r3 = session.onFix(fix(3000, 30.0), env)
        assertEquals(1, r3.effects.count { it is Effect.ApplyVolume })
    }

    @Test
    fun everyAcceptedFixReportsTheObservedSpeedFirst() {
        val r = session.onFix(fix(1000, 30.0), env)
        val observed = r.effects.filterIsInstance<Effect.SpeedObserved>().single()
        assertEquals(30.0, observed.speedKmh, 0.01)
        assertEquals(1000L, observed.elapsedRealtimeMs)
    }

    @Test
    fun earbudRequestsAreThrottledAndSingleFlight() {
        val first = session.onFix(fix(10000, 30.0), env)
        val request = first.effects.filterIsInstance<Effect.RequestBudsMode>().single()
        assertEquals(1, request.mode)
        // Still waiting for the earbuds: no second request however many fixes arrive.
        val during = session.onFix(fix(11000, 30.0), env)
        assertTrue(during.effects.none { it is Effect.RequestBudsMode })
        // Acknowledge. The mode is now 1, so nothing more to ask.
        val ack = session.onBudsResult(SpeedPolicy.Band.SLOW, true, null, false)
        assertEquals(listOf<Effect>(Effect.StatusChanged(null)), ack)
        val after = session.onFix(fix(12000, 30.0), env.copy(budsMode = 1))
        assertTrue(after.effects.none { it is Effect.RequestBudsMode })
    }

    @Test
    fun aFailedRequestIsRetriedOnlyFiveSecondsAfterTheLastAttempt() {
        session.onFix(fix(10000, 30.0), env) // attempt at 10000
        val failure = session.onBudsResult(SpeedPolicy.Band.SLOW, false, "No earbuds", false)
        assertEquals(listOf<Effect>(Effect.StatusChanged("No earbuds")), failure)
        assertTrue(session.onFix(fix(14999, 30.0), env).effects.none { it is Effect.RequestBudsMode })
        assertTrue(session.onFix(fix(15000, 30.0), env).effects.any { it is Effect.RequestBudsMode })
    }

    @Test
    fun manualOverrideAndCloseSuppressEarbudResults() {
        session.onFix(fix(10000, 30.0), env)
        assertTrue(session.onBudsResult(SpeedPolicy.Band.SLOW, true, null, manualOverride = true).isEmpty())
        session.onFix(fix(16000, 30.0), env) // new request, since nothing was applied
        session.close()
        assertTrue(session.onBudsResult(SpeedPolicy.Band.SLOW, true, null, false).isEmpty())
    }

    @Test
    fun earbudAutomationStaysQuietWhenManualOrDisconnected() {
        val manual = env.copy(autoBuds = false)
        assertTrue(session.onFix(fix(10000, 30.0), manual).effects.none { it is Effect.RequestBudsMode })
        val gone = env.copy(budsConnected = false)
        assertTrue(session.onFix(fix(11000, 30.0), gone).effects.none { it is Effect.RequestBudsMode })
        // Volume still follows speed during a manual override.
        val s2 = RideSession(0, 62.5f, 55f, clock)
        assertTrue(s2.onFix(fix(1000, 30.0), manual).effects.any { it is Effect.ApplyVolume })
    }

    @Test
    fun pendingEarbudModeIsPublishedWhileTheDelayRuns() {
        // Cruise at 30, then go fast: FAST becomes pending for 5 s.
        session.onFix(fix(10000, 30.0), env)
        session.onBudsResult(SpeedPolicy.Band.SLOW, true, null, false)
        val pendingEnv = env.copy(budsMode = 1)
        val r = session.onFix(fix(11000, 60.0), pendingEnv)
        assertEquals(8, r.snapshot.budsPendingMode)
        assertEquals(16000L, r.snapshot.budsSwitchAtMs)
        assertEquals(SpeedPolicy.Band.FAST, r.decision!!.pendingBand)
        // Automation off: nothing pending is published, but the policy view still shows it.
        val manual = session.onFix(fix(12000, 60.0), pendingEnv.copy(autoBuds = false))
        assertNull(manual.snapshot.budsPendingMode)
        assertEquals(0L, manual.snapshot.budsSwitchAtMs)
        assertNotNull(manual.decision!!.pendingBand)
    }

    // ---- summary -------------------------------------------------------------------------

    @Test
    fun noSummaryUntilTheBikeHasMoved() {
        session.onFix(fix(1000, 0.0), env)
        assertNull(session.summary())
    }

    @Test
    fun summaryDurationRunsFromFirstMovementToTheClock() {
        session.onFix(fix(1000, 36.0), env)
        session.onFix(fix(2000, 36.0), env)
        clock.elapsed = 61_000
        val s = session.summary()!!
        assertEquals(60_000L, s.durationMs)
        assertEquals(1, s.route.size)
        assertEquals(session.snapshot().distanceKm, s.distanceKm, 0.0)
        assertEquals(36.0, s.topKmh, 0.01)
        clock.elapsed = 0
        assertEquals("duration never goes negative", 0L, session.summary()!!.durationMs)
    }
}
