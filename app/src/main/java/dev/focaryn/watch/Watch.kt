package dev.focaryn.watch

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.EventLog
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.engine.DebugEngine
import dev.focaryn.guard

/** Turning Browser watch on and off, and knowing whether it runs. */
object Watch {
    /** A service that was just switched on gets this long to connect. */
    private const val START_GRACE_MS = 30_000L
    private const val RESET_EVERY_MS = 5 * 60_000L

    @Volatile
    private var switchedOnAt = 0L

    @Volatile
    private var resetAt = 0L

    private fun prefs(c: Context) =
        Db.deviceContext(c).getSharedPreferences("focaryn_watch", Context.MODE_PRIVATE)

    /** Browsers where Browser watch has already read an address. */
    fun seen(c: Context): Set<String> = prefs(c).getStringSet("seen_bars", emptySet())?.toSet() ?: emptySet()

    fun markSeen(c: Context, pkg: String) {
        val have = seen(c)
        if (pkg !in have) prefs(c).edit().putStringSet("seen_bars", have + pkg).apply()
    }

    private val serviceName: String get() = WatchService::class.java.name

    /** Switched on in Android's accessibility settings. */
    fun enabled(c: Context): Boolean = try {
        val cr = c.contentResolver
        Settings.Secure.getInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1 &&
            WatchRules.hasService(
                Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                c.packageName,
                serviceName,
            )
    } catch (_: Throwable) {
        false
    }

    private fun appAgeMs(): Long = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()

    private fun justSwitchedOn(): Boolean =
        switchedOnAt > 0L && SystemClock.elapsedRealtime() - switchedOnAt < START_GRACE_MS

    /** True when sites really are being caught inside browsers. */
    fun active(c: Context): Boolean =
        enabled(c) && (WatchService.connected || appAgeMs() < START_GRACE_MS || justSwitchedOn())

    /** The person asked for Browser watch. */
    fun wanted(c: Context): Boolean = prefs(c).getBoolean("wanted", false)

    fun setWanted(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("wanted", on).apply()
    }

    fun canSelfEnable(c: Context): Boolean = DebugEngine.hasSecureSettings(c)

    fun siteLocked(c: Context): Boolean = Items.list(c, ItemKind.SITE).any { it.status == ItemStatus.LOCKED }

    /** Adds or removes only Focaryn in Android's list; other services stay as they are. */
    private fun write(c: Context, on: Boolean): Boolean = try {
        val cr = c.contentResolver
        val have = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val next = if (on) {
            WatchRules.withService(have, c.packageName, serviceName)
        } else {
            WatchRules.withoutService(have, c.packageName, serviceName)
        }
        Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next)
        if (on) {
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            switchedOnAt = SystemClock.elapsedRealtime()
        }
        true
    } catch (_: Throwable) {
        false
    }

    fun enabledServices(c: Context): List<String> = try {
        ServiceList.all(Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES))
    } catch (_: Throwable) {
        emptyList()
    }

    /** For the payment pause: takes [services] out of Android's list. */
    fun switchOff(c: Context, services: Set<String>): Boolean = try {
        val cr = c.contentResolver
        val next = ServiceList.without(
            Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), services,
        )
        Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next)
        if (next.isEmpty()) Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        true
    } catch (_: Throwable) {
        false
    }

    /** Puts the services of [switchOff] back, next to whatever is on now. */
    fun switchOn(c: Context, services: Set<String>): Boolean = try {
        val cr = c.contentResolver
        val next = ServiceList.plus(
            Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), services,
        )
        Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next)
        Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        switchedOnAt = SystemClock.elapsedRealtime()
        true
    } catch (_: Throwable) {
        false
    }

    /** From the button in the app. False means the switch in Android's settings has to be used. */
    fun turnOn(c: Context): Boolean {
        setWanted(c, true)
        if (!canSelfEnable(c) || !write(c, true)) return false
        EventLog.add(c, Cat.SITES, "Browser watch switched on")
        return true
    }

    /** Only while no site is locked, because turning it off loosens the blocking. */
    fun turnOff(c: Context): Boolean {
        if (siteLocked(c)) return false
        setWanted(c, false)
        if (!canSelfEnable(c) || !write(c, false)) WatchService.stop()
        EventLog.add(c, Cat.SITES, "Browser watch switched off")
        return true
    }

    /** Called from the engine pass: while a site is locked, a watch that was switched off comes back. */
    fun keepOn(c: Context) {
        if (PayPause.paused(c) || !wanted(c) || !canSelfEnable(c) || !siteLocked(c)) return
        if (!enabled(c)) {
            if (write(c, true)) EventLog.add(c, Cat.SITES, "Browser watch was off. Switched it on again.")
            return
        }
        // Switched on but never connected: Android leaves a crashed service alone until it is toggled.
        if (WatchService.connected || appAgeMs() < 2 * START_GRACE_MS || justSwitchedOn()) return
        val now = SystemClock.elapsedRealtime()
        if (resetAt > 0L && now - resetAt < RESET_EVERY_MS) return
        resetAt = now
        write(c, false)
        write(c, true)
        EventLog.add(c, Cat.SITES, "Browser watch was stuck. Restarted it.")
    }

    fun openSettings(c: Context) {
        guard { c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Focaryn's own page in Settings, where "Allow restricted settings" is. */
    fun openAppInfo(c: Context) {
        guard {
            c.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
