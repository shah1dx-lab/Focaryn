package dev.focaryn.engine

/**
 * The state machine of the Shizuku window. Pure Kotlin: no clock
 * and no Android here. The caller passes the time since boot ("elapsed", which the user cannot
 * set), so the logic is the same in a unit test and on the phone.
 *
 * Phases: ARMED (waiting for you to turn wireless debugging on), OPEN (it is on; the countdown
 * and the Shizuku watch run), CLOSED (no windows left or time ran out: any turn-on is switched
 * off again).
 */
object DebugWindow {
    enum class Phase { ARMED, OPEN, CLOSED }

    enum class CloseReason(val text: String) {
        SEEN_GRACE("Shizuku was seen and the wait is over"),
        COUNTDOWN("the countdown ended"),
        WINDOW_CLOSED("no window is open for this boot"),
    }

    /** All times are milliseconds. [openWithinMs] 0 means no limit. */
    data class Config(
        val closeAfterMs: Long,
        val graceMs: Long,
        val windowsPerBoot: Int,
        val openWithinMs: Long,
    )

    /** [seenAtMs] is -1 while Shizuku has not been seen in this window. */
    data class State(
        val boot: Int = -2,
        val phase: Phase = Phase.ARMED,
        val windowsUsed: Int = 0,
        /** Elapsed time at which the window started waiting to be opened (0 = the boot itself). */
        val armedAtMs: Long = 0L,
        val openedAtMs: Long = 0L,
        val seenAtMs: Long = -1L,
    )

    data class Out(val state: State, val close: CloseReason?, val notes: List<String>)

    fun step(prev: State, cfg: Config, wirelessOn: Boolean, shizukuAlive: Boolean, nowEl: Long, boot: Int): Out {
        var s = prev
        val notes = ArrayList<String>()
        if (s.boot != boot) {
            s = State(boot = boot)
        }

        if (s.phase == Phase.ARMED) {
            if (wirelessOn) {
                s = s.copy(phase = Phase.OPEN, windowsUsed = s.windowsUsed + 1, openedAtMs = nowEl, seenAtMs = -1L)
                notes.add("Wireless debugging was turned on: window " + s.windowsUsed + " of " + cfg.windowsPerBoot + " is open")
            } else if (cfg.openWithinMs > 0L && nowEl - s.armedAtMs > cfg.openWithinMs) {
                s = s.copy(phase = Phase.CLOSED)
                notes.add("The time to open wireless debugging ran out for this boot")
            }
        }

        if (s.phase == Phase.OPEN) {
            if (!wirelessOn) {
                s = if (s.windowsUsed < cfg.windowsPerBoot) {
                    s.copy(phase = Phase.ARMED, armedAtMs = nowEl, seenAtMs = -1L)
                } else {
                    s.copy(phase = Phase.CLOSED, seenAtMs = -1L)
                }
                notes.add(
                    if (s.phase == Phase.ARMED) "Wireless debugging is off: the window ended and is armed again"
                    else "Wireless debugging is off: no windows are left for this boot",
                )
                return Out(s, null, notes)
            }
            if (shizukuAlive && s.seenAtMs < 0L) {
                s = s.copy(seenAtMs = nowEl)
                notes.add("Shizuku seen in this window")
            }
            if (s.seenAtMs >= 0L && nowEl - s.seenAtMs >= cfg.graceMs) return Out(s, CloseReason.SEEN_GRACE, notes)
            if (nowEl - s.openedAtMs >= cfg.closeAfterMs) return Out(s, CloseReason.COUNTDOWN, notes)
            return Out(s, null, notes)
        }

        if (s.phase == Phase.CLOSED && wirelessOn) return Out(s, CloseReason.WINDOW_CLOSED, notes)
        return Out(s, null, notes)
    }

    /** How often the engine should look: fast while a window could open or is open. */
    fun pollMs(s: State): Long = when (s.phase) {
        Phase.ARMED, Phase.OPEN -> 2_000L
        Phase.CLOSED -> 10_000L
    }

    /** Milliseconds late a close is, given when it was due (for the "late close" log line). */
    fun lateByMs(s: State, cfg: Config, reason: CloseReason, nowEl: Long): Long {
        val due = when (reason) {
            CloseReason.SEEN_GRACE -> s.seenAtMs + cfg.graceMs
            CloseReason.COUNTDOWN -> s.openedAtMs + cfg.closeAfterMs
            CloseReason.WINDOW_CLOSED -> nowEl
        }
        return if (nowEl > due) nowEl - due else 0L
    }
}
