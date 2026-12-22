package com.tivi.app

import android.app.Application
import java.io.File

class TiViApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                File(filesDir, "last_crash.txt").writeText(
                    "Thread: ${thread.name}\n${throwable.stackTraceToString()}"
                )
            }
            prevHandler?.uncaughtException(thread, throwable)
        }
    }
}
