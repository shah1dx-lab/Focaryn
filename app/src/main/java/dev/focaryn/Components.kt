package dev.focaryn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.admin.DeviceAdminReceiver
import android.app.job.JobParameters
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import dev.focaryn.watch.PayPause
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.engine.Apps
import dev.focaryn.engine.DebugEngine
import dev.focaryn.engine.ScheduleEngine
import dev.focaryn.engine.SiteSink
import dev.focaryn.engine.Sites
import dev.focaryn.sleep.SleepEngine

/** Both services use this same notification, so only one is ever shown. */
private fun Service.startBlockerForeground() {
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.createNotificationChannel(NotificationChannel("focaryn", "Focaryn", NotificationManager.IMPORTANCE_MIN))
    guard { nm.deleteNotificationChannel("focaryn_sink") }
    val n = Notification.Builder(this, "focaryn")
        .setContentTitle("Focaryn blocker is active")
        .setSmallIcon(R.drawable.ic_stat_focaryn)
        .setOngoing(true)
        .build()
    if (android.os.Build.VERSION.SDK_INT >= 34) {
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    } else {
        startForeground(1, n)
    }
}

class AdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        EventLog.add(context, Cat.SYSTEM, "Device owner is active")
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Focaryn is locked and cannot be disabled."
}

/** Boot, app update, and the 5-minute alarm. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val why = intent.action ?: "boot"
        if (why == SleepEngine.ACTION) {
            // At sleep time or the end of a try: lock first, then the normal pass.
            guard { SleepEngine.sync(context.applicationContext, "alarm") }
        } else if (why == Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            // Restarted at night: show the lock screen at once, before the first PIN.
            guard { SleepEngine.sync(context.applicationContext, "restart") }
        } else if (why == Intent.ACTION_BOOT_COMPLETED) {
            guard { SleepEngine.refreshAllowed(context.applicationContext) }
        }
        tickAsync(context.applicationContext, why.substringAfterLast('.').lowercase())
    }
}

/** A package was installed or updated: check just that one immediately. */
class PackageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.data?.schemeSpecificPart ?: return
        val c = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                Apps.sweepOne(c, pkg, "install event")
                ScheduleEngine.onPackage(c, pkg, "install event")
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** Result of a silent uninstall. Nothing to do; the next sweep retries if it failed. */
class UninstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // status is informational only
    }
}

class EnforceService : Service() {
    private val handler = Handler(Looper.getMainLooper())

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart ?: return
            Thread {
                Apps.sweepOne(applicationContext, pkg, "live event")
                ScheduleEngine.onPackage(applicationContext, pkg, "live event")
            }.start()
        }
    }

    private val loop = object : Runnable {
        override fun run() {
            Thread { Guardian.tick(applicationContext, "loop") }.start()
            handler.postDelayed(this, 60_000L)
        }
    }

    // Wireless debugging switch: look the moment it changes...
    private val adbObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            Thread { DebugEngine.step(applicationContext, "observer") }.start()
        }
    }

    // Accessibility switched: Browser watch goes back on, or the browser guard takes over.
    private val watchObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            Thread { Guardian.tick(applicationContext, "accessibility") }.start()
        }
    }

    // ...and every 2 seconds while a window is armed or open (in case a change is missed).
    private val poll = object : Runnable {
        override fun run() {
            val ms = DebugEngine.pollMs(applicationContext)
            if (ms > 0L) Thread { DebugEngine.step(applicationContext, "poll") }.start()
            handler.postDelayed(this, if (ms > 0L) ms else 30_000L)
        }
    }

    // Sleep: put the lock back within seconds if anything dropped it.
    private val sleepPoll = object : Runnable {
        override fun run() {
            guard { SleepEngine.poll(applicationContext) }
            handler.postDelayed(this, if (SleepEngine.nightRunning(applicationContext)) 3_000L else 15_000L)
        }
    }

    // Payment pause: switch accessibility back on soon after Google Pay is left.
    private val payPoll = object : Runnable {
        override fun run() {
            val paused = PayPause.paused(applicationContext)
            if (paused) Thread { guard { PayPause.poll(applicationContext) } }.start()
            handler.postDelayed(this, if (paused) 2_000L else 5_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startBlockerForeground()

        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(pkgReceiver, f, Context.RECEIVER_EXPORTED)
        guard { contentResolver.registerContentObserver(Settings.Global.getUriFor("adb_wifi_enabled"), false, adbObserver) }
        for (name in listOf(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, Settings.Secure.ACCESSIBILITY_ENABLED)) {
            guard { contentResolver.registerContentObserver(Settings.Secure.getUriFor(name), false, watchObserver) }
        }
        handler.post(loop)
        handler.post(poll)
        handler.post(sleepPoll)
        handler.post(payPoll)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        handler.removeCallbacks(poll)
        handler.removeCallbacks(sleepPoll)
        handler.removeCallbacks(payPoll)
        guard { unregisterReceiver(pkgReceiver) }
        guard { contentResolver.unregisterContentObserver(adbObserver) }
        guard { contentResolver.unregisterContentObserver(watchObserver) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

class SyncJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            try {
                Guardian.tick(applicationContext, "job")
            } finally {
                jobFinished(params, false)
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}

/**
 * Bound by the system itself while we are device owner. If the system restarts our process to
 * rebind it, onCreate runs a tick. Best effort.
 */
class LockAnchorService : Service() {
    override fun onCreate() {
        super.onCreate()
        Thread { Guardian.tick(applicationContext, "anchor") }.start()
    }

    override fun onBind(intent: Intent?): IBinder? = Binder()
}

/**
 * Keeps the local site sink alive. A foreground service, so Android does
 * not stop it. Once the port is open it asks for the proxy to be set again, which makes the system
 * fetch the PAC file fresh (this matters right after a reboot).
 */
class SiteSinkService : Service() {
    override fun onCreate() {
        super.onCreate()
        startBlockerForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = applicationContext
        Thread {
            val wasListening = SiteSink.isListening()
            if (SiteSink.start(app) && !wasListening) Sites.sync(app, "sink started", force = true)
        }.start()
        return START_STICKY
    }

    override fun onDestroy() {
        SiteSink.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
