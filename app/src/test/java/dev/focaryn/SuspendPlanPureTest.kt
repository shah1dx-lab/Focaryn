package dev.focaryn

import dev.focaryn.engine.SuspendPlan
import org.junit.Assert.assertEquals
import org.junit.Test

class SuspendPlanPureTest {
    private fun s(vararg x: String) = x.toSet()

    @Test
    fun sleepKeepsItsAppsPausedAndOpensOnlyWhatNobodyWants() {
        val on = SuspendPlan.decide(emptySet(), s("a1"), emptySet(), s("a1"), s("yt", "a1")) { false }
        assertEquals(s("a1", "yt"), on.target)
        val off = SuspendPlan.decide(emptySet(), s("a1"), emptySet(), s("a1", "yt")) { true }
        assertEquals(s("yt"), off.toOpen)
    }

    @Test
    fun pausesWhatIsWantedAndNotYetPaused() {
        val p = SuspendPlan.decide(s("b1"), s("a1", "a2"), emptySet(), emptySet()) { it == "a2" }
        assertEquals(s("b1", "a1", "a2"), p.target)
        assertEquals(s("b1", "a1"), p.toPause)
        assertEquals(emptySet<String>(), p.toOpen)
    }

    @Test
    fun opensOnlyWhatNobodyWantsAnyMore() {
        val p = SuspendPlan.decide(emptySet(), s("a1"), emptySet(), s("a1", "a2", "b1")) { true }
        assertEquals(s("a2", "b1"), p.toOpen)
        assertEquals(emptySet<String>(), p.toPause)
    }

    @Test
    fun skipGuardFreesBrowserButNeverAScheduledPackage() {
        // guard wants chrome and brave, the coverage test skips both, a schedule wants brave
        val p = SuspendPlan.decide(s("chrome", "brave"), s("brave"), s("chrome", "brave"), s("chrome", "brave")) { true }
        assertEquals(s("brave"), p.target)
        assertEquals(s("chrome"), p.toOpen)
    }

    @Test
    fun bothWishesEmptyOpensEverythingOfOurs() {
        val p = SuspendPlan.decide(emptySet(), emptySet(), emptySet(), s("x", "y")) { true }
        assertEquals(s("x", "y"), p.toOpen)
        assertEquals(emptySet<String>(), p.target)
    }

    @Test
    fun rePausesWhenSomeoneUnpausedIt() {
        val p = SuspendPlan.decide(emptySet(), s("a1"), emptySet(), s("a1")) { false }
        assertEquals(s("a1"), p.toPause)
        assertEquals(emptySet<String>(), p.toOpen)
    }

    @Test
    fun nextMineDropsFailedAndOpened() {
        val p = SuspendPlan.decide(emptySet(), s("a1", "a2"), emptySet(), s("old")) { false }
        assertEquals(s("a1"), SuspendPlan.nextMine(s("old"), p, s("a2")))
        assertEquals(s("a1", "a2"), SuspendPlan.nextMine(s("old"), p, emptySet()))
    }
}
