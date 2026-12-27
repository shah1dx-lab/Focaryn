package dev.focaryn.lock

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * All the rules of a schedule lock. Pure: java.time only,
 * so it is unit tested. Times are local clock times in the zone saved with the schedule.
 * An invalid or missing schedule always counts as locked (fail closed).
 */
object ScheduleRule {
    const val MIN_BLOCK_MIN = 5
    const val MIN_FREE_MIN = 5
    const val ALL_DAYS = 127
    const val WEEKDAYS = 31
    const val WEEKEND = 96
    private const val DAY = 1440

    private val SHORT = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val LONG = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    /** Minutes the window is locked. */
    fun blockMinutes(s: Schedule): Int = if (s.endMin > s.startMin) s.endMin - s.startMin else s.endMin + DAY - s.startMin

    private fun zoneOf(id: String): ZoneId? = try {
        ZoneId.of(id)
    } catch (_: Exception) {
        null
    }

    /** null = valid, else one plain sentence for the sheet. First match wins. */
    fun problem(s: Schedule): String? {
        if (zoneOf(s.zone) == null) return "The time zone is not valid."
        if (s.days !in 1..ALL_DAYS) return "Tick at least one day."
        if (s.startMin !in 0 until DAY || s.endMin !in 0 until DAY) return "Times must be inside one day."
        if (s.startMin == s.endMin) return "The start and the end cannot be the same time."
        val block = blockMinutes(s)
        if (block < MIN_BLOCK_MIN) return "The locked part must be at least 5 minutes."
        if (block > DAY - MIN_FREE_MIN) return "Leave at least 5 minutes free. For no free time, use Permanent."
        if (s.changeDay !in 1..7) return "Pick a change day."
        return null
    }

    private fun dayOn(days: Int, date: LocalDate): Boolean = ((days shr (date.dayOfWeek.value - 1)) and 1) == 1

    private fun at(date: LocalDate, min: Int, zone: ZoneId): Long =
        date.atTime(min / 60, min % 60).atZone(zone).toInstant().toEpochMilli()

    /** Start and end (epoch millis) of the window that starts on [d], or null when that day is off or the window is empty. */
    private fun window(s: Schedule, d: LocalDate, zone: ZoneId): LongArray? {
        if (!dayOn(s.days, d)) return null
        val start = at(d, s.startMin, zone)
        val end = at(if (s.endMin > s.startMin) d else d.plusDays(1), s.endMin, zone)
        return if (end > start) longArrayOf(start, end) else null
    }

    fun isLocked(s: Schedule?, nowMs: Long): Boolean {
        if (s == null || problem(s) != null) return true
        val zone = zoneOf(s.zone) ?: return true
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        for (off in longArrayOf(0L, -1L)) {
            val w = window(s, today.plusDays(off), zone) ?: continue
            if (nowMs >= w[0] && nowMs < w[1]) return true
        }
        return false
    }

    /** Epoch millis of the next lock or open moment, strictly after [nowMs]. Only for a valid schedule. */
    fun nextChange(s: Schedule, nowMs: Long): Long {
        val zone = zoneOf(s.zone) ?: return nowMs + 60_000L
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        var best = Long.MAX_VALUE
        for (off in -1L..8L) {
            val w = window(s, today.plusDays(off), zone) ?: continue
            if (w[0] > nowMs && w[0] < best) best = w[0]
            if (w[1] > nowMs && w[1] < best) best = w[1]
        }
        return if (best == Long.MAX_VALUE) nowMs + 60_000L else best
    }

    /** True when the local weekday in the saved zone is the change day. */
    fun canEdit(s: Schedule, nowMs: Long): Boolean {
        if (problem(s) != null) return false
        val zone = zoneOf(s.zone) ?: return false
        return Instant.ofEpochMilli(nowMs).atZone(zone).dayOfWeek.value == s.changeDay
    }

    /** 0 = today is the change day. Only meaningful for a valid schedule. */
    fun daysUntilChangeDay(s: Schedule, nowMs: Long): Int {
        val zone = zoneOf(s.zone) ?: return 0
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).dayOfWeek.value
        return ((s.changeDay - today) % 7 + 7) % 7
    }

    fun dayName(day: Int): String = LONG.getOrElse(day - 1) { "?" }

    fun daysText(days: Int): String = when (days) {
        ALL_DAYS -> "Every day"
        WEEKDAYS -> "Weekdays"
        WEEKEND -> "Weekends"
        else -> SHORT.filterIndexed { i, _ -> ((days shr i) and 1) == 1 }.joinToString(", ")
    }

    /** 12 hour clock text: 0 = "12:00 AM", 420 = "7:00 AM", 1200 = "8:00 PM". */
    fun clock(min: Int): String {
        val h24 = (min / 60) % 24
        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
        return h12.toString() + ":" + (min % 60).toString().padStart(2, '0') + (if (h24 < 12) " AM" else " PM")
    }

    fun describe(s: Schedule): String = daysText(s.days) + ", " + clock(s.startMin) + " to " + clock(s.endMin)

    /** A moment as the person reads it: "8:00 PM" today, "tomorrow 8:00 AM", else "Tue 8:00 AM". Saved zone. */
    fun whenText(s: Schedule, ms: Long, nowMs: Long): String {
        val zone = zoneOf(s.zone) ?: return "later"
        val at = Instant.ofEpochMilli(ms).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val c = clock(at.hour * 60 + at.minute)
        return when (at.toLocalDate()) {
            today -> c
            today.plusDays(1) -> "tomorrow $c"
            else -> SHORT[at.dayOfWeek.value - 1] + " " + c
        }
    }

    /** "Locked until 8:00 PM" / "Free until 10:00 PM" / "Not verified yet, locked". */
    fun rowLine(s: Schedule?, nowMs: Long?): String {
        if (s == null || problem(s) != null) return "Schedule is damaged, locked"
        if (nowMs == null) return "Not verified yet, locked"
        val until = whenText(s, nextChange(s, nowMs), nowMs)
        return if (isLocked(s, nowMs)) "Locked until $until" else "Free until $until"
    }

    /** "You can change or end this today" / "You can change or end this on Sunday (in 3 days)". */
    fun changeLine(s: Schedule, nowMs: Long?): String {
        if (nowMs == null) return "The clock is not verified yet."
        if (problem(s) != null) return "The schedule is damaged."
        if (canEdit(s, nowMs)) return "You can change or end this today"
        val n = daysUntilChangeDay(s, nowMs)
        return "You can change or end this on " + dayName(s.changeDay) + if (n == 1) " (tomorrow)" else " (in $n days)"
    }

    /** "13 h", "1 h 30 min", "45 min". */
    fun hoursText(min: Int): String = when {
        min < 60 -> "$min min"
        min % 60 == 0 -> "${min / 60} h"
        else -> "${min / 60} h ${min % 60} min"
    }

    /** One plain paragraph for the form: what the person is about to lock. */
    fun summary(title: String, s: Schedule, isSite: Boolean): String {
        val days = daysText(s.days).replaceFirstChar { it.lowercase() }
        val what = if (isSite) "The site is blocked in browsers in locked hours." else "Nothing is removed. The app is paused in locked hours."
        return "$title is locked $days, ${clock(s.startMin)} to ${clock(s.endMin)}. " +
            "You can change it only on ${dayName(s.changeDay)}s. $what"
    }
}
