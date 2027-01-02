package dev.focaryn

import dev.focaryn.data.BrowserGuard
import dev.focaryn.engine.BrowserRow
import dev.focaryn.engine.Cover
import dev.focaryn.engine.GuardPlan
import dev.focaryn.watch.PayRules
import dev.focaryn.watch.ServiceList
import dev.focaryn.watch.BarId
import dev.focaryn.watch.BarText
import dev.focaryn.watch.WatchRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The decisions of Browser watch: what counts as an address, which node is the bar, who is left alone. */
class WatchPureTest {
    @Test
    fun anAddressGivesItsHost() {
        assertEquals("reddit.com", BarText.host("reddit.com"))
        assertEquals("reddit.com", BarText.host("https://reddit.com/r/all?x=1"))
        assertEquals("old.reddit.com", BarText.host("old.reddit.com/r/all"))
        assertEquals("reddit.com", BarText.host("\u200ereddit.com\u200f"))
        assertEquals("reddit.com", BarText.host("Address: reddit.com"))
        assertEquals("reddit.com", BarText.host("view-source:https://reddit.com"))
    }

    @Test
    fun wordsAfterTheAddressForScreenReadersAreAllowed() {
        assertEquals("reddit.com", BarText.host("reddit.com. Connection is secure"))
        assertEquals("reddit.com", BarText.host("reddit.com, secure"))
        assertEquals("reddit.com", BarText.host("reddit.com Not secure"))
    }

    @Test
    fun searchWordsAreNotAnAddress() {
        assertNull(BarText.host("reddit.com alternatives"))
        assertNull(BarText.host("how to stop using reddit"))
        assertNull(BarText.host("Search or type web address"))
        assertNull(BarText.host(""))
        assertNull(BarText.host(null))
    }

    @Test
    fun barNamesOfKnownBrowsers() {
        assertEquals(BarId.KNOWN, WatchRules.idKind("com.android.chrome:id/url_bar"))
        assertEquals(BarId.KNOWN, WatchRules.idKind("org.mozilla.firefox:id/mozac_browser_toolbar_url_view"))
        assertEquals(BarId.KNOWN, WatchRules.idKind("ADDRESSBAR_URL_BOX"))
        assertEquals(BarId.EDITOR, WatchRules.idKind("ADDRESSBAR_SEARCH_BOX"))
        assertEquals(BarId.EDITOR, WatchRules.idKind("org.mozilla.firefox:id/mozac_browser_toolbar_edit_url_view"))
    }

    @Test
    fun otherBrowsersAreGuessedByName() {
        assertEquals(BarId.GUESS, WatchRules.idKind("com.other.browser:id/address_bar"))
        assertEquals(BarId.GUESS, WatchRules.idKind("com.other.browser:id/urlText"))
        assertEquals(BarId.NONE, WatchRules.idKind("com.other.browser:id/history_url_text"))
        assertEquals(BarId.NONE, WatchRules.idKind("com.other.browser:id/suggestion_url"))
        assertEquals(BarId.NONE, WatchRules.idKind("com.other.browser:id/toolbar"))
        assertEquals(BarId.NONE, WatchRules.idKind(null))
    }

    @Test
    fun theWebPageIsNeverRead() {
        assertTrue(WatchRules.isWebContent("android.webkit.WebView"))
        assertTrue(WatchRules.isWebContent("org.mozilla.geckoview.GeckoView"))
        assertFalse(WatchRules.isWebContent("android.widget.EditText"))
        assertFalse(WatchRules.isWebContent(null))
    }

    @Test
    fun onlyBrowsersThatBlockByThemselvesAreLeftAlone() {
        val none = emptyList<String>()
        assertTrue(WatchRules.leftAlone("com.android.chrome", listOf("com.android.chrome"), none, false))
        // A Chromium fork with the same block list written is still watched: it may ignore the list.
        assertFalse(WatchRules.leftAlone("com.some.fork", listOf("com.some.fork"), none, false))
        assertTrue(WatchRules.leftAlone("com.some.fork", none, listOf("com.some.fork"), true))
        assertFalse(WatchRules.leftAlone("com.some.fork", none, listOf("com.some.fork"), false))
        assertFalse(WatchRules.leftAlone("org.mozilla.firefox", none, none, true))
    }

    @Test
    fun ourServiceIsAddedAndRemovedWithoutTouchingOthers() {
        val pkg = "dev.focaryn"
        val cls = "dev.focaryn.watch.WatchService"
        val other = "com.other/com.other.Reader"
        val on = WatchRules.withService(other, pkg, cls)
        assertEquals("$other:$pkg/$cls", on)
        assertTrue(WatchRules.hasService(on, pkg, cls))
        assertTrue(WatchRules.hasService("$pkg/.watch.WatchService", pkg, cls))
        assertEquals(other, WatchRules.withoutService(on, pkg, cls))
        assertEquals("$pkg/$cls", WatchRules.withService(null, pkg, cls))
        assertEquals("$pkg/$cls", WatchRules.withService("$pkg/.watch.WatchService", pkg, cls))
        assertFalse(WatchRules.hasService(other, pkg, cls))
        assertFalse(WatchRules.hasService("", pkg, cls))
    }

    @Test
    fun noBrowserIsStoppedWhileWatchRuns() {
        val rows = listOf(BrowserRow("org.mozilla.firefox", "Firefox", Cover.UNTESTED, true))
        assertEquals(listOf("org.mozilla.firefox"), GuardPlan.decide(BrowserGuard.SUSPEND, true, rows).suspend)
        val watching = GuardPlan.decide(BrowserGuard.SUSPEND, true, rows, watching = true)
        assertTrue(watching.suspend.isEmpty())
        assertTrue(watching.warn.isEmpty())
    }

    @Test
    fun paymentPauseKeepsOtherServicesAndEndsAfterAMinuteAway() {
        val list = "a/x:dev.focaryn/w:tb/y"
        val off = ServiceList.without(list, setOf("a/x", "dev.focaryn/w"))
        assertEquals("tb/y", off)
        assertEquals("tb/y:a/x:dev.focaryn/w", ServiceList.plus(off, linkedSetOf("a/x", "dev.focaryn/w")))
        assertEquals("", ServiceList.without("a/x", setOf("a/x")))
        assertEquals(true, PayRules.inUse(null, "pay", true))
        assertEquals(false, PayRules.inUse("home", "pay", true))
        assertEquals(false, PayRules.inUse("pay", "pay", false))
        assertEquals(false, PayRules.isOver(59_000L))
        assertEquals(true, PayRules.isOver(60_000L))
    }
}
