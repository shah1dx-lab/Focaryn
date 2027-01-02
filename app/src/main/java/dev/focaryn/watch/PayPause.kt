package dev.focaryn.watch

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import dev.focaryn.Guardian
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.EventLog
import dev.focaryn.engine.Notice
import dev.focaryn.guard

/**
 * Google Pay refuses to pay while a downloaded accessibility service is on. While it is in use,
 * Focaryn switches all of them off, and switches the same ones back on afterwards. Meanwhile the
 * browser guard stops every browser that has not passed the coverage test.
 */
object PayPause {
    const val GPAY = "com.google.android.apps.nbu.paisa.user"

    /** Monotonic time Google Pay was last on the screen. Zero until the first look of this process. */
    @Volatile
    private var lastSeen = 0L

    private fun prefs(c: Context) =
        Db.deviceContext(c).getSharedPreferences("focaryn_pay", Context.MODE_PRIVATE)

    fun installed(c: Context): Boolean = try {
        c.packageManager.getApplicationInfo(GPAY, 0)
        true
    } catch (_: Throwable) {
        false
    }

    /** The person switched the feature on. */
    fun chosen(c: Context): Boolean = prefs(c).getBoolean("on", false)

    fun paused(c: Context): Boolean = prefs(c).getBoolean("paused", false)

    fun hasUsageAccess(c: Context): Boolean = try {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        when (ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_DEFAULT ->
                c.checkSelfPermission("android.permission.PACKAGE_USAGE_STATS") == PackageManager.PERMISSION_GRANTED
            else -> false
        }
    } catch (_: Throwable) {
        false
    }

    /** Everything needed is there: without it Focaryn could not switch the services back on in time. */
    fun ready(c: Context): Boolean = Watch.canSelfEnable(c) && hasUsageAccess(c)

    fun setChosen(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).commit()
        if (!on) resume(c, "switched off")
        WatchService.reload()
    }

    private fun bootCount(c: Context): Int = try {
        Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, 0)
    } catch (_: Throwable) {
        0
    }

    /** Downloaded apps only. Services that came with the phone, such as TalkBack, stay on. */
    private fun downloaded(c: Context, pkg: String): Boolean = try {
        (c.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM) == 0
    } catch (_: Throwable) {
        false
    }

    @Synchronized
    fun start(c: Context) {
        if (!chosen(c) || !ready(c)) return
        lastSeen = SystemClock.elapsedRealtime()
        val off = Watch.enabledServices(c).filter { downloaded(c, it.substringBefore('/')) }
        if (off.isEmpty()) return
        // Saved before anything is switched off, so a crash cannot lose the list.
        val all = (prefs(c).getStringSet("off", emptySet()) ?: emptySet()) + off
        val first = !paused(c)
        val edit = prefs(c).edit().putBoolean("paused", true).putStringSet("off", HashSet(all))
        if (first) edit.putLong("since", System.currentTimeMillis()).putInt("boot", bootCount(c))
        edit.commit()
        if (!Watch.switchOff(c, off.toSet())) {
            resume(c, "could not switch off")
            return
        }
        if (first) {
            EventLog.add(c, Cat.SITES, "Google Pay opened: accessibility is paused (${off.size})")
            Notice.show(c, NOTICE, "Paused for Google Pay", "Comes back one minute after you leave Google Pay.")
        }
        tick(c, "google pay opened")
    }

    @Synchronized
    fun resume(c: Context, why: String) {
        if (!paused(c)) return
        val off = prefs(c).getStringSet("off", emptySet())?.toSet() ?: emptySet()
        // Only those still installed.
        val back = off.filter { downloaded(c, it.substringBefore('/')) }.toSet()
        if (back.isNotEmpty() && !Watch.switchOn(c, back)) return
        prefs(c).edit().putBoolean("paused", false).remove("off").commit()
        EventLog.add(c, Cat.SITES, "Accessibility is back on ($why)")
        guard { Notice.cancel(c, NOTICE) }
        tick(c, "google pay done")
    }

    /** The package of the last screen Android brought to the front since [since], or null. */
    private fun front(c: Context, since: Long): String? {
        val usage = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usage.queryEvents(since, System.currentTimeMillis())
        val e = UsageEvents.Event()
        var pkg: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) pkg = e.packageName
        }
        return pkg
    }

    /** Called every 2 seconds while paused, and by every engine pass. */
    @Synchronized
    fun poll(c: Context) {
        if (!paused(c)) return
        if (bootCount(c) != prefs(c).getInt("boot", 0)) return resume(c, "restart")
        if (!hasUsageAccess(c)) return resume(c, "usage access was removed")
        // Some apps switch their own service back on. It goes off again, and is restored with the rest.
        val again = Watch.enabledServices(c).filter { downloaded(c, it.substringBefore('/')) }.toSet()
        if (again.isNotEmpty()) {
            val all = (prefs(c).getStringSet("off", emptySet()) ?: emptySet()) + again
            prefs(c).edit().putStringSet("off", HashSet(all)).commit()
            Watch.switchOff(c, again)
        }
        val now = SystemClock.elapsedRealtime()
        if (lastSeen == 0L) lastSeen = now
        val screenOn = (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        val app = try {
            front(c, prefs(c).getLong("since", 0L) - 5_000L)
        } catch (_: Throwable) {
            null
        }
        if (PayRules.inUse(app, GPAY, screenOn)) lastSeen = now
        if (PayRules.isOver(now - lastSeen)) resume(c, "you left Google Pay")
    }

    /** The button in Focaryn: switch off first, then open Google Pay. */
    fun open(c: Context) {
        val app = c.applicationContext
        Thread {
            guard {
                start(app)
                Thread.sleep(800L)
                app.packageManager.getLaunchIntentForPackage(GPAY)
                    ?.let { app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }.start()
    }

    private fun tick(c: Context, why: String) {
        val app = c.applicationContext
        Thread { guard { Guardian.tick(app, why) } }.start()
    }

    private const val NOTICE = 7400
}
