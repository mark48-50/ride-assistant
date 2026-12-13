package com.example.rideassistant.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideAudioMachineTest {
    private class FakePlayer(override val packageName: String = "app", var state: PlayState = PlayState.PLAYING, var track: String = "t1") : PlayerHandle {
        var plays = 0; var pauses = 0; var keys = 0; var keyAccepted = true
        var listener: PlayerListener? = null
        override fun state() = state
        override fun trackKey() = track
        override fun sameSession(other: PlayerHandle) = other === this
        override fun play() { plays++ }
        override fun pause() { pauses++; state = PlayState.PAUSED }
        override fun sendPlayKey(): Boolean { keys++; return keyAccepted }
        override fun observe(listener: PlayerListener?) { this.listener = listener }
    }

    private class Harness {
        var now = 1_000_000L
        var headphones = true
        var selected = "app"
        var player: FakePlayer? = FakePlayer()
        var volume = 10
        val max = 15
        val volumeWrites = mutableListOf<Int>()
        val windows = mutableListOf<Long?>()
        val pending = mutableMapOf<AudioTimer, Long>()
        val timers = object : AudioTimers {
            override fun post(timer: AudioTimer, delayMs: Long) { pending[timer] = now + delayMs }
            override fun cancel(timer: AudioTimer) { pending.remove(timer) }
        }
        val env = object : RideAudioEnv {
            override val nowMs get() = now
            override fun hasHeadphoneOutput() = headphones
            override fun selectedPackage() = selected
            override fun currentPlayer(): PlayerHandle? = player
            override fun volume() = volume
            override fun maxVolume() = max
            override fun setVolume(step: Int) { volume = step; volumeWrites += step }
            override fun resumeWindowChanged(until: Long?) { windows += until }
        }
        val machine = RideAudioMachine(env, timers)

        /** Advance time, running due timers in order. */
        fun advance(ms: Long) {
            val end = now + ms
            while (true) {
                val next = pending.entries.filter { it.value <= end }.minByOrNull { it.value } ?: break
                now = maxOf(now, next.value); pending.remove(next.key); machine.runTimer(next.key)
            }
            now = end
        }
    }

    private fun stopped(h: Harness = Harness()): Harness {
        h.machine.pauseAtStop()
        return h
    }

    @Test
    fun pauseOnlyHappensWhenThereAreHeadphonesAndMusicIsPlaying() {
        val none = Harness().apply { headphones = false }; none.machine.pauseAtStop()
        assertEquals(0, none.player!!.pauses)
        val idle = Harness().apply { player!!.state = PlayState.PAUSED }; idle.machine.pauseAtStop()
        assertEquals(0, idle.player!!.pauses)
        val noPlayer = Harness().apply { player = null }; noPlayer.machine.pauseAtStop()
        val ok = stopped()
        assertEquals(1, ok.player!!.pauses)
        assertEquals(150L, ok.pending[AudioTimer.CHECK]!! - ok.now)
        assertTrue(ok.machine.isPaused)
    }

    @Test
    fun aConfirmedPauseOpensAOneTwentySecondWindow() {
        val h = stopped(); h.advance(150)
        assertEquals(listOf<Long?>(h.now + 120_000 - 0), h.windows.map { it })   // opened at the 150 ms check
        assertEquals(120_000L, RideAudioMachine.RESUME_WINDOW_MS)
    }

    @Test
    fun movingAgainResumesTheSameTrackWithAFadeFromZero() {
        val h = stopped(); h.advance(150)
        h.machine.onSpeed(30.0, h.now)
        assertEquals(1, h.player!!.plays)
        assertEquals(0, h.volume)                            // faded in from silence
        h.player!!.state = PlayState.PLAYING                 // the app took the play
        h.machine.onPlaybackStateChanged()
        assertFalse(h.machine.isPaused)
        assertEquals(listOf<Long?>(h.windows[0], null), h.windows)
        h.advance(0)                                         // ramp posted at 0
        assertEquals(1, h.volume); assertEquals(2, h.volume + 1)
        h.advance(230 * 20)
        assertEquals(10, h.volume)                           // back to where it was
        assertEquals((1..10).toList(), h.volumeWrites.drop(1))   // one step per 230 ms
    }

    @Test
    fun theRampMovesOneStepEvery230Ms() {
        val h = Harness().apply { volume = 5 }
        h.machine.applyPercent(80)                           // 15 * 0.8 = 12
        h.advance(0); assertEquals(6, h.volume)
        h.advance(229); assertEquals(6, h.volume)
        h.advance(1); assertEquals(7, h.volume)
        h.advance(230 * 10); assertEquals(12, h.volume)
        h.machine.applyPercent(0); h.advance(230 * 20); assertEquals(0, h.volume)
    }

    @Test
    fun noResumeWhenTheLastMovingFixIsOlderThanThreeSeconds() {
        val h = stopped(); h.advance(150)
        h.machine.onSpeed(30.0, h.now - 3_001)
        h.advance(250)
        assertEquals(0, h.player!!.plays)
        h.machine.onSpeed(30.0, h.now - 3_000)
        h.advance(250); assertEquals(1, h.player!!.plays)
    }

    @Test
    fun aStandingStopNeverResumes() {
        val h = stopped(); h.advance(150)
        h.machine.onSpeed(0.0, h.now)
        h.advance(60_000)
        assertEquals(0, h.player!!.plays)
        assertTrue(h.machine.isPaused)
    }

    @Test
    fun theFirstAttemptUsesTransportControlsAndLaterOnesUseThePlayKey() {
        val h = stopped(); h.advance(150)
        h.machine.onSpeed(30.0, h.now)
        assertEquals(1, h.player!!.plays); assertEquals(0, h.player!!.keys)
        h.advance(2_500); h.machine.onSpeed(30.0, h.now)     // still paused: window ended, then a 750 ms wait
        h.advance(750); h.machine.onSpeed(30.0, h.now)
        assertEquals(1, h.player!!.keys)
        h.player!!.keyAccepted = false
        h.advance(750 + 2_500); h.machine.onSpeed(30.0, h.now); h.advance(1000)
        assertTrue(h.player!!.plays >= 2)                    // key refused: falls back to play()
    }

    @Test
    fun anUnconfirmedPauseIsDroppedAfterThreeSeconds() {
        val h = Harness(); h.machine.pauseAtStop()
        h.player!!.state = PlayState.PLAYING                 // the app ignored the pause
        h.advance(2_900); assertTrue(h.machine.isPaused)
        h.advance(400); assertFalse(h.machine.isPaused)   // the 3,000 ms check lands on the 3,150 ms tick
        assertTrue(h.windows.isEmpty())
    }

    @Test
    fun theResumeWindowEndsAfterOneHundredTwentySeconds() {
        val h = stopped(); h.advance(150)
        h.advance(119_000); assertTrue(h.machine.isPaused)
        h.advance(1_300); assertFalse(h.machine.isPaused)
        assertNull(h.windows.last())
    }

    @Test
    fun aChangedTrackADestroyedSessionLostHeadphonesOrTheRidersOwnControlAllClearThePause() {
        fun armed() = stopped().also { it.advance(150) }
        armed().let { it.machine.onMetadataChanged("t2"); assertFalse(it.machine.isPaused) }
        armed().let { it.machine.onMetadataChanged("t1"); assertTrue(it.machine.isPaused) }
        armed().let { it.machine.onSessionDestroyed(); assertFalse(it.machine.isPaused) }
        armed().let { it.machine.headphonesDisconnected(); assertFalse(it.machine.isPaused) }
        armed().let { it.machine.userControl(); assertFalse(it.machine.isPaused) }
        armed().let { it.headphones = false; it.advance(250); assertFalse(it.machine.isPaused) }
        armed().let { it.selected = "other"; it.advance(250); assertFalse(it.machine.isPaused) }
        armed().let { it.player!!.state = PlayState.STOPPED; it.machine.onPlaybackStateChanged(); assertFalse(it.machine.isPaused) }
    }

    @Test
    fun anotherPlayerStartingMeansWeDoNotResume() {
        val h = stopped(); h.advance(150)
        h.player = FakePlayer(packageName = "app", state = PlayState.PLAYING)   // a different session is playing
        h.machine.onSpeed(30.0, h.now)
        h.advance(300)
        assertFalse(h.machine.isPaused)
    }

    @Test
    fun theRidersVolumeChangeDuringAFadeStopsTheFade() {
        val h = stopped(); h.advance(150)
        h.machine.onSpeed(30.0, h.now)
        h.player!!.state = PlayState.PLAYING; h.machine.onPlaybackStateChanged()
        h.volume = 7                                         // the rider turned the volume
        h.advance(0)
        assertEquals(7, h.volume)
    }

    @Test
    fun closeCancelsTimersAndReleasesThePlayer() {
        val h = stopped(); h.machine.close()
        assertTrue(h.pending.isEmpty()); assertNull(h.player!!.listener)
    }
}
