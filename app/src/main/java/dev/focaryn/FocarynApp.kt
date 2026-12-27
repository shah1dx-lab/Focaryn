package dev.focaryn

import android.app.Application
import dev.focaryn.data.EventLog
import dev.focaryn.data.Upgrade
import dev.focaryn.engine.ShizukuWatch
import dev.focaryn.net.TrustedClock

/**
 * Runs first in every process start, including a start caused by Shizuku sending its connection
 * to our provider. Listeners are added here so the connection is never missed.
 */
class FocarynApp : Application() {
    override fun onCreate() {
        super.onCreate()
        EventLog.trustedNow = { TrustedClock.nowMs(applicationContext, allowBackup = true) }
        ShizukuWatch.install(this)
        // After an install or an update: run the one-time data steps (none so far) and write one log line.
        Thread {
            try {
                Upgrade.run(applicationContext, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)
            } catch (_: Throwable) {
            }
        }.start()
    }
}
