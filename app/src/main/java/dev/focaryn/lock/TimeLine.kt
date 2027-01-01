package dev.focaryn.lock

import dev.focaryn.data.ItemStatus
import dev.focaryn.net.Drand

/**
 * The small grey line under an item. Pure, so it is unit tested.
 * The time comes from the trusted clock. Before the first successful check the line says
 * "Not verified yet" and shows the phone clock's guess marked with a tilde.
 */
object TimeLine {
    fun text(lock: Lock?, status: ItemStatus, trustedNowMs: Long?, phoneNowMs: Long): String {
        return when (status) {
            ItemStatus.DRAFT -> "Draft, not locked yet"
            ItemStatus.RELEASED -> "Released"
            ItemStatus.LOCKED -> lockedText(lock, trustedNowMs, phoneNowMs)
        }
    }

    private fun lockedText(lock: Lock?, trustedNowMs: Long?, phoneNowMs: Long): String {
        if (lock == null) return "Locked"
        if (lock.type == LockType.PERMANENT) return "Permanent, no way out"
        if (lock.type == LockType.SCHEDULE) return ScheduleRule.rowLine(lock.schedule, trustedNowMs)
        val end = Drand.timeOf(lock.round)
        val suffix = if (lock.type == LockType.DRAND) " (then your code)" else ""
        if (trustedNowMs != null) {
            val left = end - trustedNowMs
            return if (left <= 0L) "Ending now$suffix" else "Opens in " + Fmt.longSpan(left) + suffix
        }
        val guess = end - phoneNowMs
        val g = if (guess <= 0L) "soon" else "~" + Fmt.longSpan(guess)
        return "Not verified yet, $g"
    }

    /** "Ends Jan 3, 14:20" for the detail sheet, or "" when there is no end. */
    fun endsText(lock: Lock?): String {
        if (lock == null || lock.type == LockType.PERMANENT || lock.round <= 0L) return ""
        return "Ends " + Fmt.dateTimeYear(Drand.timeOf(lock.round))
    }
}
