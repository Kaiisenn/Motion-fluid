package com.kaiisenn.motionfluid

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator

/** Timer, stopwatch, dan senter bawaan island. */
class IslandTools(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MotionFluid:timer")
        .apply { setReferenceCounted(false) }

    private var timerEnd = 0L
    private var watchStart = 0L
    private val finish = Runnable { finishTimer() }

    private var totalMs = 0L

    fun startTimer(durationMs: Long) {
        totalMs = durationMs
        resumeTimer(durationMs)
    }

    private fun resumeTimer(durationMs: Long) {
        timerEnd = SystemClock.elapsedRealtime() + durationMs
        handler.removeCallbacks(finish)
        handler.postDelayed(finish, durationMs)
        wakeLock.acquire(durationMs + 2_000)
        IslandStore.remove(TIMER)
        IslandStore.post(
            IslandItem(
                TIMER, "Timer", "", Priority.TIMER, ongoing = true, kind = Kind.TIMER,
                glyph = Glyph.TIMER, accent = ORANGE, chronoBase = timerEnd, chronoDown = true, totalMs = totalMs,
                actions = listOf(
                    IslandAction("Jeda") { pauseTimer() },
                    IslandAction("Batal") { cancelTimer() },
                ),
            ),
        )
    }

    private fun pauseTimer() {
        val left = (timerEnd - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        stopTimerClock()
        IslandStore.post(
            IslandItem(
                TIMER, "Timer", "Dijeda", Priority.TIMER, ongoing = true, kind = Kind.TIMER,
                glyph = Glyph.TIMER, accent = ORANGE, frozenMs = left, totalMs = totalMs,
                actions = listOf(
                    IslandAction("Lanjut") { resumeTimer(left) },
                    IslandAction("Batal") { cancelTimer() },
                ),
            ),
        )
    }

    private fun stopTimerClock() {
        handler.removeCallbacks(finish)
        if (wakeLock.isHeld) wakeLock.release()
    }

    private fun cancelTimer() {
        stopTimerClock()
        IslandStore.remove(TIMER)
    }

    private fun finishTimer() {
        stopTimerClock()
        runCatching {
            context.getSystemService(Vibrator::class.java)
                .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 400), -1))
        }
        IslandStore.remove(TIMER)
        IslandStore.post(
            IslandItem(
                TIMER, "Waktu habis", "Timer selesai", Priority.CALL, ongoing = true, kind = Kind.TIMER,
                glyph = Glyph.BELL, accent = ORANGE, frozenMs = 0,
                actions = listOf(IslandAction("Oke") { IslandStore.remove(TIMER) }),
            ),
        )
    }

    fun startStopwatch(already: Long = 0) {
        watchStart = SystemClock.elapsedRealtime() - already
        IslandStore.remove(WATCH)
        IslandStore.post(
            IslandItem(
                WATCH, "Stopwatch", "", Priority.TIMER, ongoing = true, kind = Kind.STOPWATCH,
                glyph = Glyph.STOPWATCH, accent = ORANGE, chronoBase = watchStart,
                actions = listOf(
                    IslandAction("Jeda") { pauseStopwatch() },
                    IslandAction("Selesai") { IslandStore.remove(WATCH) },
                ),
            ),
        )
    }

    private fun pauseStopwatch() {
        val passed = SystemClock.elapsedRealtime() - watchStart
        IslandStore.post(
            IslandItem(
                WATCH, "Stopwatch", "Dijeda", Priority.TIMER, ongoing = true, kind = Kind.STOPWATCH,
                glyph = Glyph.STOPWATCH, accent = ORANGE, frozenMs = passed,
                actions = listOf(
                    IslandAction("Lanjut") { startStopwatch(passed) },
                    IslandAction("Selesai") { IslandStore.remove(WATCH) },
                ),
            ),
        )
    }

    fun setTorch(on: Boolean) {
        runCatching {
            val cameras = context.getSystemService(CameraManager::class.java)
            val id = cameras.cameraIdList.firstOrNull {
                cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            cameras.setTorchMode(id, on)
        }
    }

    fun release() {
        stopTimerClock()
        IslandStore.remove(TIMER)
        IslandStore.remove(WATCH)
    }

    private companion object {
        const val TIMER = "tool-timer"
        const val WATCH = "tool-watch"
        const val ORANGE = 0xFFFFA53B.toInt()
    }
}
