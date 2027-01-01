package dev.focaryn.engine

/**
 * Pure planner for [Suspender], the one object that pauses packages. Three reasons can want a package
 * paused: the browser guard, a schedule lock and Sleep mode. A package stays paused while any of them wants it.
 * [skipGuard] removes packages from the guard's wish only, so the coverage test can open a browser
 * for a short time but never a package a schedule wants paused.
 */
object SuspendPlan {
    class Plan(
        /** Every package that should be paused now. */
        val target: Set<String>,
        /** Paused by us earlier, wanted by nobody now. */
        val toOpen: Set<String>,
        /** Wanted but Android says it is not paused. */
        val toPause: Set<String>,
    )

    fun decide(
        wantGuard: Set<String>,
        wantSchedule: Set<String>,
        skipGuard: Set<String>,
        mine: Set<String>,
        wantSleep: Set<String> = emptySet(),
        isPaused: (String) -> Boolean,
    ): Plan {
        val target = (wantGuard - skipGuard) + wantSchedule + wantSleep
        val toOpen = mine - target
        val toPause = target.filter { !isPaused(it) }.toSet()
        return Plan(target, toOpen, toPause)
    }

    /** What counts as ours after the calls: everything wanted paused, except what Android refused. */
    fun nextMine(mine: Set<String>, plan: Plan, failedPause: Set<String>): Set<String> =
        (mine - plan.toOpen) + (plan.target - failedPause)
}
