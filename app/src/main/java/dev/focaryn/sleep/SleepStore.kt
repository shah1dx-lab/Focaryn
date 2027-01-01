package dev.focaryn.sleep

import android.content.Context
import android.content.SharedPreferences
import dev.focaryn.data.Db

/** Sleep settings and tonight's counters, in device-protected storage (readable right after boot). */
object SleepStore {
    private fun prefs(c: Context): SharedPreferences =
        Db.deviceContext(c).getSharedPreferences("focaryn_sleep", Context.MODE_PRIVATE)

    fun enabled(c: Context): Boolean = prefs(c).getBoolean("enabled", false)

    /** The saved rule, or null when nothing was ever saved. */
    fun rule(c: Context): SleepRule? {
        val p = prefs(c)
        val zone = p.getString("zone", null) ?: return null
        return SleepRule(
            zone = zone,
            nights = p.getInt("nights", 127),
            startMin = p.getInt("start", 23 * 60),
            endMin = p.getInt("end", 6 * 60),
            tries = p.getInt("tries", SleepRules.MIN_TRIES),
            changeDay = p.getInt("change_day", 7),
        )
    }

    fun save(c: Context, r: SleepRule, enabled: Boolean) {
        prefs(c).edit()
            .putString("zone", r.zone)
            .putInt("nights", r.nights)
            .putInt("start", r.startMin)
            .putInt("end", r.endMin)
            .putInt("tries", r.tries)
            .putInt("change_day", r.changeDay)
            .putBoolean("enabled", enabled)
            .commit()
    }

    /** Keeps the choices on the screen before Sleep is on. Never touches the on/off switch. */
    fun saveDraft(c: Context, r: SleepRule) {
        if (enabled(c)) return
        prefs(c).edit()
            .putString("zone", r.zone)
            .putInt("nights", r.nights)
            .putInt("start", r.startMin)
            .putInt("end", r.endMin)
            .putInt("tries", r.tries)
            .putInt("change_day", r.changeDay)
            .apply()
    }

    /** The ticked alarm apps, or null when nothing was ever ticked. */
    fun alarmApps(c: Context): Set<String>? = prefs(c).getStringSet("alarm_apps", null)?.let { HashSet(it) }

    fun setAlarmApps(c: Context, apps: Set<String>) {
        prefs(c).edit().putStringSet("alarm_apps", HashSet(apps)).commit()
    }

    fun setOff(c: Context) {
        prefs(c).edit().putBoolean("enabled", false).commit()
    }

    fun night(c: Context): NightState {
        val p = prefs(c)
        return NightState(
            nightId = p.getLong("night_id", 0L),
            triesUsed = p.getInt("night_tries", 0),
            extraUsed = p.getBoolean("night_extra", false),
            openUntil = p.getLong("night_open_until", 0L),
        )
    }

    fun saveNight(c: Context, s: NightState) {
        prefs(c).edit()
            .putLong("night_id", s.nightId)
            .putInt("night_tries", s.triesUsed)
            .putBoolean("night_extra", s.extraUsed)
            .putLong("night_open_until", s.openUntil)
            .commit()
    }

    // ---- the 10-minute test

    fun testStart(c: Context): Long = prefs(c).getLong("test_start", 0L)

    fun testUntil(c: Context): Long = prefs(c).getLong("test_until", 0L)

    fun setTest(c: Context, start: Long, until: Long) {
        prefs(c).edit().putLong("test_start", start).putLong("test_until", until).commit()
    }

    /** True once a test lock really held the screen. Needed before the first Turn on. */
    fun testDone(c: Context): Boolean = prefs(c).getBoolean("test_done", false)

    fun setTestDone(c: Context) {
        prefs(c).edit().putBoolean("test_done", true).apply()
    }

    // ---- flags

    /** True while Focaryn has put lock task and the home screen in place. */
    fun applied(c: Context): Boolean = prefs(c).getBoolean("applied", false)

    fun setApplied(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("applied", v).commit()
    }

    fun debugBlocked(c: Context): Boolean = prefs(c).getBoolean("debug_blocked", false)

    fun setDebugBlocked(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("debug_blocked", v).commit()
    }

    /** Lock screen starts that did not survive 5 seconds. */
    fun crashCount(c: Context): Int = prefs(c).getInt("crashes", 0)

    fun setCrashCount(c: Context, n: Int) {
        prefs(c).edit().putInt("crashes", n).commit()
    }

    /** The night (or test) Focaryn gave up on after repeated crashes. */
    fun gaveUp(c: Context): Long = prefs(c).getLong("gave_up", 0L)

    fun setGaveUp(c: Context, nightId: Long) {
        prefs(c).edit().putLong("gave_up", nightId).commit()
    }

    /** One-time marks, so each notice is sent once. */
    fun markOnce(c: Context, key: String, value: Long): Boolean {
        val p = prefs(c)
        if (p.getLong("mark_$key", 0L) == value) return false
        p.edit().putLong("mark_$key", value).commit()
        return true
    }
}
