package dev.focaryn

import dev.focaryn.lock.AppRule
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.Lock
import dev.focaryn.lock.LockRules
import dev.focaryn.lock.LockType
import dev.focaryn.lock.SiteRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockRulesTest {
    private val date = Lock(LockType.DATE, round = 1000L)
    private val perm = Lock(LockType.PERMANENT)

    @Test
    fun datesOnlyMoveLater() {
        assertTrue(LockRules.canExtend(date, 1001L))
        assertFalse(LockRules.canExtend(date, 1000L))
        assertFalse(LockRules.canExtend(date, 999L))
        assertFalse(LockRules.canExtend(perm, 5000L))
    }

    @Test
    fun passwordTimeLocksMoveLaterToo() {
        val d = Lock(LockType.DRAND, round = 1000L)
        assertTrue(LockRules.canExtend(d, 1001L))
        assertFalse(LockRules.canExtend(d, 1000L))
        assertTrue(LockRules.canMakePermanent(d))
    }

    @Test
    fun hoursAndMinutes() {
        val min = 60_000L
        assertEquals(5 * min, LockRules.hmToMs(0, 5))
        assertEquals(60 * min, LockRules.hmToMs(1, 0))
        assertEquals(90 * min, LockRules.hmToMs(1, 30))
        assertEquals(24 * 60 * min, LockRules.hmToMs(24, 0))
        assertEquals(23 * 60 * min + 59 * min, LockRules.hmToMs(23, 59))
        assertNull(LockRules.hmToMs(0, 4))
        assertNull(LockRules.hmToMs(0, 0))
        assertNull(LockRules.hmToMs(24, 1))
        assertNull(LockRules.hmToMs(25, 0))
        assertNull(LockRules.hmToMs(1, 60))
        assertNull(LockRules.hmToMs(-1, 30))
        assertNull(LockRules.hmToMs(1, -1))
        assertTrue(LockRules.validLength(LockRules.hmToMs(2, 15)!!))
    }

    @Test
    fun lockNamesAreTimeLock() {
        assertEquals("Time lock", LockType.DATE.label)
        assertEquals("Time lock + password", LockType.DRAND.label)
        assertEquals("Permanent", LockType.PERMANENT.label)
    }

    @Test
    fun permanentIsOneWay() {
        assertTrue(LockRules.canMakePermanent(date))
        assertFalse(LockRules.canMakePermanent(perm))
        val p = LockRules.makePermanent(date.copy(extended = 2))
        assertEquals(LockType.PERMANENT, p.type)
        assertEquals(2, p.extended)
    }

    @Test
    fun extendCountsAndKeepsType() {
        val e = LockRules.extend(date, 2000L)
        assertEquals(2000L, e.round)
        assertEquals(1, e.extended)
        assertEquals(LockType.DATE, e.type)
    }

    @Test
    fun dateLockEndsOnlyOnVerifiedClockAtOrAfterRound() {
        assertFalse(LockRules.dateDue(date, null))
        assertFalse(LockRules.dateDue(date, 999L))
        assertTrue(LockRules.dateDue(date, 1000L))
        assertTrue(LockRules.dateDue(date, 5000L))
        assertFalse(LockRules.dateDue(perm, 99999999L))
        assertFalse(LockRules.dateDue(Lock(LockType.DRAND, round = 1L), 99999999L))
    }

    @Test
    fun confirmWords() {
        assertTrue(LockRules.confirmOk(" lock ", LockType.DATE))
        assertTrue(LockRules.confirmOk("LOCK", LockType.DRAND))
        assertTrue(LockRules.confirmOk("permanent", LockType.PERMANENT))
        assertFalse(LockRules.confirmOk("LOCK", LockType.PERMANENT))
        assertFalse(LockRules.confirmOk("PERMANENT", LockType.DATE))
        assertFalse(LockRules.confirmOk("", LockType.DATE))
    }

    @Test
    fun lengthLimits() {
        assertFalse(LockRules.validLength(4 * 60 * 1000L))
        assertTrue(LockRules.validLength(5 * 60 * 1000L))
        assertTrue(LockRules.validLength(LockRules.MAX_MS))
        assertFalse(LockRules.validLength(LockRules.MAX_MS + 1))
    }

    @Test
    fun itemDataRoundTrip() {
        val d = ItemData(
            app = AppRule(listOf("org.torproject.torbrowser"), listOf("org.torproject."), listOf("Tor Browser"), listOf("abcd"), true),
            lock = Lock(LockType.DATE, 123456L, "", "", false, 99L, 2),
            iconPkg = "org.torproject.torbrowser",
            logo = "x.png",
        )
        val back = ItemData.fromJson(d.toJson())
        assertEquals(d, back)
        val s = ItemData(site = SiteRule(listOf("reddit.com")))
        assertEquals(s, ItemData.fromJson(s.toJson()))
    }

    @Test
    fun brokenJsonBlocksNothing() {
        val d = ItemData.fromJson("not json {{{")
        assertNull(d.app)
        assertNull(d.lock)
        assertNotNull(d)
        assertTrue(AppRule().isEmpty())
    }
}
