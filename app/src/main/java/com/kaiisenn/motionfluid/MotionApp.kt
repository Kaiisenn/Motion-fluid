package com.kaiisenn.motionfluid

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File

/** Mencatat penyebab crash ke berkas supaya bisa disalin dari HP tanpa laptop. */
class MotionApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                logFile(this).writeText(
                    "Motion Fluid ${BuildConfig.VERSION_NAME}\n" +
                        "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n" +
                        error.stackTraceToString().take(12_000),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        fun logFile(context: Context) = File(context.filesDir, "crash.txt")
        fun readLog(context: Context): String = runCatching { logFile(context).readText() }.getOrDefault("")
    }
}
