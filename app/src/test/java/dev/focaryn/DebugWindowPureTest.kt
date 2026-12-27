package dev.focaryn

import dev.focaryn.data.DebugMode
import dev.focaryn.engine.DebugWindow
import dev.focaryn.engine.DebugWindow.CloseReason
import dev.focaryn.engine.DebugWindow.Phase
import dev.focaryn.engine.Strict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugWindowPureTest {
    private val min = 60_000L
    private val cfg = DebugWindow.Config(closeAfterMs = 5 * min, graceMs = 10_000L, windowsPerBoot = 1, openWithinMs = 30 * min)
    private val boot = 7

    private fun step(s: DebugWindow.State, on: Boolean, shizuku: Boolean, t: Long, c: DebugWindow.Config = cfg) =
        DebugWindow.step(s, c, on, shizuku, t, boot)

    @Test
    fun armsAtBootAndWaits() {
        val o = step(DebugWindow.State(), on = false, shizuku = false, t = 10_000L)
        assertEquals(Phase.ARMED, o.state.phase)
        assertNull(o.close)
        assertEquals(boot, o.state.boot)
    }

    @Test
    fun countdownClosesWhenShizukuNeverSeen() {
        var o = step(DebugWindow.State(), on = true, shizuku = false, t = 2 * min)
        assertEquals(Phase.OPEN, o.state.phase)
        assertNull(o.close)
        o = step(o.state, true, false, 2 * min + 4 * min + 59_000L)
        assertNull(o.close)
        o = step(o.state, true, false, 2 * min + 5 * min)
        assertEquals(CloseReason.COUNTDOWN, o.close)
    }

    @Test
    fun shizukuSeenClosesAfterTheGrace() {
        var o = step(DebugWindow.State(), true, false, 100_000L)
        o = step(o.state, true, true, 130_000L)
        assertEquals(130_000L, o.state.seenAtMs)
        assertNull(o.close)
        o = step(o.state, true, true, 139_999L)
        assertNull(o.close)
        o = step(o.state, true, true, 140_000L)
        assertEquals(CloseReason.SEEN_GRACE, o.close)
    }

    @Test
    fun countdownStillWinsIfItComesFirst() {
        val short = cfg.copy(closeAfterMs = 20_000L, graceMs = 60_000L)
        var o = step(DebugWindow.State(), true, false, 1_000L, short)
        o = step(o.state, true, true, 5_000L, short)
        o = step(o.state, true, true, 21_000L, short)
        assertEquals(CloseReason.COUNTDOWN, o.close)
    }

    @Test
    fun shizukuAlreadyRunningCountsAsSeenAtOnce() {
        val o = step(DebugWindow.State(), on = true, shizuku = true, t = 50_000L)
        assertEquals(50_000L, o.state.seenAtMs)
        val o2 = step(o.state, true, true, 60_000L)
        assertEquals(CloseReason.SEEN_GRACE, o2.close)
    }

    @Test
    fun userTurnsItOffAndNoWindowsAreLeft() {
        var o = step(DebugWindow.State(), true, false, 100_000L)
        o = step(o.state, false, false, 200_000L)
        assertEquals(Phase.CLOSED, o.state.phase)
        o = step(o.state, true, false, 300_000L)
        assertEquals(CloseReason.WINDOW_CLOSED, o.close)
    }

    @Test
    fun secondWindowWhenAllowed() {
        val two = cfg.copy(windowsPerBoot = 2)
        var o = step(DebugWindow.State(), true, false, 100_000L, two)
        o = step(o.state, false, false, 200_000L, two)
        assertEquals(Phase.ARMED, o.state.phase)
        assertEquals(200_000L, o.state.armedAtMs)
        o = step(o.state, true, false, 250_000L, two)
        assertEquals(Phase.OPEN, o.state.phase)
        assertEquals(2, o.state.windowsUsed)
        o = step(o.state, false, false, 300_000L, two)
        assertEquals(Phase.CLOSED, o.state.phase)
    }

    @Test
    fun timeToOpenRunsOut() {
        var o = step(DebugWindow.State(), false, false, 30 * min)
        assertEquals(Phase.ARMED, o.state.phase)
        o = step(o.state, false, false, 30 * min + 1)
        assertEquals(Phase.CLOSED, o.state.phase)
        o = step(o.state, true, false, 31 * min)
        assertEquals(CloseReason.WINDOW_CLOSED, o.close)
    }

    @Test
    fun noLimitMeansArmedForever() {
        val none = cfg.copy(openWithinMs = 0L)
        val o = step(DebugWindow.State(), false, false, 500 * min, none)
        assertEquals(Phase.ARMED, o.state.phase)
    }

    @Test
    fun rearmedWindowGetsItsOwnTimeToOpen() {
        val two = cfg.copy(windowsPerBoot = 2)
        var o = step(DebugWindow.State(), true, false, 25 * min, two)
        o = step(o.state, false, false, 29 * min, two)
        o = step(o.state, false, false, 45 * min, two) // 16 min after re-arm: still armed
        assertEquals(Phase.ARMED, o.state.phase)
        o = step(o.state, false, false, 29 * min + 30 * min + 1, two)
        assertEquals(Phase.CLOSED, o.state.phase)
    }

    @Test
    fun deadlineSurvivesAProcessRestart() {
        // The state was saved when the window opened; the app comes back 8 minutes later.
        val saved = DebugWindow.State(boot = boot, phase = Phase.OPEN, windowsUsed = 1, openedAtMs = 10 * min, seenAtMs = -1L)
        val o = step(saved, true, false, 18 * min)
        assertEquals(CloseReason.COUNTDOWN, o.close)
        assertEquals(3 * min, DebugWindow.lateByMs(o.state, cfg, CloseReason.COUNTDOWN, 18 * min))
    }

    @Test
    fun newBootResetsEverything() {
        val old = DebugWindow.State(boot = 6, phase = Phase.CLOSED, windowsUsed = 3)
        val o = step(old, false, false, 1_000L)
        assertEquals(Phase.ARMED, o.state.phase)
        assertEquals(0, o.state.windowsUsed)
    }

    @Test
    fun strictAfterTheFirstLock() {
        assertTrue(Strict.closeAfterMin(5, 20, locked = false))
        assertFalse(Strict.closeAfterMin(5, 20, locked = true))
        assertTrue(Strict.closeAfterMin(5, 2, locked = true))
        assertTrue(Strict.graceSec(10, 10, locked = true))
        assertFalse(Strict.graceSec(10, 30, locked = true))
        assertFalse(Strict.windows(1, 2, locked = true))
        assertTrue(Strict.windows(3, 1, locked = true))
        // no limit -> any limit is stricter, and no limit stays allowed
        assertTrue(Strict.openWithinMin(0, 60, locked = true))
        assertTrue(Strict.openWithinMin(0, 0, locked = true))
        assertFalse(Strict.openWithinMin(30, 0, locked = true))
        assertFalse(Strict.openWithinMin(30, 60, locked = true))
        assertTrue(Strict.openWithinMin(30, 10, locked = true))
        assertTrue(Strict.mode(DebugMode.OFF, DebugMode.ALWAYS, locked = true))
        assertFalse(Strict.mode(DebugMode.ALWAYS, DebugMode.WINDOW, locked = true))
        assertFalse(Strict.mode(DebugMode.WINDOW, DebugMode.OFF, locked = true))
        assertTrue(Strict.mode(DebugMode.ALWAYS, DebugMode.OFF, locked = false))
    }
}
