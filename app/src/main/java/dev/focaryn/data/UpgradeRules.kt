package dev.focaryn.data

/**
 * What happened between the version that ran last and the one that runs now. Pure Kotlin, so it is
 * unit tested. See docs/MAINTAINING.md for the rules that keep updates safe.
 */
object UpgradeRules {
    enum class Kind { FIRST_RUN, SAME, UPDATED, OLDER }

    fun kind(saved: Int, now: Int): Kind = when {
        saved <= 0 -> Kind.FIRST_RUN
        saved == now -> Kind.SAME
        saved < now -> Kind.UPDATED
        else -> Kind.OLDER
    }

    /** The one-time steps to run, in order: every step above [saved] and not above [now]. */
    fun due(saved: Int, now: Int, steps: List<Int>): List<Int> =
        steps.filter { it > saved && it <= now }.sorted()
}
