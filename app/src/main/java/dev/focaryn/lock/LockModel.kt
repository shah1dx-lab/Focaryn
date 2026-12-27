package dev.focaryn.lock

import org.json.JSONArray
import org.json.JSONObject

/**
 * The ways an item can be locked. DATE is a plain time lock; DRAND is a time lock that also asks for a
 * password when it ends (v2.1 names: "Time lock" and "Time lock + password"). The stored names did not change.
 */
enum class LockType(val label: String) {
    PERMANENT("Permanent"),
    DATE("Time lock"),
    DRAND("Time lock + password"),
    /** Blocks in a window on chosen weekdays; never removes anything (v2.1). */
    SCHEDULE("Schedule"),
}

/**
 * A schedule: locked from [startMin] to [endMin] (minutes after midnight, local time in [zone]) on the days
 * whose bit is set in [days] (bit0 = Monday ... bit6 = Sunday; a day means the day the window STARTS). When the
 * end is not later than the start the window ends the next day. [changeDay] (1 = Monday ... 7 = Sunday) is the one
 * weekday when the schedule may be changed or ended. The zone is saved so the phone's zone cannot move it.
 */
data class Schedule(
    val zone: String,
    val days: Int,
    val startMin: Int,
    val endMin: Int,
    val changeDay: Int,
    /** Trusted epoch millis of the last change, 0 when unknown. */
    val changedAt: Long = 0L,
)

/**
 * One lock. A lock stores a drand ROUND number, never a clock time, so the phone clock can not
 * move it. [ciphertext], [verifier] and [passphrase] are used only by the drand password lock
 * for the other types they stay empty.
 */
data class Lock(
    val type: LockType,
    val round: Long = 0L,
    val ciphertext: String = "",
    val verifier: String = "",
    val passphrase: Boolean = false,
    /** Trusted epoch millis when it was locked, 0 when unknown. */
    val lockedAt: Long = 0L,
    val extended: Int = 0,
    /** Only for SCHEDULE locks. */
    val schedule: Schedule? = null,
)

/** What an app item blocks. Everything is optional; an empty rule matches nothing. */
data class AppRule(
    val packages: List<String> = emptyList(),
    val prefixes: List<String> = emptyList(),
    val names: List<String> = emptyList(),
    /** Lower-case SHA-256 hex of signing certificates. */
    val signers: List<String> = emptyList(),
    /** When a not-yet-installed pick shows up, save its signing key (only after a package match). */
    val learnKey: Boolean = false,
) {
    fun isEmpty() = packages.isEmpty() && prefixes.isEmpty() && names.isEmpty() && signers.isEmpty()
}

data class SiteRule(val domains: List<String> = emptyList())

/** Everything that is stored in the `json` column of an item row. */
data class ItemData(
    val app: AppRule? = null,
    val site: SiteRule? = null,
    val lock: Lock? = null,
    /** Package whose launcher icon is shown as the logo (apps), may be empty. */
    val iconPkg: String = "",
    /** Cached logo file name for sites, may be empty. */
    val logo: String = "",
) {
    fun toJson(): String {
        val o = JSONObject()
        if (app != null) {
            val a = JSONObject()
            a.put("packages", JSONArray(app.packages))
            a.put("prefixes", JSONArray(app.prefixes))
            a.put("names", JSONArray(app.names))
            a.put("signers", JSONArray(app.signers))
            a.put("learnKey", app.learnKey)
            o.put("app", a)
        }
        if (site != null) {
            val s = JSONObject()
            s.put("domains", JSONArray(site.domains))
            o.put("site", s)
        }
        if (lock != null) {
            val l = JSONObject()
            l.put("type", lock.type.name)
            l.put("round", lock.round)
            l.put("ciphertext", lock.ciphertext)
            l.put("verifier", lock.verifier)
            l.put("passphrase", lock.passphrase)
            l.put("lockedAt", lock.lockedAt)
            l.put("extended", lock.extended)
            val sc = lock.schedule
            if (sc != null) {
                val j = JSONObject()
                j.put("zone", sc.zone)
                j.put("days", sc.days)
                j.put("start", sc.startMin)
                j.put("end", sc.endMin)
                j.put("changeDay", sc.changeDay)
                j.put("changedAt", sc.changedAt)
                l.put("schedule", j)
            }
            o.put("lock", l)
        }
        o.put("iconPkg", iconPkg)
        o.put("logo", logo)
        return o.toString()
    }

    companion object {
        private fun strings(a: JSONArray?): List<String> {
            if (a == null) return emptyList()
            val out = ArrayList<String>(a.length())
            for (i in 0 until a.length()) {
                val v = a.optString(i, "")
                if (v.isNotEmpty()) out.add(v)
            }
            return out
        }

        /** Never throws: a broken row decodes to an empty ItemData (which blocks nothing). */
        fun fromJson(json: String): ItemData {
            return try {
                val o = JSONObject(json)
                val app = o.optJSONObject("app")?.let {
                    AppRule(
                        packages = strings(it.optJSONArray("packages")),
                        prefixes = strings(it.optJSONArray("prefixes")),
                        names = strings(it.optJSONArray("names")),
                        signers = strings(it.optJSONArray("signers")),
                        learnKey = it.optBoolean("learnKey", false),
                    )
                }
                val site = o.optJSONObject("site")?.let { SiteRule(strings(it.optJSONArray("domains"))) }
                val lock = o.optJSONObject("lock")?.let {
                    val type = LockType.values().firstOrNull { t -> t.name == it.optString("type") }
                    if (type == null) null else Lock(
                        type = type,
                        round = it.optLong("round", 0L),
                        ciphertext = it.optString("ciphertext", ""),
                        verifier = it.optString("verifier", ""),
                        passphrase = it.optBoolean("passphrase", false),
                        lockedAt = it.optLong("lockedAt", 0L),
                        extended = it.optInt("extended", 0),
                        // Missing numbers get values that fail ScheduleRule.problem, so a damaged schedule is
                        // treated as invalid (and an invalid schedule counts as locked).
                        schedule = it.optJSONObject("schedule")?.let { j ->
                            Schedule(
                                zone = j.optString("zone", ""),
                                days = j.optInt("days", 0),
                                startMin = j.optInt("start", -1),
                                endMin = j.optInt("end", -1),
                                changeDay = j.optInt("changeDay", 0),
                                changedAt = j.optLong("changedAt", 0L),
                            )
                        },
                    )
                }
                ItemData(app, site, lock, o.optString("iconPkg", ""), o.optString("logo", ""))
            } catch (_: Exception) {
                ItemData()
            }
        }
    }
}
