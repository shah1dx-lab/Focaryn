package dev.focaryn.engine

import android.content.Context
import dev.focaryn.Policy
import dev.focaryn.data.Db

/**
 * The only place that calls DevicePolicyManager.setPackagesSuspended. Several reasons can want a package
 * paused (the browser guard, schedule locks and Sleep mode); if each called Android on its own, one would undo the
 * other. Each reason stores its wish here, and every call reconciles all wishes together
 * (the rules are in [SuspendPlan]). A pause is stored by Android, so it survives a reboot.
 */
object Suspender {
    enum class Reason { GUARD, SCHEDULE, SLEEP }

    /** What one call did, for the caller's own log lines (only packages that belong to its own wish). */
    class Result(val paused: Set<String>, val opened: Set<String>, val failed: Set<String>)

    private fun prefs(c: Context) =
        Db.deviceContext(c).getSharedPreferences("focaryn_suspend", Context.MODE_PRIVATE)

    private fun read(c: Context, key: String): Set<String> =
        HashSet(prefs(c).getStringSet(key, emptySet()) ?: emptySet())

    private fun isPaused(c: Context, pkg: String): Boolean = try {
        Policy.dpm(c).isPackageSuspended(Policy.admin(c), pkg)
    } catch (_: Throwable) {
        false
    }

    /** Asks Android; returns the packages it refused (an exception counts as all refused). */
    private fun apply(c: Context, pkgs: Set<String>, pause: Boolean): Set<String> {
        if (pkgs.isEmpty()) return emptySet()
        return try {
            Policy.dpm(c).setPackagesSuspended(Policy.admin(c), pkgs.toTypedArray(), pause).toSet()
        } catch (_: Throwable) {
            pkgs
        }
    }

    /**
     * Stores the wish of [reason] and brings Android in line with all wishes. Call it every tick: if
     * somebody un-paused a package from outside, the next call pauses it again. [skipGuard] only means
     * something for the guard (it replaces the stored skip list); it never frees a scheduled package.
     */
    @Synchronized
    fun set(c: Context, reason: Reason, pkgs: Set<String>, skipGuard: Set<String> = emptySet()): Result {
        if (!Policy.isOwner(c)) return Result(emptySet(), emptySet(), emptySet())
        var wGuard = read(c, "w_guard")
        var wSchedule = read(c, "w_schedule")
        var skip = read(c, "skip_guard")
        var wSleep = read(c, "w_sleep")
        val previous = when (reason) {
            Reason.GUARD -> wGuard
            Reason.SCHEDULE -> wSchedule
            Reason.SLEEP -> wSleep
        }
        when (reason) {
            Reason.GUARD -> {
                wGuard = pkgs
                skip = skipGuard
            }
            Reason.SCHEDULE -> wSchedule = pkgs
            Reason.SLEEP -> wSleep = pkgs
        }
        // The wish is saved first: if we are killed half way, the next tick finishes the job.
        prefs(c).edit()
            .putStringSet("w_guard", wGuard)
            .putStringSet("w_schedule", wSchedule)
            .putStringSet("skip_guard", skip)
            .putStringSet("w_sleep", wSleep)
            .apply()

        val mine = read(c, "mine")
        val plan = SuspendPlan.decide(wGuard, wSchedule, skip, mine, wSleep) { isPaused(c, it) }
        apply(c, plan.toOpen, false)
        val failed = apply(c, plan.toPause, true)
        prefs(c).edit().putStringSet("mine", SuspendPlan.nextMine(mine, plan, failed)).apply()

        val own = when (reason) {
            Reason.GUARD -> wGuard - skip
            Reason.SCHEDULE -> wSchedule
            Reason.SLEEP -> wSleep
        }
        return Result(
            paused = (plan.toPause - failed).filter { it in own }.toSet(),
            opened = plan.toOpen.filter { it in previous }.toSet(),
            failed = failed.filter { it in own }.toSet(),
        )
    }

    fun clear(c: Context, reason: Reason): Result = set(c, reason, emptySet())

    /** Packages we have paused (all reasons, or one). For Health and the Sites status. */
    fun pausedByUs(c: Context, reason: Reason? = null): Set<String> {
        val mine = read(c, "mine")
        return when (reason) {
            null -> mine
            Reason.GUARD -> mine.intersect(read(c, "w_guard") - read(c, "skip_guard"))
            Reason.SCHEDULE -> mine.intersect(read(c, "w_schedule"))
            Reason.SLEEP -> mine.intersect(read(c, "w_sleep"))
        }
    }

    /** True while [reason] has a stored wish, also one that was cut short half way. */
    fun wants(c: Context, reason: Reason): Boolean = read(
        c,
        when (reason) {
            Reason.GUARD -> "w_guard"
            Reason.SCHEDULE -> "w_schedule"
            Reason.SLEEP -> "w_sleep"
        },
    ).isNotEmpty()
}
