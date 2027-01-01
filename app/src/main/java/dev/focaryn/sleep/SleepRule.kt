package dev.focaryn.sleep

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * All the rules of Sleep mode. Pure: java.time only, so it is unit tested.
 * Unlike a schedule lock, a damaged rule means NOT locked: a bug must never keep the phone shut.
 * Sleep uses the phone clock, which the Device Owner stops the person from changing.
 */
data class SleepRule(
    val zone: String,
    /** Bit 0 = Monday ... bit 6 = Sunday: the evenings a night starts. */
    val nights: Int,
    val startMin: Int,
    val endMin: Int,
    val tries: Int,
    /** 1 = Monday ... 7 = Sunday. */
    val changeDay: Int,
)

/** One night. [id] is the start moment, so a new night always gets a new id. */
data class Night(val id: Long, val start: Long, val end: Long)

/** What happened in one night. [openUntil] is the end of a running try or of the extra minutes. */
data class NightState(
    val nightId: Long = 0L,
    val triesUsed: Int = 0,
    val extraUsed: Boolean = false,
    val openUntil: Long = 0L,
)

enum class Phase { WAITING, WARNING, REMINDER, NIGHT }

object SleepRules {
    const val MIN_TRIES = 3
    const val MAX_TRIES = 5
    const val TRY_MS = 5 * 60_000L
    const val EXTRA_MS = 5 * 60_000L
    const val WARN_MS = 30 * 60_000L
    const val REMIND_MS = 15 * 60_000L
    const val MIN_NIGHT_MIN = 15
    const val MAX_NIGHT_MIN = 12 * 60
    const val TEST_MS = 10 * 60_000L
    const val TEST_TRY_MS = 60_000L
    private const val DAY = 1440

    private fun zoneOf(id: String): ZoneId? = try {
        ZoneId.of(id)
    } catch (_: Exception) {
        null
    }

    fun lengthMinutes(r: SleepRule): Int = if (r.endMin > r.startMin) r.endMin - r.startMin else r.endMin + DAY - r.startMin

    /** null = valid, else one plain sentence for the screen. */
    fun problem(r: SleepRule): String? {
        if (zoneOf(r.zone) == null) return "The time zone is not valid."
        if (r.nights !in 1..127) return "Tick at least one night."
        if (r.startMin !in 0 until DAY || r.endMin !in 0 until DAY) return "Times must be inside one day."
        if (r.startMin == r.endMin) return "Sleep and wake time cannot be the same."
        if (lengthMinutes(r) < MIN_NIGHT_MIN) return "A night must be at least 15 minutes."
        if (lengthMinutes(r) > MAX_NIGHT_MIN) return "A night can be 12 hours at most."
        if (r.tries !in MIN_TRIES..MAX_TRIES) return "Pick 3 to 5 tries."
        if (r.changeDay !in 1..7) return "Pick a change day."
        return null
    }

    private fun window(r: SleepRule, date: LocalDate, zone: ZoneId): Night? {
        if (((r.nights shr (date.dayOfWeek.value - 1)) and 1) == 0) return null
        val start = date.atTime(r.startMin / 60, r.startMin % 60).atZone(zone).toInstant().toEpochMilli()
        val endDate = if (r.endMin > r.startMin) date else date.plusDays(1)
        val wake = endDate.atTime(r.endMin / 60, r.endMin % 60).atZone(zone).toInstant().toEpochMilli()
        // A clock change can stretch a night; it never goes past 12 hours.
        val end = minOf(wake, start + MAX_NIGHT_MIN * 60_000L)
        return if (end > start) Night(start, start, end) else null
    }

    /** The running night, or else the next one. null when the rule is damaged. */
    fun nextNight(r: SleepRule, nowMs: Long): Night? {
        if (problem(r) != null) return null
        val zone = zoneOf(r.zone) ?: return null
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        for (off in -1L..8L) {
            val w = window(r, today.plusDays(off), zone) ?: continue
            if (w.end > nowMs) return w
        }
        return null
    }

    fun activeNight(r: SleepRule, nowMs: Long): Night? = nextNight(r, nowMs)?.takeIf { nowMs >= it.start }

    fun phase(r: SleepRule, nowMs: Long): Phase {
        val n = nextNight(r, nowMs) ?: return Phase.WAITING
        return when {
            nowMs >= n.start -> Phase.NIGHT
            nowMs >= n.start - REMIND_MS -> Phase.REMINDER
            nowMs >= n.start - WARN_MS -> Phase.WARNING
            else -> Phase.WAITING
        }
    }

    /** Changes are possible on the change day only, and never from the first warning until wake time. */
    fun canEdit(r: SleepRule, nowMs: Long): Boolean {
        if (problem(r) != null) return true
        val zone = zoneOf(r.zone) ?: return true
        if (phase(r, nowMs) != Phase.WAITING) return false
        return Instant.ofEpochMilli(nowMs).atZone(zone).dayOfWeek.value == r.changeDay
    }

    fun forNight(s: NightState, nightId: Long): NightState = if (s.nightId == nightId) s else NightState(nightId = nightId)

    /** True while a try or the extra minutes are running. A value too far ahead counts as over. */
    fun isOpen(s: NightState, nowMs: Long): Boolean = s.openUntil > nowMs && s.openUntil - nowMs <= maxOf(TRY_MS, EXTRA_MS)

    fun triesLeft(tries: Int, s: NightState): Int = (tries - s.triesUsed).coerceAtLeast(0)

    fun useTry(tries: Int, s: NightState, nowMs: Long, lengthMs: Long = TRY_MS): NightState? =
        if (isOpen(s, nowMs) || triesLeft(tries, s) == 0) null
        else s.copy(triesUsed = s.triesUsed + 1, openUntil = nowMs + lengthMs)

    /** Offered once, only in the first 5 minutes, and not when the phone was switched on after sleep time. */
    fun canExtra(n: Night, s: NightState, nowMs: Long, bootedAtMs: Long): Boolean =
        !s.extraUsed && !isOpen(s, nowMs) && nowMs >= n.start && nowMs < n.start + EXTRA_MS && bootedAtMs <= n.start

    fun useExtra(s: NightState, nowMs: Long): NightState = s.copy(extraUsed = true, openUntil = nowMs + EXTRA_MS)

    /** The next moment something has to happen, strictly after [nowMs]. */
    fun nextMoment(r: SleepRule, s: NightState, nowMs: Long): Long? {
        val n = nextNight(r, nowMs) ?: return null
        val list = mutableListOf(n.start - WARN_MS, n.start - REMIND_MS, n.start, n.end)
        if (s.nightId == n.id && isOpen(s, nowMs)) {
            list.add(s.openUntil - 60_000L)
            list.add(s.openUntil)
        }
        return list.filter { it > nowMs }.minOrNull()
    }
}

/** Which apps are offered in the "Alarm apps" list. Android has no "this is an alarm clock" label. */
object AlarmPick {
    private val NAME = Regex("alarm|clock|awake|wake|sleep")

    fun offer(
        name: String,
        alarmIntent: Boolean,
        nextAlarm: Boolean,
        exactAlarm: Boolean,
        fullScreen: Boolean,
        browser: Boolean,
        /** Android calls it a video, music, game or social app. */
        media: Boolean,
    ): Boolean = when {
        browser -> false
        alarmIntent || nextAlarm -> true
        media -> false
        exactAlarm && fullScreen -> true
        else -> (exactAlarm || fullScreen) && NAME.containsMatchIn(name.lowercase())
    }
}
