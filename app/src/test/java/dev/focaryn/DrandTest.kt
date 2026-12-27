package dev.focaryn

import dev.focaryn.net.DateHeaderTime
import dev.focaryn.net.Drand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrandTest {
    private val g = Drand.GENESIS_S * 1000L

    @Test
    fun roundMath() {
        assertEquals(0L, Drand.roundAt(g - 1))
        assertEquals(1L, Drand.roundAt(g))
        assertEquals(1L, Drand.roundAt(g + 2999))
        assertEquals(2L, Drand.roundAt(g + 3000))
        assertEquals(g, Drand.timeOf(1))
        assertEquals(g + 3000L, Drand.timeOf(2))
    }

    @Test
    fun timeAndRoundAreConsistent() {
        for (t in listOf(g + 1L, g + 123456789L, g + 99_999_999_999L)) {
            val r = Drand.roundAt(t)
            assertTrue(Drand.timeOf(r) <= t)
            assertTrue(t < Drand.timeOf(r + 1))
        }
    }

    @Test
    fun agreementNeedsTwoRelaysWithinTwoRounds() {
        assertNull(Drand.agree(emptyList()))
        assertNull(Drand.agree(listOf(100L)))
        assertNull(Drand.agree(listOf(100L, 200L)))
        assertEquals(100L, Drand.agree(listOf(100L, 101L)))
        assertEquals(100L, Drand.agree(listOf(100L, 102L, 500L)))
        assertNull(Drand.agree(listOf(100L, 103L)))
    }

    @Test
    fun aLoneFutureRelayCannotMoveTheClock() {
        // One lying relay far in the future is ignored; the honest pair wins.
        assertEquals(100L, Drand.agree(listOf(100L, 101L, 99_999_999L)))
    }

    @Test
    fun lowestAgreeingGroupWins() {
        assertEquals(100L, Drand.agree(listOf(5000L, 5001L, 100L, 101L)))
    }

    @Test
    fun parsesLatestAnswer() {
        assertEquals(1234567L, Drand.parseRound("{\"round\":1234567,\"signature\":\"ab\"}"))
        assertEquals(42L, Drand.parseRound("{ \"round\" : 42 }"))
        assertNull(Drand.parseRound("{\"error\":\"x\"}"))
    }

    @Test
    fun checksPinnedChainInfo() {
        val good = "{\"period\":3,\"genesis_time\":1692803367,\"hash\":\"" + Drand.CHAIN_HASH + "\"}"
        assertTrue(Drand.infoMatches(good))
        assertFalse(Drand.infoMatches(good.replace("1692803367", "1692803368")))
        assertFalse(Drand.infoMatches(good.replace("52db9ba7", "00000000")))
        assertFalse(Drand.infoMatches("{}"))
    }

    @Test
    fun dateHeadersNeedTwoThatAgree() {
        val now = 1_700_000_000_000L
        assertNull(DateHeaderTime.pick(listOf(now)))
        assertEquals(now + 1000L, DateHeaderTime.pick(listOf(now, now + 1000L, now + 2000L)))
        assertNull(DateHeaderTime.pick(listOf(now, now + 10_000_000L)))
    }
}
