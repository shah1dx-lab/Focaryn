package dev.focaryn.lock

/**
 * The rules of locking, kept free of Android classes so they can be unit tested.
 * Nothing here can make a lock weaker: dates only move later, and Permanent is a one-way door.
 */
object LockRules {
    const val MIN_MS = 5L * 60L * 1000L
    const val MAX_MS = 10L * 365L * 24L * 3600L * 1000L

    const val WORD_LOCK = "LOCK"
    const val WORD_PERMANENT = "PERMANENT"

    fun confirmWord(type: LockType): String = if (type == LockType.PERMANENT) WORD_PERMANENT else WORD_LOCK

    fun confirmOk(typed: String, type: LockType): Boolean =
        typed.trim().equals(confirmWord(type), ignoreCase = true)

    fun validLength(ms: Long): Boolean = ms in MIN_MS..MAX_MS

    /** Longest "Hours and minutes" length: 24 hours. */
    const val HM_MAX_MS = 24L * 3600L * 1000L

    /**
     * "Hours and minutes" length: hours 0..24, minutes 0..59, total from 5 minutes to 24 hours.
     * Returns null for anything else (negative, too short, too long, or a bad minute).
     */
    fun hmToMs(h: Int, m: Int): Long? {
        if (h !in 0..24 || m !in 0..59) return null
        val ms = (h * 60L + m) * 60_000L
        return if (ms in MIN_MS..HM_MAX_MS) ms else null
    }

    /** A moved date must be strictly later than the old one. Only time locks (with or without a password) can move. */
    fun canExtend(old: Lock, newRound: Long): Boolean =
        (old.type == LockType.DATE || old.type == LockType.DRAND) && newRound > old.round

    fun canMakePermanent(old: Lock): Boolean = old.type != LockType.PERMANENT

    fun extend(old: Lock, newRound: Long): Lock = old.copy(round = newRound, extended = old.extended + 1)

    /** A schedule may be changed or ended only on its change day, and only with a verified clock. */
    fun canEditSchedule(old: Lock, nowMs: Long?): Boolean {
        val s = old.schedule ?: return false
        return old.type == LockType.SCHEDULE && nowMs != null && ScheduleRule.canEdit(s, nowMs)
    }

    fun editSchedule(old: Lock, new: Schedule, nowMs: Long): Lock = old.copy(schedule = new.copy(changedAt = nowMs))

    fun makePermanent(old: Lock): Lock =
        Lock(LockType.PERMANENT, lockedAt = old.lockedAt, extended = old.extended)

    /**
     * Date locks end when the trusted round has reached the lock's round. A null trusted round
     * (clock not verified) never ends a lock. Drand and Permanent locks never end by themselves.
     */
    fun dateDue(lock: Lock, trustedRound: Long?): Boolean =
        lock.type == LockType.DATE && trustedRound != null && trustedRound >= lock.round
}
