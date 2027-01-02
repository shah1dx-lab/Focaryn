package dev.focaryn

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.EventLog
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.engine.Apps
import dev.focaryn.engine.DebugEngine
import dev.focaryn.engine.Mirror
import dev.focaryn.engine.Releaser
import dev.focaryn.engine.ScheduleEngine
import dev.focaryn.engine.Sites
import dev.focaryn.lock.Fmt
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.LockType
import dev.focaryn.net.TrustedClock
import dev.focaryn.sleep.SleepEngine
import dev.focaryn.watch.PayPause
import dev.focaryn.watch.Watch
import dev.focaryn.watch.WatchService

/**
 * One "tick" does everything, in this order:
 * gate, self-heal, protections, trusted clock and releases, apps sweep, state copy, triggers.
 * Many independent things call it (boot, package events, the service loop, the job, the alarm,
 * the system's device-admin binding, opening the app), so killing one of them is not enough.
 * Sites (step 6) and the debug window (step 7) plug in at their place in this order.
 */
object Guardian {
    const val ACTION_TICK = "dev.focaryn.TICK"
    const val ACTION_SCHEDULE = "dev.focaryn.SCHEDULE"
    private const val JOB_ID = 4101

    private val COMPONENTS = listOf<Class<*>>(
        AdminReceiver::class.java,
        BootReceiver::class.java,
        PackageReceiver::class.java,
        UninstallResultReceiver::class.java,
        EnforceService::class.java,
        SyncJobService::class.java,
        LockAnchorService::class.java,
        SiteSinkService::class.java,
        WatchService::class.java,
    )

    private fun prefs(c: Context) =
        Db.deviceContext(c).getSharedPreferences("focaryn_engine", Context.MODE_PRIVATE)

    @Synchronized
    fun tick(ctx: Context, why: String) {
        val c = ctx.applicationContext
        EventLog.trustedNow = { TrustedClock.nowMs(c, allowBackup = true) }

        // 1. Gate.
        if (!Policy.isOwner(c)) return
        Mirror.restoreIfNeeded(c)
        // Sleep comes first: it must not wait for the network. It counts as a lock of its own.
        guard { SleepEngine.sync(c, why) }
        val locked = Items.list(c).filter { it.status == ItemStatus.LOCKED }
        if (locked.isEmpty() && !SleepEngine.active(c)) {
            idle(c)
            return
        }
        prefs(c).edit().putBoolean("idle_done", false).apply()
        heartbeat(c, why)

        // 2. Self-heal.
        selfHeal(c)

        // 3. Protections.
        Policy.apply(c)

        // 4. Trusted clock, then releases.
        val needsClock = locked.any {
            val t = ItemData.fromJson(it.json).lock?.type
            t == LockType.DATE || t == LockType.DRAND || t == LockType.SCHEDULE
        }
        if (TrustedClock.dueForSync(c, needsClock)) TrustedClock.sync(c)
        Releaser.releaseDue(c)
        guard { PayPause.poll(c) }
        if (Items.list(c).none { it.status == ItemStatus.LOCKED } && !SleepEngine.active(c)) {
            idle(c)
            Mirror.write(c)
            return
        }

        // 4b. Schedules: pause or open apps, send the lock and open notices.
        guard { ScheduleEngine.sync(c, why) }

        // 5. Apps.
        Apps.sweep(c, why)

        // 6. Sites: Browser watch stays on, then system proxy, browser policy, browser guard.
        guard { Watch.keepOn(c) }
        guard { Sites.sync(c, why) }

        // 7. Debug window (one step of the state machine).
        DebugEngine.step(c, why)

        // 8. State copy.
        Mirror.write(c)

        // 9. Triggers.
        ensureRunning(c)
        ScheduleEngine.arm(c)
    }

    /** Nothing is locked: lift every protection, give hidden apps back, stop background work. */
    private fun idle(c: Context) {
        if (prefs(c).getBoolean("idle_done", false)) return
        Policy.clear(c)
        Apps.releaseAll(c)
        guard { Sites.clear(c) }
        guard { ScheduleEngine.clear(c) }
        DebugEngine.deactivate(c)
        cancelAll(c)
        prefs(c).edit().putBoolean("idle_done", true).apply()
        EventLog.add(c, Cat.SYSTEM, "Nothing is locked: protections are off")
    }

    /** Milliseconds since the last engine pass in this boot, or null when unknown. */
    fun lastTickAgoMs(c: Context): Long? {
        val p = prefs(c)
        if (p.getInt("hb_boot", -2) != TrustedClock.bootCount(c)) return null
        val el = p.getLong("hb_el", 0L)
        val now = SystemClock.elapsedRealtime()
        return if (el > 0L && now >= el) now - el else null
    }

    /** Records that the engine is alive; logs a gap that shows it was stopped from outside. */
    private fun heartbeat(c: Context, why: String) {
        val p = prefs(c)
        val boot = TrustedClock.bootCount(c)
        val now = SystemClock.elapsedRealtime()
        val lastBoot = p.getInt("hb_boot", -2)
        val lastEl = p.getLong("hb_el", 0L)
        if (lastBoot == boot && now > lastEl && now - lastEl > 3 * 60_000L) {
            EventLog.add(c, Cat.SYSTEM, "Focaryn was not running for ${Fmt.span(now - lastEl)}; back by: $why")
        }
        p.edit().putInt("hb_boot", boot).putLong("hb_el", now).apply()
    }

    /** A shell-level user can `pm disable` single components of our app; switch them back on. */
    private fun selfHeal(c: Context) {
        val pm = c.packageManager
        for (cls in COMPONENTS) {
            guard {
                val cn = ComponentName(c, cls)
                val st = pm.getComponentEnabledSetting(cn)
                if (st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                    st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
                ) {
                    pm.setComponentEnabledSetting(
                        cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP,
                    )
                    EventLog.add(c, Cat.SYSTEM, "Switched ${cls.simpleName} back on")
                }
            }
        }
    }

    fun ensureRunning(c: Context) {
        guard { c.startForegroundService(Intent(c, EnforceService::class.java)) }
        scheduleJob(c)
        scheduleAlarm(c)
    }

    private fun scheduleJob(c: Context) = guard {
        val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        if (js.getPendingJob(JOB_ID) == null) {
            val info = JobInfo.Builder(JOB_ID, ComponentName(c, SyncJobService::class.java))
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build()
            js.schedule(info)
        }
    }

    private fun alarmIntent(c: Context): PendingIntent {
        val i = Intent(c, BootReceiver::class.java).setAction(ACTION_TICK)
        return PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun scheduleAlarm(c: Context) = guard {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + 5 * 60 * 1000L,
            alarmIntent(c),
        )
    }

    fun cancelAll(c: Context) {
        guard { c.stopService(Intent(c, EnforceService::class.java)) }
        guard { (c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler).cancel(JOB_ID) }
        guard { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(alarmIntent(c)) }
    }
}

/** Run a tick off the main thread from a receiver without the system killing us mid-way. */
fun BroadcastReceiver.tickAsync(ctx: Context, why: String) {
    val pending = goAsync()
    Thread {
        try {
            Guardian.tick(ctx, why)
        } finally {
            pending.finish()
        }
    }.start()
}
