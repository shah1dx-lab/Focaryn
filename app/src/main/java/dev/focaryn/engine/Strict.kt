package dev.focaryn.engine

import dev.focaryn.data.BrowserGuard
import dev.focaryn.data.DebugMode
import dev.focaryn.data.SiteMethod

/**
 * "Before the first item is locked you can change all of these. After that they can only get
 * stricter." Each function says whether [new] may replace [old]. Pure, so it is unit tested.
 */
object Strict {
    fun mode(old: DebugMode, new: DebugMode, locked: Boolean): Boolean =
        !locked || new.ordinal >= old.ordinal

    /** Minutes. Shorter is stricter. */
    fun closeAfterMin(old: Int, new: Int, locked: Boolean): Boolean = !locked || new <= old

    /** Seconds. Shorter is stricter. */
    fun graceSec(old: Int, new: Int, locked: Boolean): Boolean = !locked || new <= old

    /** Windows per boot. Fewer is stricter. */
    fun windows(old: Int, new: Int, locked: Boolean): Boolean = !locked || new <= old

    /** Minutes after boot, 0 = no limit. A limit is stricter than none; a smaller limit is stricter. */
    fun openWithinMin(old: Int, new: Int, locked: Boolean): Boolean {
        if (!locked) return true
        if (old == 0) return true
        return new != 0 && new <= old
    }

    private fun strength(m: SiteMethod): Int = when (m) {
        SiteMethod.FULL -> 2
        SiteMethod.POLICY_ONLY -> 1
        SiteMethod.OFF -> 0
    }

    /** [locked] means a SITE item is locked. Once one is, the site method can only get stricter. */
    fun siteMethod(old: SiteMethod, new: SiteMethod, locked: Boolean): Boolean =
        !locked || strength(new) >= strength(old)

    /** Off, then Warn, then Suspend. Once a site item is locked it can only go up. */
    fun browserGuard(old: BrowserGuard, new: BrowserGuard, locked: Boolean): Boolean =
        !locked || new.ordinal >= old.ordinal
}
