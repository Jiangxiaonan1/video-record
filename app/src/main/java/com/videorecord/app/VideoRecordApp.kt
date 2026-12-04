package com.videorecord.app

import android.app.Application
import android.os.Build
import com.videorecord.app.log.AppLogger

class VideoRecordApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        AppLogger.init(this)
        AppLogger.i(
            "App",
            "onCreate sdk=${Build.VERSION.SDK_INT} model=${Build.MODEL} brand=${Build.BRAND}"
        )
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            AppLogger.e("Crash", "uncaught on ${thread.name}", throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }
}
