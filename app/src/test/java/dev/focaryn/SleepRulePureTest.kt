package dev.focaryn

import dev.focaryn.sleep.AlarmPick
import dev.focaryn.sleep.NightState
import dev.focaryn.sleep.Phase
import dev.focaryn.sleep.SleepRule
import dev.focaryn.sleep.SleepRules
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepRulePureTest {
    private val zone = "Asia/Kolkata"

    /** 2027-01-04 is a Monday. */
    private fun at(day: Int, h: Int, m: Int): Long =
        ZonedDateTime.of(2027, 1, day, h, m, 0, 0, ZoneId.of(zone)).toInstant().toEpochMilli()

    private val rule = SleepRule(zone, 127, 23 * 60, 6 * 60, 3, 7)

    @Test
    fun nightGoesOverMidnight() {
        assertNull(SleepRules.activeNight(rule, at(4, 22, 59)))
        assertNotNull(SleepRules.activeNight(rule, at(4, 23, 0)))
        assertEquals(at(4, 23, 0), SleepRules.activeNight(rule, at(5, 3, 0))!!.id)
        assertNull(SleepRules.activeNight(rule, at(5, 6, 0)))
    }

    @Test
    fun phases() {
        assertEquals(Phase.WAITING, SleepRules.phase(rule, at(4, 22, 29)))
        assertEquals(Phase.WARNING, SleepRules.phase(rule, at(4, 22, 30)))
        assertEquals(Phase.REMINDER, SleepRules.phase(rule, at(4, 22, 45)))
        assertEquals(Phase.NIGHT, SleepRules.phase(rule, at(4, 23, 0)))
    }

    @Test
    fun onlyTickedNights() {
        val mondayOnly = rule.copy(nights = 1)
        assertNotNull(SleepRules.activeNight(mondayOnly, at(5, 1, 0)))
        assertNull(SleepRules.activeNight(mondayOnly, at(5, 23, 30)))
    }

    @Test
    fun editOnlyOnChangeDayOutsideTheNight() {
        assertTrue(SleepRules.canEdit(rule, at(10, 12, 0)))
        assertFalse(SleepRules.canEdit(rule, at(9, 12, 0)))
        assertFalse(SleepRules.canEdit(rule, at(10, 5, 0)))
        assertFalse(SleepRules.canEdit(rule, at(10, 22, 30)))
    }

    @Test
    fun limits() {
        assertNotNull(SleepRules.problem(rule.copy(startMin = 0, endMin = 12 * 60 + 1)))
        assertNull(SleepRules.problem(rule.copy(startMin = 0, endMin = 12 * 60)))
        assertNotNull(SleepRules.problem(rule.copy(tries = 6)))
        assertNotNull(SleepRules.problem(rule.copy(nights = 0)))
        assertNull(SleepRules.activeNight(rule.copy(zone = "Nowhere/X"), at(4, 23, 30)))
    }

    @Test
    fun triesRunOutAndResetNextNight() {
        var s = SleepRules.forNight(NightState(), 1L)
        var now = 1_000_000L
        repeat(3) {
            s = SleepRules.useTry(3, s, now)!!
            assertTrue(SleepRules.isOpen(s, now))
            assertNull(SleepRules.useTry(3, s, now))
            now += SleepRules.TRY_MS
            assertFalse(SleepRules.isOpen(s, now))
        }
        assertNull(SleepRules.useTry(3, s, now))
        assertEquals(3, SleepRules.triesLeft(3, SleepRules.forNight(s, 2L)))
    }

    @Test
    fun clockMovedBackDoesNotKeepThePhoneOpen() {
        val s = SleepRules.useTry(3, NightState(1L), 10_000_000L)!!
        assertFalse(SleepRules.isOpen(s, 1_000_000L))
    }

    @Test
    fun extraMinutesOnlyAtTheStart() {
        val n = SleepRules.activeNight(rule, at(4, 23, 1))!!
        val s = NightState(n.id)
        val bootedBefore = at(4, 8, 0)
        assertTrue(SleepRules.canExtra(n, s, at(4, 23, 4), bootedBefore))
        assertFalse(SleepRules.canExtra(n, s, at(4, 23, 5), bootedBefore))
        assertFalse(SleepRules.canExtra(n, s, at(4, 23, 2), at(4, 23, 1)))
        assertFalse(SleepRules.canExtra(n, SleepRules.useExtra(s, at(4, 23, 1)), at(4, 23, 7), bootedBefore))
    }

    @Test
    fun nextMoments() {
        assertEquals(at(4, 22, 30), SleepRules.nextMoment(rule, NightState(), at(4, 12, 0)))
        assertEquals(at(5, 6, 0), SleepRules.nextMoment(rule, NightState(), at(4, 23, 30)))
    }

    @Test
    fun alarmListOffersClocksNotBrowsersOrVideoApps() {
        fun offer(name: String, intent: Boolean = false, exact: Boolean = false, full: Boolean = false,
            browser: Boolean = false, media: Boolean = false) =
            AlarmPick.offer(name, intent, false, exact, full, browser, media)
        assertTrue(offer("com.superalarm Super alarm", exact = true))
        assertTrue(offer("com.alarmy x", exact = true, full = true))
        assertTrue(offer("any.app", intent = true))
        assertFalse(offer("com.brave.browser", intent = true, browser = true))
        assertFalse(offer("com.video.player", exact = true, full = true, media = true))
        assertFalse(offer("com.calendar", exact = true))
        assertFalse(offer("com.sleepsounds"))
    }
}
