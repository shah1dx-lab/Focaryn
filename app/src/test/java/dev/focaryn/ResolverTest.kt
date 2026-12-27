package dev.focaryn

import dev.focaryn.data.Item
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.engine.Mirror
import dev.focaryn.resolve.Line
import dev.focaryn.resolve.LineKind
import dev.focaryn.resolve.OnlineSources
import dev.focaryn.resolve.RuleBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolverTest {
    @Test
    fun familyRules() {
        assertEquals("org.torproject.", RuleBuilder.familyPrefix("org.torproject.torbrowser"))
        assertNull(RuleBuilder.familyPrefix("com.foo"))
        assertNull(RuleBuilder.familyPrefix("com.google.android.apps.maps"))
        assertEquals(
            "org.torproject.",
            RuleBuilder.sharedFamily(listOf("org.torproject.torbrowser", "org.torproject.torbrowser_alpha", "info.guardianproject.orbot")),
        )
        assertNull(RuleBuilder.sharedFamily(listOf("org.torproject.torbrowser", "info.guardianproject.orbot")))
    }

    @Test
    fun shortWords() {
        assertTrue(RuleBuilder.isShortWord("tor"))
        assertTrue(RuleBuilder.isShortWord("vpn"))
        assertFalse(RuleBuilder.isShortWord("orbot"))
        assertFalse(RuleBuilder.isShortWord("tor browser"))
        assertFalse(RuleBuilder.isShortWord(""))
    }

    @Test
    fun exactTyped() {
        assertEquals(listOf("org.torproject.torbrowser"), RuleBuilder.exact(" org.torproject.torbrowser ").packages)
        assertEquals(listOf("Tor Browser"), RuleBuilder.exact("Tor Browser").names)
    }

    @Test
    fun dedupeNames() {
        assertEquals(listOf("Tor Browser", "Orbot"), RuleBuilder.dedupeNames(listOf("Tor Browser", "tor browser", " ", "ab", "Orbot")))
    }

    @Test
    fun ticksDecideTheRule() {
        val lines = listOf(
            Line("pkg:a.b.c", LineKind.PACKAGE, "a.b.c", "A", "", true, true, true),
            Line("pkg:d.e.f", LineKind.PACKAGE, "d.e.f", "D", "", true, true, false),
            Line("pkg:x.y.z", LineKind.PACKAGE, "x.y.z", "X", "", false, true, true),
            Line("pkg:prot.app", LineKind.PACKAGE, "prot.app", "P", "", true, false, true),
            Line("fam:a.b.", LineKind.FAMILY, "a.b.", "fam", "", false),
            Line("name:short", LineKind.NAME, "Short Name", "n", "", true),
            Line("sig:11", LineKind.SIGNER, "11", "s", "", true),
        )
        val r = RuleBuilder.toRule(lines, emptyMap())
        assertEquals(listOf("a.b.c", "d.e.f"), r.packages)
        assertTrue(r.prefixes.isEmpty())
        assertEquals(listOf("Short Name"), r.names)
        assertEquals(listOf("11"), r.signers)
        assertTrue(r.learnKey) // d.e.f is not installed yet

        val r2 = RuleBuilder.toRule(lines, mapOf("pkg:a.b.c" to false, "pkg:d.e.f" to false, "fam:a.b." to true, "name:short" to false, "sig:11" to false))
        assertEquals(listOf("a.b."), r2.prefixes)
        assertTrue(r2.packages.isEmpty())
        assertFalse(r2.learnKey)
        // A disabled (protected) line can never be ticked.
        val r3 = RuleBuilder.toRule(lines, mapOf("pkg:prot.app" to true))
        assertFalse(r3.packages.contains("prot.app"))
    }

    @Test
    fun titleIsTheAppNameWhenOneIsPicked() {
        val lines = listOf(Line("pkg:a.b.c", LineKind.PACKAGE, "a.b.c", "Tor Browser", "", true))
        assertEquals("Tor Browser", RuleBuilder.title("tor", lines, emptyMap()))
        assertEquals("Tor", RuleBuilder.title("tor", lines, mapOf("pkg:a.b.c" to false)))
    }

    @Test
    fun parsesFdroidAnswer() {
        val body = """{"apps":[{"name":"Tor Browser","url":"https://f-droid.org/en/packages/org.torproject.torbrowser/"},
            {"name":"Odd","packageName":"x.y.z"},{"name":"Bad","url":"https://f-droid.org/"}]}"""
        val r = OnlineSources.parseFdroid(body)
        assertNotNull(r)
        assertEquals(listOf("org.torproject.torbrowser", "x.y.z"), r!!.map { it.pkg })
        assertEquals("Tor Browser", r[0].name)
        assertNull(OnlineSources.parseFdroid("<html>"))
    }

    @Test
    fun parsesAptoideAnswer() {
        val body = """{"datalist":{"list":[{"name":"Orbot","package":"org.torproject.android"},{"name":"No id"}]}}"""
        val r = OnlineSources.parseAptoide(body)
        assertNotNull(r)
        assertEquals(listOf("org.torproject.android"), r!!.map { it.pkg })
        assertNull(OnlineSources.parseAptoide("{}"))
    }

    @Test
    fun mirrorRoundTrip() {
        val items = listOf(
            Item("1", ItemKind.APP, "Tor", ItemStatus.LOCKED, "{\"a\":1}", 5L),
            Item("2", ItemKind.SITE, "Reddit", ItemStatus.DRAFT, "{}", 6L),
        )
        assertEquals(items, Mirror.parse(Mirror.snapshotJson(items)))
        assertTrue(Mirror.parse("garbage").isEmpty())
    }
}
