package com.example.rideassistant.media

enum class PlayState { NONE, STOPPED, ERROR, PAUSED, PLAYING, OTHER }

/** What the machine hears from the player it paused. */
interface PlayerListener {
    fun onPlaybackStateChanged()
    fun onMetadataChanged(trackKey: String)
    fun onSessionDestroyed()
}

/** A media session the ride may pause and resume. The Android version wraps a MediaController. */
interface PlayerHandle {
    val packageName: String
    fun state(): PlayState
    fun trackKey(): String
    fun sameSession(other: PlayerHandle): Boolean
    fun play()
    fun pause()

    /** Send an explicit PLAY media key. False if nobody took it. */
    fun sendPlayKey(): Boolean
    fun observe(listener: PlayerListener?)
}

enum class AudioTimer { CHECK, RAMP }

/** Single-slot timers. Posting a timer replaces any pending one of the same kind. */
interface AudioTimers {
    fun post(timer: AudioTimer, delayMs: Long)
    fun cancel(timer: AudioTimer)
}

/** Everything the machine reads or changes outside itself, so it can run on a fake. */
interface RideAudioEnv {
    val nowMs: Long
    fun hasHeadphoneOutput(): Boolean
    fun selectedPackage(): String
    fun currentPlayer(): PlayerHandle?
    fun volume(): Int
    fun maxVolume(): Int
    fun setVolume(step: Int)

    /** The resume window opened (its end time) or was cleared (null). */
    fun resumeWindowChanged(until: Long?)
}

/**
 * Pause music at a stop and resume the same track, with a fade, when the bike moves again within
 * [RESUME_WINDOW_MS]. A port of `RideAudio` with its timers intact: first check 150 ms, re-check
 * 250 ms, pause confirmation 3,000 ms, resume only if a moving fix was within 3,000 ms, attempt
 * windows 2,500 ms then 750 ms, volume step 230 ms. Not thread safe: call from one thread.
 */
class RideAudioMachine(
    private val env: RideAudioEnv,
    private val timers: AudioTimers,
) : PlayerListener {
    private var pausedPlayer: PlayerHandle? = null
    private var pausedAt = 0L
    private var resumeUntil = 0L
    private var lastMovingFix = -1L
    private var attemptUntil = 0L
    private var attempts = 0
    private var pauseVolume = 0
    private var targetVolume = 0
    private var lastFadeStep = 0
    private var pauseConfirmed = false
    private var fading = false
    private var attempting = false
    private var pausedTrack = ""
    private var selectedPackage = ""
    private var resumeWindowOpen = false

    val isPaused: Boolean get() = pausedPlayer != null

    fun pauseAtStop() {
        if (!env.hasHeadphoneOutput()) return
        val player = env.currentPlayer() ?: return
        if (player.state() != PlayState.PLAYING) return
        clearPause()
        cancelRamp()
        pausedPlayer = player
        pausedAt = env.nowMs
        pauseVolume = env.volume()
        pausedTrack = player.trackKey()
        selectedPackage = env.selectedPackage()
        player.observe(this)
        player.pause()
        timers.post(AudioTimer.CHECK, FIRST_CHECK_MS)
    }

    fun onSpeed(speed: Double, fixTime: Long) {
        lastMovingFix = if (speed > 2) fixTime else -1
        if (pausedPlayer != null && speed > 2) checkResume()
    }

    fun runTimer(timer: AudioTimer) = when (timer) {
        AudioTimer.CHECK -> checkResume()
        AudioTimer.RAMP -> ramp()
    }

    override fun onPlaybackStateChanged() = checkResume()

    override fun onMetadataChanged(trackKey: String) {
        if (pausedPlayer != null && trackKey != pausedTrack) clearPause()
    }

    override fun onSessionDestroyed() = clearPause()

    /** The rider used the transport controls themselves: drop the pause and any resume. */
    fun userControl() = clearPause()

    private fun checkResume() {
        timers.cancel(AudioTimer.CHECK)
        val paused = pausedPlayer ?: return
        val now = env.nowMs
        val playback = paused.state()
        if (!env.hasHeadphoneOutput() || selectedPackage != env.selectedPackage() ||
            playback == PlayState.NONE || playback == PlayState.STOPPED || playback == PlayState.ERROR
        ) {
            clearPause()
            return
        }
        if (pauseConfirmed && playback == PlayState.PLAYING) {
            val resumed = attempting
            attempting = false
            clearPause()
            if (resumed) timers.post(AudioTimer.RAMP, 0)
            return
        }
        if (if (pauseConfirmed) now >= resumeUntil else now - pausedAt >= PAUSE_CONFIRM_MS) {
            clearPause()
            return
        }
        if (playback == PlayState.PAUSED && !pauseConfirmed) {
            pauseConfirmed = true
            resumeUntil = now + RESUME_WINDOW_MS
            resumeWindowOpen = true
            env.resumeWindowChanged(resumeUntil)
        }
        if (attempting && now >= attemptUntil) {
            cancelRamp()
            attemptUntil = now + RETRY_WINDOW_MS
        }
        if (!attempting && now >= attemptUntil && pauseConfirmed && playback == PlayState.PAUSED &&
            lastMovingFix >= 0 && now - lastMovingFix <= MOVING_FRESH_MS
        ) {
            val active = env.currentPlayer()
            if (active != null && !active.sameSession(paused) && active.state() == PlayState.PLAYING) {
                clearPause()
                return
            }
            tryResume(paused, now)
        }
        timers.post(AudioTimer.CHECK, RECHECK_MS)
    }

    private fun tryResume(player: PlayerHandle, now: Long) {
        targetVolume = pauseVolume
        fading = true
        attempting = true
        env.setVolume(0)
        lastFadeStep = env.volume()
        attemptUntil = now + FIRST_ATTEMPT_MS
        if (attempts++ == 0) {
            player.play()
        } else {
            // An explicit PLAY key is safe to retry even if the player is slow to update.
            if (!player.sendPlayKey()) player.play()
        }
    }

    fun applyPercent(percent: Int) {
        targetVolume = Math.round(env.maxVolume() * percent / 100f)
        if (!attempting) {
            timers.cancel(AudioTimer.RAMP)
            timers.post(AudioTimer.RAMP, 0)
        }
    }

    fun musicInactive() {
        if (!fading) timers.cancel(AudioTimer.RAMP)
    }

    fun headphonesDisconnected() {
        clearPause()
        cancelRamp()
    }

    private fun ramp() {
        val current = env.volume()
        if (fading && current != lastFadeStep) {
            fading = false
            return
        }
        if (current != targetVolume) {
            val step = current + Integer.signum(targetVolume - current)
            env.setVolume(step)
            if (env.volume() == step) {
                lastFadeStep = step
                if (step != targetVolume) {
                    timers.post(AudioTimer.RAMP, RAMP_STEP_MS)
                    return
                }
            }
        }
        fading = false
    }

    fun cancelRamp() {
        timers.cancel(AudioTimer.RAMP)
        attempting = false
        if (fading && env.volume() == lastFadeStep) env.setVolume(targetVolume)
        fading = false
    }

    fun close() {
        cancelRamp()
        clearPause()
    }

    fun clearPause() {
        timers.cancel(AudioTimer.CHECK)
        if (attempting) cancelRamp()
        pausedPlayer?.observe(null)
        pausedPlayer = null
        pauseConfirmed = false
        attemptUntil = 0
        attempts = 0
        if (resumeWindowOpen) {
            resumeWindowOpen = false
            env.resumeWindowChanged(null)
        }
    }

    companion object {
        const val RESUME_WINDOW_MS = 120_000L
        const val FIRST_CHECK_MS = 150L
        const val RECHECK_MS = 250L
        const val PAUSE_CONFIRM_MS = 3_000L
        const val MOVING_FRESH_MS = 3_000L
        const val FIRST_ATTEMPT_MS = 2_500L
        const val RETRY_WINDOW_MS = 750L
        const val RAMP_STEP_MS = 230L
    }
}
