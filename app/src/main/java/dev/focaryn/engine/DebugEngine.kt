package dev.focaryn.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import dev.focaryn.Policy
import dev.focaryn.R
import dev.focaryn.data.AppSettings
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.DebugMode
import dev.focaryn.data.EventLog
import dev.focaryn.data.Items
import dev.focaryn.guard
import dev.focaryn.lock.Fmt
import dev.focaryn.net.TrustedClock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs the Shizuku window on the phone: reads `adb_wifi_enabled`, feeds the pure state machine
 * in [DebugWindow], and closes ONLY wireless debugging when told to. USB debugging and Developer
 * options are read and logged, never written.
 */
object DebugEngine {
    private const val ADB_WIFI = "adb_wifi_enabled"
    private const val ALERT_CHANNEL = "focaryn_alert"

    private val busy = AtomicBoolean(false)

    private fun prefs(ctx: Context) =
        Db.deviceContext(ctx).getSharedPreferences("focaryn_debug", Context.MODE_PRIVATE)

    fun wirelessOn(ctx: Context): Boolean = Settings.Global.getInt(ctx.contentResolver, ADB_WIFI, 0) == 1
    fun usbOn(ctx: Context): Boolean = Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
    fun devOptionsOn(ctx: Context): Boolean =
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

    fun hasSecureSettings(ctx: Context): Boolean =
        ctx.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun config(ctx: Context): DebugWindow.Config {
        val s = AppSettings.get(ctx)
        return DebugWindow.Config(
            closeAfterMs = s.closeAfterMin * 60_000L,
            graceMs = s.graceSec * 1000L,
            windowsPerBoot = s.windowsPerBoot,
            openWithinMs = s.openWithinMin * 60_000L,
        )
    }

    /** The window only runs in "Shizuku window" mode while at least one item is locked. */
    private fun active(ctx: Context): Boolean =
        Policy.isOwner(ctx) && AppSettings.get(ctx).debugMode == DebugMode.WINDOW && Items.anyLocked(ctx)

    private fun load(ctx: Context): DebugWindow.State {
        val p = prefs(ctx)
        val phase = DebugWindow.Phase.values().firstOrNull { it.name == p.getString("phase", "") } ?: DebugWindow.Phase.ARMED
        return DebugWindow.State(
            boot = p.getInt("boot", -2),
            phase = phase,
            windowsUsed = p.getInt("used", 0),
            armedAtMs = p.getLong("armed_at", 0L),
            openedAtMs = p.getLong("opened_at", 0L),
            seenAtMs = p.getLong("seen_at", -1L),
        )
    }

    private fun save(ctx: Context, s: DebugWindow.State) {
        prefs(ctx).edit()
            .putInt("boot", s.boot)
            .putString("phase", s.phase.name)
            .putInt("used", s.windowsUsed)
            .putLong("armed_at", s.armedAtMs)
            .putLong("opened_at", s.openedAtMs)
            .putLong("seen_at", s.seenAtMs)
            .commit()
    }

    /** Called when nothing is locked any more, so the next lock arms a fresh window. */
    fun deactivate(ctx: Context) {
        guard { prefs(ctx).edit().putBoolean("active", false).commit() }
    }

    /** How long to wait before the next look, or 0 when the window is not in use. */
    fun pollMs(ctx: Context): Long = if (active(ctx)) DebugWindow.pollMs(load(ctx)) else 0L

    /** One step of the window. Safe to call from any thread, as often as wanted. */
    fun step(ctx: Context, why: String) {
        val c = ctx.applicationContext
        if (!busy.compareAndSet(false, true)) return
        try {
            val p = prefs(c)
            val now = SystemClock.elapsedRealtime()
            val boot = TrustedClock.bootCount(c)
            if (!active(c)) {
                if (p.getBoolean("active", false)) p.edit().putBoolean("active", false).commit()
                return
            }
            var state = load(c)
            if (!p.getBoolean("active", false)) {
                // Newly in use (first lock, or the mode was just switched on): the time to open
                // starts now, so you always get one full period after locking.
                state = DebugWindow.State(boot = boot, phase = DebugWindow.Phase.ARMED, armedAtMs = now)
                p.edit().putBoolean("active", true).commit()
                EventLog.add(c, Cat.DEBUG, "Shizuku window is armed")
            }
            val prev = state
            val out = DebugWindow.step(state, config(c), wirelessOn(c), ShizukuWatch.isAlive(), now, boot)
            for (n in out.notes) EventLog.add(c, Cat.DEBUG, n)
            if (prev.phase != DebugWindow.Phase.OPEN && out.state.phase == DebugWindow.Phase.OPEN) {
                EventLog.add(
                    c, Cat.DEBUG,
                    "USB debugging is " + (if (usbOn(c)) "on" else "off") + ", Developer options are " + (if (devOptionsOn(c)) "on" else "off") + " (only read)",
                )
            }
            save(c, out.state)
            val reason = out.close
            if (reason != null) close(c, reason, DebugWindow.lateByMs(out.state, config(c), reason, now))
        } catch (t: Throwable) {
            guard { EventLog.add(c, Cat.DEBUG, "Debug window error: " + t.javaClass.simpleName) }
        } finally {
            busy.set(false)
        }
    }

    // ---- closing -----------------------------------------------------------------------------

    /** Try the two backends in order. Returns the name of the one that worked, or null. */
    private fun tryClose(ctx: Context): String? {
        // 1. Device Owner call. Probably refused for this setting; remembered after the first try.
        if (prefs(ctx).getString("cap_do", "") != "no") {
            try {
                Policy.dpm(ctx).setGlobalSetting(Policy.admin(ctx), ADB_WIFI, "0")
                prefs(ctx).edit().putString("cap_do", "yes").commit()
            } catch (_: SecurityException) {
                prefs(ctx).edit().putString("cap_do", "no").commit()
            } catch (_: Throwable) {
                prefs(ctx).edit().putString("cap_do", "no").commit()
            }
            if (!wirelessOn(ctx)) return "device owner call"
        }
        // 2. The WRITE_SECURE_SETTINGS permission, granted once with adb.
        if (hasSecureSettings(ctx)) {
            try {
                Settings.Global.putInt(ctx.contentResolver, ADB_WIFI, 0)
            } catch (_: Throwable) {
            }
            if (!wirelessOn(ctx)) return "secure settings permission"
        }
        return null
    }

    private fun close(ctx: Context, reason: DebugWindow.CloseReason, lateMs: Long) {
        var method: String? = null
        for (attempt in 1..3) {
            method = tryClose(ctx)
            if (method != null) break
            try {
                Thread.sleep(1000L)
            } catch (_: InterruptedException) {
            }
            if (!wirelessOn(ctx)) {
                method = "switched off by itself"
                break
            }
        }
        if (method != null) {
            val late = if (lateMs > 15_000L) " (late by " + Fmt.span(lateMs) + ", after a restart)" else ""
            EventLog.add(ctx, Cat.DEBUG, "Closed wireless debugging ($method) because " + reason.text + late)
            prefs(ctx).edit().putString("last_close", method).putLong("last_close_el", SystemClock.elapsedRealtime()).commit()
        } else {
            EventLog.add(ctx, Cat.DEBUG, "Could NOT close wireless debugging (" + reason.text + "). Turn it off yourself.")
            loudAlert(ctx)
        }
    }

    private fun loudAlert(ctx: Context) {
        val p = prefs(ctx)
        val now = SystemClock.elapsedRealtime()
        val last = p.getLong("alert_el", -1L)
        if (last >= 0L && now >= last && now - last < 120_000L) return
        p.edit().putLong("alert_el", now).commit()
        guard {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(ALERT_CHANNEL, "Focaryn urgent", NotificationManager.IMPORTANCE_HIGH))
            val n = Notification.Builder(ctx, ALERT_CHANNEL)
                .setContentTitle("Turn wireless debugging off now")
                .setContentText("Focaryn could not switch it off. Open Developer options and do it.")
                .setSmallIcon(R.drawable.ic_stat_focaryn)
                .setAutoCancel(true)
                .build()
            nm.notify(7001, n)
        }
    }

    // ---- Health ------------------------------------------------------------------------------

    data class Snapshot(
        val wireless: Boolean,
        val usb: Boolean,
        val devOptions: Boolean,
        val phase: DebugWindow.Phase?,
        val shizukuAlive: Boolean,
        val shizukuSeen: Boolean,
        /** "yes", "no" or "" (not tried yet). */
        val doCall: String,
        val secureGranted: Boolean,
        val lastClose: String,
    )

    fun snapshot(ctx: Context): Snapshot {
        val p = prefs(ctx)
        return Snapshot(
            wireless = wirelessOn(ctx),
            usb = usbOn(ctx),
            devOptions = devOptionsOn(ctx),
            phase = if (active(ctx)) load(ctx).phase else null,
            shizukuAlive = ShizukuWatch.isAlive(),
            shizukuSeen = ShizukuWatch.seenThisBoot(ctx),
            doCall = p.getString("cap_do", "") ?: "",
            secureGranted = hasSecureSettings(ctx),
            lastClose = p.getString("last_close", "") ?: "",
        )
    }

    /** "Test close method" in Health: closes wireless debugging now and names the way that worked. */
    fun testClose(ctx: Context): String {
        val c = ctx.applicationContext
        if (!Policy.isOwner(c)) return "Device owner is not set, so the device owner call cannot be tested."
        if (!wirelessOn(c)) return "Turn wireless debugging on first, then tap the test again."
        val m = tryClose(c)
        return if (m != null) {
            EventLog.add(c, Cat.DEBUG, "Test: wireless debugging closed ($m)")
            prefs(c).edit().putString("last_close", m).commit()
            "Worked: wireless debugging was closed with the $m."
        } else {
            EventLog.add(c, Cat.DEBUG, "Test: wireless debugging could not be closed")
            "Could not close it. Give the secure settings permission (see Setup), then test again."
        }
    }
}
