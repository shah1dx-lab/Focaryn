package dev.focaryn

import dev.focaryn.data.BrowserGuard
import dev.focaryn.data.SiteMethod
import dev.focaryn.engine.BlockPage
import dev.focaryn.engine.BlockRedirect
import dev.focaryn.engine.BrowserRow
import dev.focaryn.engine.BrowserTable
import dev.focaryn.engine.Cover
import dev.focaryn.engine.Domains
import dev.focaryn.engine.GuardPlan
import dev.focaryn.engine.Pac
import dev.focaryn.engine.Psl
import dev.focaryn.engine.SinkProtocol
import dev.focaryn.engine.SinkRoute
import dev.focaryn.engine.Strict
import dev.focaryn.resolve.SiteLines
import dev.focaryn.resolve.Wikidata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SitesPureTest {
    // ---- Domains.clean ----

    @Test
    fun cleanRemovesSchemePathPortAndWww() {
        assertEquals("reddit.com", Domains.clean("https://www.Reddit.com:443/r/x?y=1"))
        assertEquals("reddit.com", Domains.clean("  reddit.com  "))
        assertEquals("old.reddit.com", Domains.clean("http://user:pw@old.reddit.com/"))
        assertEquals("example.com", Domains.clean("example.com."))
        assertEquals("youtu.be", Domains.clean("youtu.be/abc"))
        assertEquals("www.com", Domains.clean("www.com"))
    }

    @Test
    fun cleanMakesPunycode() {
        assertEquals("xn--bcher-kva.de", Domains.clean("b\u00fccher.de"))
    }

    @Test
    fun cleanRejectsWhatIsNotAHost() {
        assertNull(Domains.clean("reddit"))
        assertNull(Domains.clean("192.168.1.1"))
        assertNull(Domains.clean("a b.com"))
        assertNull(Domains.clean("-bad.com"))
        assertNull(Domains.clean("https://[::1]/"))
        assertNull(Domains.clean(""))
        assertNull(Domains.clean("..."))
        assertNull(Domains.clean("a..com"))
    }

    @Test
    fun coversMeansSameOrSubdomain() {
        assertTrue(Domains.covers("reddit.com", "reddit.com"))
        assertTrue(Domains.covers("reddit.com", "old.reddit.com"))
        assertFalse(Domains.covers("reddit.com", "notreddit.com"))
        assertFalse(Domains.covers("old.reddit.com", "reddit.com"))
    }

    @Test
    fun tidyDedupesAndDropsCoveredSubdomains() {
        val t = Domains.tidy(listOf("Reddit.com", "old.reddit.com", "youtu.be", "reddit.com", "bad"))
        assertEquals(listOf("reddit.com", "youtu.be"), t)
    }

    // ---- Public Suffix List ----

    private val psl = Psl.parse(
        """
        // comment
        com
        uk
        co.uk
        *.ck
        !www.ck
        github.io
        """.trimIndent(),
    )

    @Test
    fun pslFindsTheWholeSite() {
        assertEquals("youtube.com", psl.registrable("m.youtube.com"))
        assertEquals("youtube.com", psl.registrable("youtube.com"))
        assertEquals("bbc.co.uk", psl.registrable("bbc.co.uk"))
        assertEquals("bbc.co.uk", psl.registrable("www.bbc.co.uk"))
        assertNull(psl.registrable("co.uk"))
        assertEquals("user.github.io", psl.registrable("a.user.github.io"))
        assertEquals("example.zzz", psl.registrable("a.example.zzz"))
    }

    @Test
    fun pslWildcardAndException() {
        assertNull(psl.registrable("foo.ck"))
        assertEquals("a.foo.ck", psl.registrable("a.foo.ck"))
        assertEquals("www.ck", psl.registrable("www.ck"))
        assertEquals("www.ck", psl.registrable("x.www.ck"))
    }

    @Test
    fun builtInListWorks() {
        val b = Psl.builtIn()
        assertEquals("b.co.uk", b.registrable("a.b.co.uk"))
        assertEquals("reddit.com", b.registrable("old.reddit.com"))
    }

    // ---- PAC ----

    @Test
    fun pacListsDomainsAndPort() {
        val t = Pac.build(listOf("a.com", "b.org"), 38017)
        assertTrue(t.contains("\"PROXY 127.0.0.1:38017\""))
        assertTrue(t.contains("\".a.com\":1"))
        assertTrue(t.contains("\".b.org\":1"))
        assertTrue(t.contains("function FindProxyForURL"))
        // A blocked host has no DIRECT fallback on its own line.
        assertFalse(t.contains("PROXY 127.0.0.1:38017; DIRECT"))
    }

    @Test
    fun pacWithNoDomainsStillParses() {
        val t = Pac.build(emptyList(), 38017)
        assertTrue(t.contains("var B = {};"))
    }

    @Test
    fun pacIsCappedAndStable() {
        val many = (1..6000).map { "site$it.com" }
        val t = Pac.build(many, 38017)
        assertTrue(t.contains("\".site5000.com\""))
        assertFalse(t.contains("\".site5001.com\""))
        assertEquals(t, Pac.build(many, 38017))
    }

    @Test
    fun pacVersionChangesWithText() {
        val a = Pac.version(Pac.build(listOf("a.com"), 38017))
        val b = Pac.version(Pac.build(listOf("a.com", "b.com"), 38017))
        val c = Pac.version(Pac.build(listOf("a.com"), 38018))
        assertNotEquals(a, b)
        assertNotEquals(a, c)
        assertEquals(a, Pac.version(Pac.build(listOf("a.com"), 38017)))
    }

    // ---- Block page ----

    @Test
    fun blockPageEscapes() {
        val h = BlockPage.html("<b>x</b>.com", "A \"quoted\" <i>title</i>", "Locked & strong")
        assertFalse(h.contains("<b>x</b>"))
        assertFalse(h.contains("<i>title</i>"))
        assertTrue(h.contains("&lt;b&gt;x&lt;/b&gt;.com"))
        assertTrue(h.contains("Locked &amp; strong"))
    }

    // ---- Sink requests ----

    @Test
    fun requestLine() {
        assertEquals("CONNECT" to "a.com:443", SinkProtocol.parseRequestLine("CONNECT a.com:443 HTTP/1.1"))
        assertEquals("GET" to "/ping", SinkProtocol.parseRequestLine("get /ping HTTP/1.1\r\n"))
        assertNull(SinkProtocol.parseRequestLine("garbage"))
    }

    @Test
    fun routes() {
        assertEquals(SinkRoute.Connect("a.com"), SinkProtocol.route("CONNECT", "A.com:443", null))
        assertEquals(SinkRoute.Http("sub.example.com"), SinkProtocol.route("GET", "http://Sub.Example.com:8080/x?y", null))
        assertEquals(SinkRoute.PacFile, SinkProtocol.route("GET", "/focaryn.pac?v=abc", "127.0.0.1:38017"))
        assertEquals(SinkRoute.Ping, SinkProtocol.route("GET", "/ping", null))
        assertEquals(SinkRoute.Other("foo.com"), SinkProtocol.route("GET", "/zzz", "Foo.com:38017"))
        assertEquals(SinkRoute.Other(""), SinkProtocol.route("GET", "/zzz", null))
    }

    // ---- Browser table and guard ----

    @Test
    fun browserTableParse() {
        val json = """{"browsers":[
            {"pkg":"com.android.chrome","key":"URLBlocklist","format":"array"},
            {"pkg":"com.microsoft.emmx","format":"json"},
            {"pkg":"com.brave.browser","key":"URLBlocklist"},
            {"pkg":"x.y.z","format":"weird"}]}"""
        val l = BrowserTable.parse(json)
        assertEquals(listOf("com.android.chrome", "com.microsoft.emmx", "com.brave.browser", "x.y.z"), l.map { it.pkg })
        assertEquals("json", l[1].format)
        assertEquals("URLBlocklist", l[1].key)
        assertEquals("array", l[3].format)
        assertTrue(BrowserTable.parse("not json").isEmpty())
    }

    @Test
    fun geckoFamilyCountsAsNotCoveredUntilTested() {
        assertTrue(BrowserTable.geckoFamily("org.mozilla.firefox"))
        assertTrue(BrowserTable.geckoFamily("org.torproject.torbrowser"))
        assertFalse(BrowserTable.geckoFamily("com.android.chrome"))
        assertEquals(Cover.NOT_COVERED, BrowserTable.effective(Cover.UNTESTED, "org.mozilla.fenix"))
        assertEquals(Cover.COVERED, BrowserTable.effective(Cover.COVERED, "org.mozilla.fenix"))
        assertEquals(Cover.UNTESTED, BrowserTable.effective(Cover.UNTESTED, "com.android.chrome"))
    }

    private val rows = listOf(
        BrowserRow("com.android.chrome", "Chrome", Cover.COVERED, canSuspend = false),
        BrowserRow("org.mozilla.firefox", "Firefox", Cover.UNTESTED, canSuspend = true),
        BrowserRow("com.oem.browser", "OEM", Cover.NOT_COVERED, canSuspend = false),
        BrowserRow("com.some.browser", "Some", Cover.UNTESTED, canSuspend = true),
    )

    @Test
    fun guardWarnAndSuspend() {
        val w = GuardPlan.decide(BrowserGuard.WARN, true, rows)
        assertEquals(listOf("org.mozilla.firefox", "com.oem.browser"), w.warn)
        assertTrue(w.suspend.isEmpty())
        val s = GuardPlan.decide(BrowserGuard.SUSPEND, true, rows)
        assertEquals(listOf("org.mozilla.firefox"), s.suspend)
        assertEquals(listOf("com.oem.browser"), s.warn)
    }

    @Test
    fun guardDoesNothingWhenOffOrNoSiteLock() {
        assertTrue(GuardPlan.decide(BrowserGuard.OFF, true, rows).let { it.warn.isEmpty() && it.suspend.isEmpty() })
        assertTrue(GuardPlan.decide(BrowserGuard.SUSPEND, false, rows).let { it.warn.isEmpty() && it.suspend.isEmpty() })
    }

    // ---- Stricter only ----

    @Test
    fun siteSettingsOnlyGetStricter() {
        assertTrue(Strict.siteMethod(SiteMethod.FULL, SiteMethod.OFF, locked = false))
        assertFalse(Strict.siteMethod(SiteMethod.FULL, SiteMethod.POLICY_ONLY, locked = true))
        assertFalse(Strict.siteMethod(SiteMethod.FULL, SiteMethod.OFF, locked = true))
        assertTrue(Strict.siteMethod(SiteMethod.POLICY_ONLY, SiteMethod.FULL, locked = true))
        assertTrue(Strict.siteMethod(SiteMethod.OFF, SiteMethod.OFF, locked = true))
        assertTrue(Strict.browserGuard(BrowserGuard.OFF, BrowserGuard.SUSPEND, locked = true))
        assertFalse(Strict.browserGuard(BrowserGuard.WARN, BrowserGuard.OFF, locked = true))
        assertFalse(Strict.browserGuard(BrowserGuard.SUSPEND, BrowserGuard.WARN, locked = true))
        assertTrue(Strict.browserGuard(BrowserGuard.SUSPEND, BrowserGuard.OFF, locked = false))
    }

    // ---- Wikidata parsers ----

    @Test
    fun wikidataSearchShape() {
        val body = """{"searchinfo":{"search":"reddit"},"search":[
            {"id":"Q1136","label":"Reddit","description":"social news website"},
            {"id":"bad","label":"x"},
            {"id":"Q2","label":"Other"}],"success":1}"""
        val l = Wikidata.parseSearch(body)!!
        assertEquals(listOf("Q1136", "Q2"), l.map { it.id })
        assertEquals("Reddit", l[0].label)
        assertEquals("social news website", l[0].description)
        assertEquals("", l[1].description)
        assertNull(Wikidata.parseSearch("{}"))
        assertNull(Wikidata.parseSearch("nope"))
    }

    @Test
    fun wikidataWebsiteShape() {
        val normal = """{"claims":{"P856":[{"mainsnak":{"datavalue":{"value":"https://www.reddit.com","type":"string"}},"rank":"normal"}]}}"""
        assertEquals("https://www.reddit.com", Wikidata.parseWebsite(normal))
        val preferred = """{"claims":{"P856":[
            {"mainsnak":{"datavalue":{"value":"https://old.example"}},"rank":"normal"},
            {"mainsnak":{"datavalue":{"value":"https://new.example"}},"rank":"preferred"}]}}"""
        assertEquals("https://new.example", Wikidata.parseWebsite(preferred))
        val ended = """{"claims":{"P856":[
            {"mainsnak":{"datavalue":{"value":"https://dead.example"}},"rank":"normal","qualifiers":{"P582":[{}]}},
            {"mainsnak":{"datavalue":{"value":"https://dep.example"}},"rank":"deprecated"},
            {"mainsnak":{"datavalue":{"value":"https://live.example"}},"rank":"normal"}]}}"""
        assertEquals("https://live.example", Wikidata.parseWebsite(ended))
        assertNull(Wikidata.parseWebsite("""{"claims":{}}"""))
        assertNull(Wikidata.parseWebsite("garbage"))
    }

    // ---- Preview lines ----

    @Test
    fun linesOfferTheWholeSite() {
        val l = SiteLines.forHost("old.reddit.com", psl, "Typed")
        assertEquals(listOf("reddit.com", "old.reddit.com"), l.map { it.domain })
        assertEquals(listOf(true, false), l.map { it.ticked })
        val one = SiteLines.forHost("reddit.com", psl, "Typed")
        assertEquals(1, one.size)
        assertTrue(one[0].ticked)
        val suffix = SiteLines.forHost("co.uk", psl, "Typed")
        assertEquals(listOf("co.uk"), suffix.map { it.domain })
    }

    @Test
    fun manualLineAndMerge() {
        val m = SiteLines.manual("https://www.YouTu.be/x")!!
        assertEquals("youtu.be", m.domain)
        assertNull(SiteLines.manual("not a site"))
        val merged = SiteLines.merge(SiteLines.forHost("youtube.com", psl, "Typed"), listOf(m), listOf(m))
        assertEquals(listOf("youtube.com", "youtu.be"), merged.map { it.domain })
    }

    // ---- Redirect of a blocked site ----

    @Test
    fun onlyPlainHttpIsRedirected() {
        assertTrue(BlockRedirect.applies(SinkRoute.Http("reddit.com")))
        assertFalse(BlockRedirect.applies(SinkRoute.Connect("reddit.com")))
        assertFalse(BlockRedirect.applies(SinkRoute.Other("127.0.0.1")))
        assertFalse(BlockRedirect.applies(SinkRoute.Http(Pac.TEST_HOST)))
    }

    @Test
    fun theRedirectReplyIsAPlainFound() {
        val r = BlockRedirect.reply()
        assertTrue(r.startsWith("HTTP/1.1 302 Found\r\n"))
        assertTrue(r.contains("\r\nLocation: https://www.oggy-oggy.com\r\n"))
        assertTrue(r.contains("\r\nContent-Length: 0\r\n"))
        assertTrue(r.contains("Cache-Control: no-store"))
        assertTrue(r.endsWith("\r\n\r\n"))
        // Nothing about the blocked site may travel in the reply.
        assertFalse(r.contains("reddit"))
    }
}
