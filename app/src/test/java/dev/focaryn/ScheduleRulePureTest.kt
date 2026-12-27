package dev.focaryn

import dev.focaryn.lock.ItemData
import dev.focaryn.lock.Lock
import dev.focaryn.lock.LockRules
import dev.focaryn.lock.LockType
import dev.focaryn.lock.Schedule
import dev.focaryn.lock.ScheduleRule
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleRulePureTest {
    private val utc = "UTC"
    private val ny = "America/New_York"
    private val kol = "Asia/Kolkata"

    private fun sc(zone: String = utc, days: Int = 127, start: Int, end: Int, change: Int = 7) =
        Schedule(zone, days, start, end, change)

    private fun ms(zone: String, y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(ZoneId.of(zone)).toInstant().toEpochMilli()

    private fun min(h: Int, m: Int = 0) = h * 60 + m

    // ---- the user's two examples ----

    @Test
    fun example1EveryDay7amTo8pm() {
        val s = sc(start = min(7), end = min(20))
        assertNull(ScheduleRule.problem(s))
        assertEquals(13 * 60, ScheduleRule.blockMinutes(s))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 6, 59)))
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 7, 0)))
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 19, 59)))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 20, 0)))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 23, 0)))
        assertEquals(ms(utc, 2027, 1, 5, 7, 0), ScheduleRule.nextChange(s, ms(utc, 2027, 1, 5, 6, 0)))
        assertEquals(ms(utc, 2027, 1, 5, 20, 0), ScheduleRule.nextChange(s, ms(utc, 2027, 1, 5, 8, 0)))
        assertEquals(ms(utc, 2027, 1, 6, 7, 0), ScheduleRule.nextChange(s, ms(utc, 2027, 1, 5, 21, 0)))
    }

    @Test
    fun example2EveryDay10pmTo8pmNextDay() {
        val s = sc(start = min(22), end = min(20))
        assertNull(ScheduleRule.problem(s))
        assertEquals(22 * 60, ScheduleRule.blockMinutes(s))
        // free only from 8 PM to 10 PM
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 19, 59)))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 20, 0)))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 21, 59)))
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 22, 0)))
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 6, 3, 0)))
        assertEquals(ms(utc, 2027, 1, 5, 22, 0), ScheduleRule.nextChange(s, ms(utc, 2027, 1, 5, 21, 0)))
        assertEquals(ms(utc, 2027, 1, 6, 20, 0), ScheduleRule.nextChange(s, ms(utc, 2027, 1, 5, 23, 0)))
    }

    // ---- subsets of days ----

    @Test
    fun weekdaysNineToFive() {
        val s = sc(days = ScheduleRule.WEEKDAYS, start = min(9), end = min(17))
        // 2027-01-04 is a Monday
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 4, 10, 0)))
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 8, 16, 59))) // Friday
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 8, 17, 0)))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 9, 10, 0))) // Saturday
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 10, 10, 0))) // Sunday
        // Friday evening: next change is Monday 9 AM
        assertEquals(ms(utc, 2027, 1, 11, 9, 0), ScheduleRule.nextChange(s, ms(utc, 2027, 1, 8, 18, 0)))
    }

    @Test
    fun fridayNightOnlyRunsIntoSaturday() {
        val fri = 1 shl 4
        val s = sc(days = fri, start = min(22), end = min(8))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 8, 21, 59)))
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 8, 22, 0)))
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 9, 7, 59)))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 9, 8, 0)))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 9, 23, 0))) // Saturday night is not locked
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 10, 3, 0)))
        assertEquals(ms(utc, 2027, 1, 9, 8, 0), ScheduleRule.nextChange(s, ms(utc, 2027, 1, 9, 3, 0)))
        // from Saturday 9 AM the next change is next Friday 10 PM
        assertEquals(ms(utc, 2027, 1, 15, 22, 0), ScheduleRule.nextChange(s, ms(utc, 2027, 1, 9, 9, 0)))
    }

    @Test
    fun endAtMidnightMeansEndOfTheStartDay() {
        val s = sc(start = min(18), end = 0)
        assertNull(ScheduleRule.problem(s))
        assertEquals(6 * 60, ScheduleRule.blockMinutes(s))
        assertTrue(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 5, 23, 59)))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 6, 0, 0)))
        assertFalse(ScheduleRule.isLocked(s, ms(utc, 2027, 1, 6, 17, 59)))
    }

    // ---- limits ----

    @Test
    fun problems() {
        assertNull(ScheduleRule.problem(sc(start = 0, end = 5)))
        assertNull(ScheduleRule.problem(sc(start = 5, end = 0)))
        assertEquals("The time zone is not valid.", ScheduleRule.problem(sc(zone = "Mars/Base", start = 60, end = 120)))
        assertEquals("The time zone is not valid.", ScheduleRule.problem(sc(zone = "", start = 60, end = 120)))
        assertEquals("Tick at least one day.", ScheduleRule.problem(sc(days = 0, start = 60, end = 120)))
        assertEquals("Tick at least one day.", ScheduleRule.problem(sc(days = 128, start = 60, end = 120)))
        assertEquals("Times must be inside one day.", ScheduleRule.problem(sc(start = -1, end = 120)))
        assertEquals("Times must be inside one day.", ScheduleRule.problem(sc(start = 60, end = 1440)))
        assertEquals("The start and the end cannot be the same time.", ScheduleRule.problem(sc(start = 600, end = 600)))
        assertEquals("The locked part must be at least 5 minutes.", ScheduleRule.problem(sc(start = 600, end = 604)))
        assertNull(ScheduleRule.problem(sc(start = 600, end = 605)))
        // locked 23 h 55 min (1435) is the most; 23 h 56 is too much
        assertNull(ScheduleRule.problem(sc(start = 0, end = 1435)))
        assertEquals("Leave at least 5 minutes free. For no free time, use Permanent.", ScheduleRule.problem(sc(start = 0, end = 1436)))
        assertEquals("Leave at least 5 minutes free. For no free time, use Permanent.", ScheduleRule.problem(sc(start = 5, end = 4)))
        assertNull(ScheduleRule.problem(sc(start = 10, end = 5))) // 23 h 55 min across midnight
        assertEquals("Leave at least 5 minutes free. For no free time, use Permanent.", ScheduleRule.problem(sc(start = 6, end = 5)))
        assertEquals("Pick a change day.", ScheduleRule.problem(sc(start = 60, end = 120, change = 0)))
        assertEquals("Pick a change day.", ScheduleRule.problem(sc(start = 60, end = 120, change = 8)))
    }

    @Test
    fun invalidOrMissingFailsClosed() {
        assertTrue(ScheduleRule.isLocked(null, 0L))
        assertTrue(ScheduleRule.isLocked(sc(zone = "nope", start = 60, end = 120), 1_700_000_000_000L))
        assertTrue(ScheduleRule.isLocked(sc(days = 0, start = 60, end = 120), 1_700_000_000_000L))
        assertFalse(ScheduleRule.canEdit(sc(days = 0, start = 60, end = 120), 1_700_000_000_000L))
        assertEquals("Schedule is damaged, locked", ScheduleRule.rowLine(null, 5L))
    }

    // ---- property test: minute by minute against a plain reference ----

    /** Reference: locked iff some ticked start day D has localStart(D) <= local(now) < localEnd(D), all as local date-times. */
    private fun reference(s: Schedule, nowMs: Long): Boolean {
        val zone = ZoneId.of(s.zone)
        val local = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone).toLocalDateTime()
        for (off in -2L..1L) {
            val d: LocalDate = local.toLocalDate().plusDays(off)
            if (((s.days shr (d.dayOfWeek.value - 1)) and 1) == 0) continue
            val start = d.atTime(s.startMin / 60, s.startMin % 60)
            val endDate = if (s.endMin > s.startMin) d else d.plusDays(1)
            val end = endDate.atTime(s.endMin / 60, s.endMin % 60)
            if (!local.isBefore(start) && local.isBefore(end)) return true
        }
        return false
    }

    private val samples = listOf(
        sc(start = min(7), end = min(20)),
        sc(start = min(22), end = min(20)),
        sc(days = ScheduleRule.WEEKDAYS, start = min(9), end = min(17)),
        sc(days = 1 shl 4, start = min(22), end = min(8)),
        sc(days = 0b1010101, start = min(23, 30), end = min(0, 10)),
        sc(days = ScheduleRule.WEEKEND, start = min(0), end = min(23, 55)),
        sc(start = min(23, 55), end = min(0, 5)),
    )

    private fun property(zone: String, y: Int, mo: Int, d: Int) {
        val z = ZoneId.of(zone)
        val from = LocalDateTime.of(y, mo, d, 0, 0).atZone(z).toInstant().toEpochMilli()
        for (base in samples) {
            val s = base.copy(zone = zone)
            assertNull(ScheduleRule.problem(s))
            var prev: Boolean? = null
            var m = 0
            while (m < 14 * 24 * 60) {
                val now = from + m * 60_000L
                val expect = reference(s, now)
                assertEquals("zone=$zone sched=$s minute=$m", expect, ScheduleRule.isLocked(s, now))
                // nextChange is the first later moment where the answer flips (checked at minute steps)
                if (m % 37 == 0) {
                    val next = ScheduleRule.nextChange(s, now)
                    assertTrue(next > now)
                    val flip = next - (next % 60_000L)
                    if (flip > now) {
                        // one minute before the change the state is unchanged, at the change it flipped
                        assertEquals(ScheduleRule.isLocked(s, now), ScheduleRule.isLocked(s, next - 60_000L))
                        assertEquals(!ScheduleRule.isLocked(s, now), ScheduleRule.isLocked(s, next))
                    }
                }
                prev = expect
                m += 1
            }
            assertNotNull(prev)
        }
    }

    @Test
    fun propertyUtc() = property(utc, 2027, 1, 4)

    @Test
    fun propertyNewYorkWithoutDst() = property(ny, 2027, 1, 4)

    @Test
    fun propertyKolkata() = property(kol, 2027, 1, 4)

    // ---- daylight saving ----

    @Test
    fun springForwardNewYork14March2027() {
        val z = ZoneId.of(ny)
        // every day 10 PM to 8 AM: Saturday night 13 March into Sunday 14 March, which loses an hour
        val s = sc(zone = ny, start = min(22), end = min(8))
        assertTrue(ScheduleRule.isLocked(s, ms(ny, 2027, 3, 14, 7, 59)))
        assertFalse(ScheduleRule.isLocked(s, ms(ny, 2027, 3, 14, 8, 0)))
        assertTrue(ScheduleRule.isLocked(s, ms(ny, 2027, 3, 13, 22, 0)))
        // the clock time 10 PM stays 10 PM after the change
        assertTrue(ScheduleRule.isLocked(s, ms(ny, 2027, 3, 14, 22, 0)))
        assertFalse(ScheduleRule.isLocked(s, ms(ny, 2027, 3, 14, 21, 59)))
        // a window that sits inside the skipped hour is empty that day: 2:30 to 3:30 -> both become 3:30
        val gap = sc(zone = ny, start = min(2, 30), end = min(3, 30))
        assertFalse(ScheduleRule.isLocked(gap, ms(ny, 2027, 3, 14, 3, 0)))
        assertFalse(ScheduleRule.isLocked(gap, ms(ny, 2027, 3, 14, 3, 30)))
        assertFalse(ScheduleRule.isLocked(gap, ms(ny, 2027, 3, 14, 3, 45)))
        // the day before it works as usual
        assertTrue(ScheduleRule.isLocked(gap, ms(ny, 2027, 3, 13, 3, 0)))
        // nextChange never goes backwards over the change
        val now = ms(ny, 2027, 3, 14, 1, 0)
        assertTrue(ScheduleRule.nextChange(s, now) > now)
        assertNotNull(z)
    }

    @Test
    fun fallBackNewYork7November2027() {
        val z = ZoneId.of(ny)
        // 1:30 to 2:30 on the day 1 AM happens twice: starts at the first 1:30 (EDT), ends at 2:30 (EST)
        val s = sc(zone = ny, start = min(1, 30), end = min(2, 30))
        val firstOneThirty = ZonedDateTime.of(LocalDateTime.of(2027, 11, 7, 1, 30), z).withEarlierOffsetAtOverlap().toInstant().toEpochMilli()
        val laterOneFortyFive = ZonedDateTime.of(LocalDateTime.of(2027, 11, 7, 1, 45), z).withLaterOffsetAtOverlap().toInstant().toEpochMilli()
        assertTrue(ScheduleRule.isLocked(s, firstOneThirty))
        assertTrue(ScheduleRule.isLocked(s, laterOneFortyFive))
        assertTrue(ScheduleRule.isLocked(s, ms(ny, 2027, 11, 7, 2, 29)))
        assertFalse(ScheduleRule.isLocked(s, ms(ny, 2027, 11, 7, 2, 30)))
        assertFalse(ScheduleRule.isLocked(s, firstOneThirty - 60_000L))
        // overnight window across the long night
        val night = sc(zone = ny, start = min(22), end = min(8))
        assertTrue(ScheduleRule.isLocked(night, ms(ny, 2027, 11, 7, 7, 59)))
        assertFalse(ScheduleRule.isLocked(night, ms(ny, 2027, 11, 7, 8, 0)))
        assertTrue(ScheduleRule.isLocked(night, ms(ny, 2027, 11, 7, 22, 0)))
    }

    // ---- change day ----

    @Test
    fun canEditUsesTheSavedZone() {
        val s = sc(zone = kol, start = min(9), end = min(17), change = 7) // Sunday
        // Saturday 20:00 UTC = Sunday 01:30 in Kolkata
        assertTrue(ScheduleRule.canEdit(s, ms(utc, 2027, 1, 9, 20, 0)))
        // Sunday 19:00 UTC = Monday 00:30 in Kolkata
        assertFalse(ScheduleRule.canEdit(s, ms(utc, 2027, 1, 10, 19, 0)))
        // Saturday 18:00 UTC = Saturday 23:30 in Kolkata
        assertFalse(ScheduleRule.canEdit(s, ms(utc, 2027, 1, 9, 18, 0)))
        // all of Sunday local: 00:00 to 23:59
        assertTrue(ScheduleRule.canEdit(s, ms(kol, 2027, 1, 10, 0, 0)))
        assertTrue(ScheduleRule.canEdit(s, ms(kol, 2027, 1, 10, 23, 59)))
        assertFalse(ScheduleRule.canEdit(s, ms(kol, 2027, 1, 11, 0, 0)))
        assertFalse(ScheduleRule.canEdit(s, ms(kol, 2027, 1, 9, 23, 59)))
    }

    @Test
    fun daysUntilChangeDayAndLine() {
        val s = sc(start = min(9), end = min(17), change = 7)
        val wed = ms(utc, 2027, 1, 6, 12, 0) // Wednesday
        assertEquals(4, ScheduleRule.daysUntilChangeDay(s, wed))
        assertEquals(0, ScheduleRule.daysUntilChangeDay(s, ms(utc, 2027, 1, 10, 12, 0)))
        assertEquals("You can change or end this on Sunday (in 4 days)", ScheduleRule.changeLine(s, wed))
        assertEquals("You can change or end this today", ScheduleRule.changeLine(s, ms(utc, 2027, 1, 10, 12, 0)))
        assertEquals("You can change or end this on Sunday (tomorrow)", ScheduleRule.changeLine(s, ms(utc, 2027, 1, 9, 12, 0)))
        assertEquals("The clock is not verified yet.", ScheduleRule.changeLine(s, null))
    }

    @Test
    fun lockRulesEditAndExtend() {
        val s = sc(start = min(9), end = min(17), change = 7)
        val lock = Lock(LockType.SCHEDULE, lockedAt = 5L, schedule = s)
        val sunday = ms(utc, 2027, 1, 10, 12, 0)
        assertTrue(LockRules.canEditSchedule(lock, sunday))
        assertFalse(LockRules.canEditSchedule(lock, ms(utc, 2027, 1, 6, 12, 0)))
        assertFalse(LockRules.canEditSchedule(lock, null))
        assertFalse(LockRules.canEditSchedule(Lock(LockType.DATE, round = 9L), sunday))
        assertFalse(LockRules.canEditSchedule(Lock(LockType.SCHEDULE), sunday))
        val edited = LockRules.editSchedule(lock, s.copy(endMin = min(18)), sunday)
        assertEquals(min(18), edited.schedule!!.endMin)
        assertEquals(sunday, edited.schedule!!.changedAt)
        assertEquals(LockType.SCHEDULE, edited.type)
        // a schedule can never be extended, but can be made permanent (the schedule is dropped)
        assertFalse(LockRules.canExtend(lock, 99999L))
        assertTrue(LockRules.canMakePermanent(lock))
        val p = LockRules.makePermanent(lock)
        assertEquals(LockType.PERMANENT, p.type)
        assertNull(p.schedule)
        assertEquals("LOCK", LockRules.confirmWord(LockType.SCHEDULE))
    }

    // ---- text ----

    @Test
    fun texts() {
        assertEquals("Every day", ScheduleRule.daysText(127))
        assertEquals("Weekdays", ScheduleRule.daysText(31))
        assertEquals("Weekends", ScheduleRule.daysText(96))
        assertEquals("Mon, Wed, Fri", ScheduleRule.daysText(0b0010101))
        assertEquals("Sun", ScheduleRule.daysText(64))
        assertEquals("12:00 AM", ScheduleRule.clock(0))
        assertEquals("7:00 AM", ScheduleRule.clock(420))
        assertEquals("12:00 PM", ScheduleRule.clock(720))
        assertEquals("8:00 PM", ScheduleRule.clock(1200))
        assertEquals("11:59 PM", ScheduleRule.clock(1439))
        assertEquals("12:05 AM", ScheduleRule.clock(5))
        assertEquals("Every day, 7:00 AM to 8:00 PM", ScheduleRule.describe(sc(start = 420, end = 1200)))
        assertEquals("Sunday", ScheduleRule.dayName(7))
        assertEquals("Monday", ScheduleRule.dayName(1))
    }

    @Test
    fun hoursTextForTheLiveLine() {
        assertEquals("13 h", ScheduleRule.hoursText(780))
        assertEquals("1 h 30 min", ScheduleRule.hoursText(90))
        assertEquals("45 min", ScheduleRule.hoursText(45))
        assertEquals("11 h", ScheduleRule.hoursText(1440 - 780))
    }

    @Test
    fun rowLines() {
        val s = sc(start = min(7), end = min(20))
        assertEquals("Not verified yet, locked", ScheduleRule.rowLine(s, null))
        assertEquals("Locked until 8:00 PM", ScheduleRule.rowLine(s, ms(utc, 2027, 1, 5, 9, 0)))
        assertEquals("Free until tomorrow 7:00 AM", ScheduleRule.rowLine(s, ms(utc, 2027, 1, 5, 21, 0)))
        val night = sc(start = min(22), end = min(20))
        assertEquals("Free until 10:00 PM", ScheduleRule.rowLine(night, ms(utc, 2027, 1, 5, 21, 0)))
        val fri = sc(days = 1 shl 4, start = min(22), end = min(8))
        assertEquals("Free until Fri 10:00 PM", ScheduleRule.rowLine(fri, ms(utc, 2027, 1, 9, 9, 0)))
    }

    @Test
    fun summaryText() {
        val s = sc(start = 420, end = 1200, change = 7)
        assertEquals(
            "Instagram is locked every day, 7:00 AM to 8:00 PM. You can change it only on Sundays. Nothing is removed. The app is paused in locked hours.",
            ScheduleRule.summary("Instagram", s, isSite = false),
        )
        assertTrue(ScheduleRule.summary("reddit.com", s, isSite = true).endsWith("The site is blocked in browsers in locked hours."))
    }

    // ---- JSON ----

    @Test
    fun jsonRoundTripAndDamage() {
        val s = Schedule(kol, 127, 420, 1200, 7, 1_766_700_000_000L)
        val data = ItemData(lock = Lock(LockType.SCHEDULE, lockedAt = 9L, schedule = s))
        val back = ItemData.fromJson(data.toJson())
        assertEquals(LockType.SCHEDULE, back.lock!!.type)
        assertEquals(s, back.lock!!.schedule)
        assertEquals(0L, back.lock!!.round)
        // other locks have no schedule key
        assertNull(ItemData.fromJson(ItemData(lock = Lock(LockType.DATE, round = 5L)).toJson()).lock!!.schedule)
        // a damaged schedule decodes to something that fails problem() and so counts as locked
        val damaged = ItemData.fromJson("""{"lock":{"type":"SCHEDULE","schedule":{"zone":"UTC"}}}""")
        val ds = damaged.lock!!.schedule!!
        assertNotNull(ScheduleRule.problem(ds))
        assertTrue(ScheduleRule.isLocked(ds, 1_700_000_000_000L))
        // a schedule lock with no schedule object at all fails closed too
        val none = ItemData.fromJson("""{"lock":{"type":"SCHEDULE"}}""")
        assertNull(none.lock!!.schedule)
        assertTrue(ScheduleRule.isLocked(none.lock!!.schedule, 1_700_000_000_000L))
    }
}
