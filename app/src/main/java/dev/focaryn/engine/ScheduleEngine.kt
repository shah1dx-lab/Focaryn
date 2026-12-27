package dev.focaryn.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import dev.focaryn.BootReceiver
import dev.focaryn.Guardian
import dev.focaryn.Policy
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.EventLog
import dev.focaryn.data.Item
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.guard
import dev.focaryn.lock.AppRule
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.LockRules
import dev.focaryn.lock.LockType
import dev.focaryn.lock.Schedule
import dev.focaryn.lock.ScheduleRule
import dev.focaryn.net.TrustedClock

/**
 * Schedule locks. An app is paused with Android's own
 * "suspend" in locked hours and nothing is removed; a site is blocked by Sites (which asks
 * [activeNow]). Only the drand clock is used. If it is not verified, a scheduled item counts as locked.
 */
object ScheduleEngine {
    private const val ALARM_CODE = 2
    private const val CACHE_MS = 15L * 60_000L

    class Status(
        val items: Int,
        val lockedNow: Int,
        val clockVerified: Boolean,
        /** null = not needed (Android 11 and older). */
        val exactAlarms: Boolean?,
        val paused: Int,
        val failed: Int,
    )

    private class Cached(val key: Int, val pkgs: MutableSet<String>, val builtAt: Long)

    private val cache = HashMap<String, Cached>()
    private val failedNow = HashSet<String>()
    private val failedLogged = HashSet<String>()

    private fun prefs(c: Context) =
        Db.deviceContext(c).getSharedPreferences("focaryn_schedule", Context.MODE_PRIVATE)

    /** Locked items whose lock is a schedule, with the schedule (null if the row is damaged). */
    fun items(c: Context): List<Pair<Item, Schedule?>> {
        val out = ArrayList<Pair<Item, Schedule?>>()
        for (row in Items.list(c)) {
            if (row.status != ItemStatus.LOCKED) continue
            if (!row.json.contains("\"SCHEDULE\"")) continue
            val lock = ItemData.fromJson(row.json).lock ?: continue
            if (lock.type == LockType.SCHEDULE) out.add(row to lock.schedule)
        }
        return out
    }

    /** True for every item that is not a schedule; for a schedule item, true while it is locked right now. */
    fun activeNow(c: Context, item: Item): Boolean {
        if (!item.json.contains("\"SCHEDULE\"")) return true
        val lock = ItemData.fromJson(item.json).lock
        if (lock == null || lock.type != LockType.SCHEDULE) return true
        val now = TrustedClock.nowMs(c, allowBackup = false) ?: return true
        return ScheduleRule.isLocked(lock.schedule, now)
    }

    // ---------------------------------------------------------------- the tick step

    @Synchronized
    fun sync(ctx: Context, why: String) {
        val c = ctx.applicationContext
        if (!Policy.isOwner(c)) return
        val entries = items(c)
        val now = TrustedClock.nowMs(c, allowBackup = false)
        val want = HashSet<String>()
        for ((item, s) in entries) {
            val locked = now == null || ScheduleRule.isLocked(s, now)
            if (item.kind == ItemKind.APP && locked) want.addAll(matched(c, item))
            if (now != null && s != null && ScheduleRule.problem(s) == null) transition(c, item, s, locked, now)
        }
        val res = Suspender.set(c, Suspender.Reason.SCHEDULE, want)
        failedNow.clear()
        failedNow.addAll(res.failed)
        for (p in res.paused) EventLog.add(c, Cat.APPS, "Paused ${label(c, p)} (schedule)")
        for (p in res.opened) EventLog.add(c, Cat.APPS, "${label(c, p)} may open again (schedule)")
        for (p in res.failed) {
            if (failedLogged.add(p)) EventLog.add(c, Cat.APPS, "${label(c, p)} could not be paused")
        }
    }

    /** First sight of an item is silent; after that, one notice and one log line per change. */
    private fun transition(c: Context, item: Item, s: Schedule, locked: Boolean, now: Long) {
        val p = prefs(c)
        val key = "state_" + item.id
        val last = p.getString(key, null)
        val cur = if (locked) "L" else "O"
        if (last == cur) return
        p.edit().putString(key, cur).apply()
        if (last == null) return
        val until = ScheduleRule.whenText(s, ScheduleRule.nextChange(s, now), now)
        val id = 7200 + (item.id.hashCode() and 0x3ff)
        if (locked) {
            EventLog.add(c, Cat.LOCKS, "${item.title} is locked until $until (schedule)", item.id)
            Notice.show(c, id, "Locked: ${item.title}", "${item.title} is locked until $until.")
        } else {
            EventLog.add(c, Cat.LOCKS, "${item.title} is open until $until (schedule)", item.id)
            Notice.show(c, id, "Open: ${item.title}", "${item.title} is open until $until.")
        }
    }

    // ---------------------------------------------------------------- which apps an item matches

    private fun isInstalled(ai: ApplicationInfo) = (ai.flags and ApplicationInfo.FLAG_INSTALLED) != 0

    private fun consider(c: Context, rule: AppRule, ai: ApplicationInfo): Boolean =
        !PhoneNeeds.blocked(c, ai.packageName) && Apps.matchReason(c, rule, ai) != null

    private fun label(c: Context, pkg: String): String = try {
        c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Throwable) {
        pkg
    }

    /** Installed packages the item's rule matches (same matcher as the sweep), cached per item. */
    private fun matched(c: Context, item: Item): Set<String> {
        val rule = ItemData.fromJson(item.json).app ?: return emptySet()
        if (rule.isEmpty()) return emptySet()
        val key = item.json.hashCode()
        val now = SystemClock.elapsedRealtime()
        val cur = cache[item.id]
        if (cur != null && cur.key == key && now - cur.builtAt < CACHE_MS) return cur.pkgs
        val pkgs = HashSet<String>()
        val all = try {
            c.packageManager.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)
        } catch (_: Throwable) {
            return cur?.pkgs ?: emptySet()
        }
        for (pi in all) {
            val ai = pi.applicationInfo ?: continue
            if (!isInstalled(ai)) continue
            if (consider(c, rule, ai)) pkgs.add(ai.packageName)
        }
        cache[item.id] = Cached(key, pkgs, now)
        return pkgs
    }

    /** An install, update or removal: check that one package alone, then sync at once. */
    @Synchronized
    fun onPackage(ctx: Context, pkg: String, why: String) {
        val c = ctx.applicationContext
        if (!Policy.isOwner(c)) return
        val entries = items(c)
        if (entries.isEmpty()) return
        val ai: ApplicationInfo? = try {
            c.packageManager.getPackageInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES).applicationInfo
        } catch (_: Throwable) {
            null
        }
        val installed = ai != null && isInstalled(ai)
        for ((item, _) in entries) {
            if (item.kind != ItemKind.APP) continue
            val cached = cache[item.id] ?: continue // not built yet: the first full scan will include it
            val rule = ItemData.fromJson(item.json).app ?: continue
            if (installed && ai != null && consider(c, rule, ai)) cached.pkgs.add(pkg) else cached.pkgs.remove(pkg)
        }
        sync(c, why)
    }

    // ---------------------------------------------------------------- the exact alarm

    private fun alarmIntent(c: Context): PendingIntent {
        val i = Intent(c, BootReceiver::class.java).setAction(Guardian.ACTION_SCHEDULE)
        return PendingIntent.getBroadcast(c, ALARM_CODE, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun alarmManager(c: Context) = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun canExact(c: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager(c).canScheduleExactAlarms()

    /**
     * Wakes the engine at the next lock or open moment. The delay is worked out on the drand clock and
     * added to elapsedRealtime, which the person cannot set and which keeps counting in sleep.
     * No schedule items or no verified time: no alarm (the 60 second loop and 5 minute alarm remain).
     */
    fun arm(ctx: Context) {
        val c = ctx.applicationContext
        guard {
            val am = alarmManager(c)
            val now = TrustedClock.nowMs(c, allowBackup = false)
            val valid = items(c).mapNotNull { it.second }.filter { ScheduleRule.problem(it) == null }
            if (valid.isEmpty() || now == null) {
                am.cancel(alarmIntent(c))
                return@guard
            }
            val delta = valid.minOf { ScheduleRule.nextChange(it, now) } - now
            val at = SystemClock.elapsedRealtime() + maxOf(delta, 0L) + 1500L
            val pi = alarmIntent(c)
            var done = false
            if (canExact(c)) {
                try {
                    am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
                    done = true
                } catch (_: SecurityException) {
                    // permission was taken away: fall through to the inexact alarm
                }
            }
            if (!done) am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
        }
    }

    /** Nothing is locked any more: open what we paused, cancel the alarm, forget the saved states. */
    @Synchronized
    fun clear(ctx: Context) {
        val c = ctx.applicationContext
        guard { Suspender.clear(c, Suspender.Reason.SCHEDULE) }
        guard { alarmManager(c).cancel(alarmIntent(c)) }
        cache.clear()
        failedNow.clear()
        failedLogged.clear()
        prefs(c).edit().clear().apply()
    }

    // ---------------------------------------------------------------- change or end (the only ways)

    /** Re-reads the item and checks everything. Returns the item and lock, or one plain sentence. */
    private fun editable(c: Context, itemId: String): Triple<Item?, Long, String> {
        val item = Items.get(c, itemId) ?: return Triple(null, 0L, "This item was not found.")
        val lock = ItemData.fromJson(item.json).lock
        if (item.status != ItemStatus.LOCKED || lock == null || lock.type != LockType.SCHEDULE) {
            return Triple(null, 0L, "This is not a locked schedule.")
        }
        val now = TrustedClock.nowMs(c, allowBackup = false) ?: return Triple(null, 0L, "The clock is not verified yet.")
        if (!LockRules.canEditSchedule(lock, now)) {
            val day = lock.schedule?.let { ScheduleRule.dayName(it.changeDay) } ?: "its change day"
            return Triple(null, 0L, "You can change this only on $day.")
        }
        return Triple(item, now, "")
    }

    /** "" = done, else one plain sentence. */
    fun saveEdit(ctx: Context, itemId: String, new: Schedule): String {
        val c = ctx.applicationContext
        val (item, now, err) = editable(c, itemId)
        if (item == null) return err
        ScheduleRule.problem(new)?.let { return it }
        val data = ItemData.fromJson(item.json)
        val old = data.lock ?: return "This is not a locked schedule."
        val updated = item.copy(json = data.copy(lock = LockRules.editSchedule(old, new, now)).toJson())
        if (!Items.update(c, updated)) return "Could not save the change. Try again."
        EventLog.add(c, Cat.LOCKS, "Changed the schedule of ${item.title}: ${ScheduleRule.describe(new)}", item.id)
        Mirror.write(c)
        Guardian.tick(c, "schedule edit")
        return ""
    }

    fun endSchedule(ctx: Context, itemId: String): String {
        val c = ctx.applicationContext
        val (item, _, err) = editable(c, itemId)
        if (item == null) return err
        Releaser.release(c, item, "you ended the schedule on its change day")
        Mirror.write(c)
        Guardian.tick(c, "schedule end")
        return ""
    }

    // ---------------------------------------------------------------- for Health

    fun status(c: Context): Status {
        val entries = items(c)
        val now = TrustedClock.nowMs(c, allowBackup = false)
        val lockedNow = entries.count { (_, s) -> now == null || ScheduleRule.isLocked(s, now) }
        return Status(
            items = entries.size,
            lockedNow = lockedNow,
            clockVerified = now != null,
            exactAlarms = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) null else canExact(c),
            paused = Suspender.pausedByUs(c, Suspender.Reason.SCHEDULE).size,
            failed = failedNow.size,
        )
    }
}
