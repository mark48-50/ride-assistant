package com.example.rideassistant.media

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.SystemClock
import android.util.Log

/**
 * Android side of [RideAudioMachine]: real volume, real clock, timers on the engine handler.
 * Everything runs on [handler]'s thread, which is also where the machine must be called from.
 */
class RideAudio(
    context: Context,
    private val music: MusicPlayer,
    private val hasHeadphoneOutput: () -> Boolean,
    private val selectedPackage: () -> String,
    private val handler: Handler,
    private val onResumeWindow: (Long?) -> Unit,
) {
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private val tasks: Map<AudioTimer, Runnable> = AudioTimer.entries.associateWith { timer -> Runnable { machine.runTimer(timer) } }

    private val timers: AudioTimers = object : AudioTimers {
        override fun post(timer: AudioTimer, delayMs: Long) {
            val task = tasks.getValue(timer)
            handler.removeCallbacks(task)
            handler.postDelayed(task, delayMs)
        }

        override fun cancel(timer: AudioTimer) = handler.removeCallbacks(tasks.getValue(timer))
    }

    private val env: RideAudioEnv = object : RideAudioEnv {
        override val nowMs: Long get() = SystemClock.elapsedRealtime()
        override fun hasHeadphoneOutput() = this@RideAudio.hasHeadphoneOutput()
        override fun selectedPackage() = this@RideAudio.selectedPackage()
        override fun currentPlayer(): PlayerHandle? = music.current()?.let { AndroidPlayer(it, handler) }
        override fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        override fun maxVolume() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        override fun resumeWindowChanged(until: Long?) = onResumeWindow(until)

        override fun setVolume(step: Int) {
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
            } catch (_: SecurityException) {
                Log.w("RideAssistant", "Media volume change rejected")
            }
        }
    }

    val machine: RideAudioMachine = RideAudioMachine(env, timers)
}
