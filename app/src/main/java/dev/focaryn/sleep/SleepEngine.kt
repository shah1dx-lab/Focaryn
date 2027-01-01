package dev.focaryn.sleep

import android.Manifest
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.SystemClock
import android.os.UserManager
import android.telecom.TelecomManager
import dev.focaryn.BootReceiver
import dev.focaryn.Policy
import dev.focaryn.data.AppSettings
import dev.focaryn.data.Cat
import dev.focaryn.data.DebugMode
import dev.focaryn.data.EventLog
import dev.focaryn.guard
import dev.focaryn.lock.ScheduleRule
import java.time.Instant
import java.time.ZoneId

/**
 * Turns the rules into the real lock: Android's lock task mode, with our own lock screen as the home
 * screen for the night. [sync] looks at the clock and makes the phone match. Safe to call often.
 */
object SleepEngine {
    const val ACTION = "dev.focaryn.SLEEP"
    private const val ALARM_CODE = 3
    private const val MAX_CRASHES = 3

    /** What should be true right now. [id] is 0 when there is no night and no test. */
    data class Now(val id: Long, val locked: Boolean, val test: Boolean, val end: Long)

    private val IDLE = Now(0L, false, false, 0L)

    fun current(c: Context, nowMs: Long = System.currentTimeMillis()): Now {
        if (!Policy.isOwner(c)) return IDLE
        val testStart = SleepStore.testStart(c)
        val testUntil = SleepStore.testUntil(c)
        if (testStart > 0L && nowMs >= testStart && nowMs < testUntil && testUntil - testStart <= SleepRules.TEST_MS) {
            return state(c, testStart, testUntil, true, nowMs)
        }
        if (!SleepStore.enabled(c)) return IDLE
        val rule = SleepStore.rule(c) ?: return IDLE
        val night = SleepRules.activeNight(rule, nowMs) ?: return IDLE
        return state(c, night.id, night.end, false, nowMs)
    }

    private fun state(c: Context, id: Long, end: Long, test: Boolean, nowMs: Long): Now {
        if (SleepStore.gaveUp(c) == id) return IDLE
        val s = SleepRules.forNight(SleepStore.night(c), id)
        return Now(id, !SleepRules.isOpen(s, nowMs), test, end)
    }

    /** True for the whole night, tries included. Policy keeps debugging blocked then. */
    fun nightRunning(c: Context): Boolean = current(c).id != 0L

    /** True while Sleep needs the engine to stay alive. */
    fun active(c: Context): Boolean =
        SleepStore.enabled(c) || SleepStore.testUntil(c) > System.currentTimeMillis() || SleepStore.applied(c)

    @Synchronized
    fun sync(c: Context, why: String) {
        if (!Policy.isOwner(c)) return
        val now = System.currentTimeMillis()
        val cur = current(c, now)
        if (cur.locked) {
            lock(c, cur, why)
        } else {
            Quiet.thaw(c)
            unlock(c, why)
        }
        notices(c, cur, now)
        debugging(c, cur.id != 0L)
        arm(c, now)
    }

    // ---------------------------------------------------------------- actions from the screens

    fun turnOn(c: Context, rule: SleepRule) {
        if (SleepStore.enabled(c)) return
        SleepStore.save(c, rule, true)
        EventLog.add(c, Cat.LOCKS, "Sleep mode is on")
        dev.focaryn.Guardian.tick(c, "sleep on")
    }

    /** The change day rule is checked here too, not only on the screen. */
    fun editable(c: Context): Boolean {
        if (!SleepStore.enabled(c)) return true
        val saved = SleepStore.rule(c) ?: return true
        return SleepRules.canEdit(saved, System.currentTimeMillis())
    }

    fun change(c: Context, rule: SleepRule) {
        if (!editable(c) || SleepRules.problem(rule) != null) return
        SleepStore.save(c, rule, true)
        EventLog.add(c, Cat.LOCKS, "Sleep settings changed")
        sync(c, "sleep changed")
    }

    fun turnOff(c: Context) {
        if (!editable(c)) return
        SleepStore.setOff(c)
        EventLog.add(c, Cat.LOCKS, "Sleep mode is off")
        dev.focaryn.Guardian.tick(c, "sleep off")
    }

    /** Like [editable], plus one first choice for a Sleep mode that was on before the list existed. */
    fun alarmsEditable(c: Context): Boolean {
        if (editable(c)) return true
        if (SleepStore.alarmApps(c) != null) return false
        val saved = SleepStore.rule(c) ?: return true
        return SleepRules.phase(saved, System.currentTimeMillis()) == Phase.WAITING
    }

    /** A first choice outside the change day can only keep or remove apps that are allowed now. */
    fun saveAlarmApps(c: Context, apps: Set<String>) {
        if (!alarmsEditable(c)) return
        val next = if (editable(c)) apps else apps.intersect(SleepAlarms.ticked(c))
        if (next == SleepStore.alarmApps(c)) return
        SleepStore.setAlarmApps(c, next)
        if (SleepStore.enabled(c)) EventLog.add(c, Cat.LOCKS, "Sleep: alarm apps saved")
        sync(c, "alarm apps")
    }

    /** Locks in 15 seconds through the same alarm as a real night, so a start from the background is tested too. */
    fun startTest(c: Context) {
        if (current(c).id != 0L) return
        val start = System.currentTimeMillis() + 15_000L
        SleepStore.setTest(c, start, start + SleepRules.TEST_MS)
        SleepStore.saveNight(c, NightState())
        SleepStore.setGaveUp(c, 0L)
        SleepStore.setCrashCount(c, 0)
        EventLog.add(c, Cat.LOCKS, "Sleep test starts in 15 seconds")
        dev.focaryn.Guardian.tick(c, "sleep test")
    }

    fun endTest(c: Context) {
        if (!current(c).test) return
        SleepStore.setTest(c, 0L, 0L)
        SleepStore.saveNight(c, NightState())
        EventLog.add(c, Cat.LOCKS, "Sleep test ended")
        dev.focaryn.Guardian.tick(c, "sleep test end")
    }

    @Synchronized
    fun useTry(c: Context) {
        val cur = current(c)
        if (!cur.locked) return
        // A test has its own short tries, so it does not take 5 minutes to check the relock.
        val tries = SleepStore.rule(c)?.tries ?: SleepRules.MIN_TRIES
        val length = if (cur.test) SleepRules.TEST_TRY_MS else SleepRules.TRY_MS
        val next = SleepRules.useTry(tries, SleepRules.forNight(SleepStore.night(c), cur.id), System.currentTimeMillis(), length)
            ?: return
        SleepStore.saveNight(c, next)
        EventLog.add(c, Cat.LOCKS, "Sleep: try ${next.triesUsed} of $tries used")
        sync(c, "try")
    }

    @Synchronized
    fun useExtra(c: Context) {
        val cur = current(c)
        if (!cur.locked || cur.test) return
        val rule = SleepStore.rule(c) ?: return
        val now = System.currentTimeMillis()
        val night = SleepRules.activeNight(rule, now) ?: return
        val s = SleepRules.forNight(SleepStore.night(c), night.id)
        if (!SleepRules.canExtra(night, s, now, bootedAt())) return
        SleepStore.saveNight(c, SleepRules.useExtra(s, now))
        EventLog.add(c, Cat.LOCKS, "Sleep: 5 extra minutes used")
        sync(c, "extra")
    }

    fun bootedAt(): Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    /** Called by the lock screen each time it is created. Three quick deaths in a row end this night. */
    fun screenStarting(c: Context): Boolean {
        val cur = current(c)
        if (cur.id == 0L) return false
        val n = SleepStore.crashCount(c) + 1
        SleepStore.setCrashCount(c, n)
        if (n > MAX_CRASHES) {
            SleepStore.setGaveUp(c, cur.id)
            SleepStore.setCrashCount(c, 0)
            EventLog.add(c, Cat.SYSTEM, "Sleep: the lock screen kept closing, so the phone stays open tonight")
            sync(c, "gave up")
            return false
        }
        return true
    }

    fun screenSurvived(c: Context) {
        SleepStore.setCrashCount(c, 0)
    }

    // ---------------------------------------------------------------- the lock itself

    private fun screen(c: Context) = ComponentName(c, SleepActivity::class.java)

    fun inLockTask(c: Context): Boolean =
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).lockTaskModeState ==
            ActivityManager.LOCK_TASK_MODE_LOCKED

    private fun userUnlocked(c: Context): Boolean = try {
        (c.getSystemService(Context.USER_SERVICE) as UserManager).isUserUnlocked
    } catch (_: Throwable) {
        true
    }

    /** One start of the lock screen per process before the first PIN, so the PIN pad is not covered again. */
    @Volatile private var shownBeforePin = false

    /** Puts the allowed apps in place again, after a restart or a change of the list. */
    fun refreshAllowed(c: Context) {
        if (!SleepStore.applied(c) || !current(c).locked) return
        guard { Policy.dpm(c).setLockTaskPackages(Policy.admin(c), allowedPackages(c).toTypedArray()) }
    }

    private fun lock(c: Context, cur: Now, why: String) {
        if (SleepStore.applied(c) && inLockTask(c)) return
        val unlocked = userUnlocked(c)
        if (!unlocked && shownBeforePin) return
        val d = Policy.dpm(c)
        val a = Policy.admin(c)
        val first = !SleepStore.applied(c)
        SleepStore.setApplied(c, true)
        guard { grant(c, d, a) }
        guard {
            c.packageManager.setComponentEnabledSetting(
                screen(c), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP,
            )
        }
        guard { d.setLockTaskPackages(a, allowedPackages(c).toTypedArray()) }
        guard {
            d.setLockTaskFeatures(
                a,
                DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD or
                    DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS or
                    DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO,
            )
        }
        guard {
            val home = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            d.clearPackagePersistentPreferredActivities(a, c.packageName)
            d.addPersistentPreferredActivity(a, home, screen(c))
        }
        guard {
            // Before the first PIN after a restart the screen is only shown. Lock mode follows the PIN.
            val options = if (unlocked) ActivityOptions.makeBasic().setLockTaskEnabled(true).toBundle() else null
            c.startActivity(Intent(c, SleepActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options)
            if (!unlocked) shownBeforePin = true
        }
        if (first) {
            Quiet.stopIfPlaying(c)
            EventLog.add(c, Cat.LOCKS, (if (cur.test) "Sleep test" else "Sleep") + ": locking the phone (by: $why)")
        }
    }

    private fun unlock(c: Context, why: String) {
        if (!SleepStore.applied(c)) return
        val d = Policy.dpm(c)
        val a = Policy.admin(c)
        guard { d.clearPackagePersistentPreferredActivities(a, c.packageName) }
        // Taking the packages off the list ends lock task mode and closes the lock screen.
        // If Android refuses, "applied" stays set, so the next check tries again.
        try {
            d.setLockTaskPackages(a, emptyArray())
        } catch (t: Throwable) {
            EventLog.add(c, Cat.SYSTEM, "Sleep: could not open the phone, trying again")
            return
        }
        guard {
            c.packageManager.setComponentEnabledSetting(
                screen(c), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
            )
        }
        SleepStore.setApplied(c, false)
        EventLog.add(c, Cat.LOCKS, "Sleep: phone open (by: $why)")
    }

    private fun grant(c: Context, d: DevicePolicyManager, a: ComponentName) {
        for (p in listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS)) {
            d.setPermissionGrantState(a, c.packageName, p, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED)
        }
    }

    /** The emergency dialer only, never the normal one. null = this phone has none we can open. */
    fun emergencyIntent(c: Context): Intent? {
        for (action in listOf("com.android.phone.EmergencyDialer.DIAL", "android.intent.action.DIAL_EMERGENCY")) {
            val i = Intent(action)
            val found = c.packageManager.queryIntentActivities(i, PackageManager.MATCH_SYSTEM_ONLY).firstOrNull() ?: continue
            return i.setClassName(found.activityInfo.packageName, found.activityInfo.name)
        }
        return null
    }

    /** What lock mode lets through: Focaryn, calls, the emergency dialer and the alarm apps. */
    fun allowedPackages(c: Context): Set<String> {
        val out = LinkedHashSet<String>()
        out.add(c.packageName)
        guard {
            val t = c.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            t.defaultDialerPackage?.let { out.add(it) }
            t.systemDialerPackage?.let { out.add(it) }
        }
        listOf("com.android.phone", "com.android.server.telecom", "com.android.incallui", "com.samsung.android.incallui")
            .filter { SleepAlarms.installed(c, it) }
            .forEach { out.add(it) }
        emergencyIntent(c)?.component?.packageName?.let { out.add(it) }
        out.addAll(SleepAlarms.allowed(c))
        return out
    }

    /** Debugging is blocked for the night. "Always blocked" in Settings stays as it is. */
    private fun debugging(c: Context, night: Boolean) {
        val d = Policy.dpm(c)
        val a = Policy.admin(c)
        guard {
            if (night) {
                d.addUserRestriction(a, UserManager.DISALLOW_DEBUGGING_FEATURES)
                SleepStore.setDebugBlocked(c, true)
            } else if (SleepStore.debugBlocked(c)) {
                if (AppSettings.get(c).debugMode != DebugMode.ALWAYS) {
                    d.clearUserRestriction(a, UserManager.DISALLOW_DEBUGGING_FEATURES)
                }
                SleepStore.setDebugBlocked(c, false)
            }
        }
    }

    /** The quick check from the background service: only acts when the phone does not match the clock. */
    fun poll(c: Context) {
        val cur = current(c)
        // A headset button or a player that restarts itself is stopped again.
        if (cur.locked) Quiet.stopIfPlaying(c)
        val matches = if (cur.locked) SleepStore.applied(c) && inLockTask(c) else !SleepStore.applied(c)
        if (!matches) sync(c, "check")
    }

    // ---------------------------------------------------------------- notices and alarms

    private fun notices(c: Context, cur: Now, now: Long) {
        val s = SleepStore.night(c)
        if (cur.id != 0L && !cur.locked && s.nightId == cur.id) {
            SleepNotices.open(c, s.openUntil)
            if (s.openUntil - now <= 61_000L && SleepStore.markOnce(c, "minute", s.openUntil)) SleepNotices.oneMinute(c)
        } else {
            SleepNotices.clearOpen(c)
        }
        if (cur.id != 0L) {
            SleepNotices.clearReminders(c)
            return
        }
        if (!SleepStore.enabled(c)) return
        val rule = SleepStore.rule(c) ?: return
        val night = SleepRules.nextNight(rule, now) ?: return
        val at = ScheduleRule.clock(minuteOfDay(rule.zone, night.start))
        when (SleepRules.phase(rule, now)) {
            Phase.WARNING -> if (SleepStore.markOnce(c, "warn", night.id)) SleepNotices.warn(c, at)
            Phase.REMINDER -> if (SleepStore.markOnce(c, "remind", night.id)) SleepNotices.remind(c, at)
            else -> {}
        }
    }

    private fun minuteOfDay(zone: String, ms: Long): Int {
        val t = Instant.ofEpochMilli(ms).atZone(ZoneId.of(zone))
        return t.hour * 60 + t.minute
    }

    private fun alarmIntent(c: Context): PendingIntent {
        val i = Intent(c, BootReceiver::class.java).setAction(ACTION)
        return PendingIntent.getBroadcast(c, ALARM_CODE, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun arm(c: Context, now: Long) = guard {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val moments = mutableListOf<Long>()
        val testStart = SleepStore.testStart(c)
        val testUntil = SleepStore.testUntil(c)
        if (testUntil > now) {
            moments.add(testStart)
            moments.add(testUntil)
        }
        val s = SleepStore.night(c)
        if (SleepRules.isOpen(s, now)) {
            moments.add(s.openUntil - 60_000L)
            moments.add(s.openUntil)
        }
        val rule = SleepStore.rule(c)
        if (SleepStore.enabled(c) && rule != null) {
            SleepRules.nextMoment(rule, s, now)?.let { moments.add(it) }
        }
        val next = moments.filter { it > now }.minOrNull()
        if (next == null) {
            am.cancel(alarmIntent(c))
        } else {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarmIntent(c))
            } catch (_: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarmIntent(c))
            }
        }
    }
}
