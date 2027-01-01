package dev.focaryn

import dev.focaryn.engine.Matcher
import dev.focaryn.engine.Floor
import dev.focaryn.lock.AppRule
import dev.focaryn.data.ItemStatus
import dev.focaryn.lock.Fmt
import dev.focaryn.lock.Lock
import dev.focaryn.lock.LockType
import dev.focaryn.lock.TimeLine
import dev.focaryn.net.Drand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineLogicTest {
    @Test
    fun torDoesNotMatchTorrent() {
        assertNull(Matcher.labelHit("Torrent Downloader", listOf("tor")))
        assertNotNull(Matcher.labelHit("Tor", listOf("tor")))
        assertNotNull(Matcher.labelHit("Tor Browser", listOf("tor browser")))
        assertNotNull(Matcher.labelHit("Tor-Browser", listOf("tor browser")))
        assertNotNull(Matcher.labelHit("TorBrowser", listOf("tor browser")))
        assertNull(Matcher.labelHit("Stor Browser", listOf("tor browser")))
        assertNull(Matcher.labelHit("anything", listOf("   ")))
    }

    @Test
    fun ruleReasons() {
        val rule = AppRule(
            packages = listOf("com.example.exact"),
            prefixes = listOf("org.torproject."),
            names = listOf("Orbot"),
            signers = listOf("aa11"),
        )
        assertEquals("package com.example.exact", Matcher.reason(rule, "com.example.exact", "x", emptySet()))
        assertNotNull(Matcher.reason(rule, "org.torproject.torbrowser", "Anything", emptySet()))
        assertEquals("name \"Orbot\"", Matcher.reason(rule, "a.b.c", "Orbot: Tor for Android", emptySet()))
        assertEquals("signing key", Matcher.reason(rule, "a.b.c", "Other", setOf("aa11")))
        assertNull(Matcher.reason(rule, "a.b.c", "Other", setOf("bb22")))
        assertNull(Matcher.reason(AppRule(), "a.b.c", "Other", setOf("bb22")))
        assertTrue(Matcher.isIdReason("package org.x*"))
        assertFalse(Matcher.isIdReason("name \"x\""))
    }

    @Test
    fun phoneNeedsIt() {
        assertTrue(Floor.byId("android"))
        assertTrue(Floor.byId("com.android.settings"))
        assertTrue(Floor.byId("com.android.systemui"))
        assertTrue(Floor.byId("com.android.permissioncontroller"))
        assertTrue(Floor.byId("dev.focaryn"))
        assertTrue(Floor.byId("DEV.Focaryn"))
        // v2.1: nothing else is protected. Brave, Shizuku, Chrome and Google Play services can be locked.
        assertFalse(Floor.byId("com.brave.browser"))
        assertFalse(Floor.byId("moe.shizuku.privileged.api"))
        assertFalse(Floor.byId("com.android.chrome"))
        assertFalse(Floor.byId("com.google.android.gms"))
        assertFalse(Floor.byId("org.torproject.torbrowser"))
        assertFalse(Floor.byId("com.google.android.apps.maps"))
        // a near miss must not match the exact ids
        assertFalse(Floor.byId("com.android.settings.intelligence"))
        assertFalse(Floor.byId("android.hardware.foo"))
    }

    @Test
    fun warnOnlyForShizukuAndPlayServices() {
        assertNotNull(Floor.warnFor("moe.shizuku.privileged.api"))
        assertNotNull(Floor.warnFor("com.google.android.gms"))
        assertNotNull(Floor.warnFor("com.google.android.gsf"))
        assertNull(Floor.warnFor("com.brave.browser"))
        assertNull(Floor.warnFor("org.torproject.torbrowser"))
        assertTrue(Floor.warnFor("moe.shizuku.privileged.api")!!.contains("wireless debugging"))
    }

    @Test
    fun spans() {
        assertEquals("less than 1m", Fmt.span(-5))
        assertEquals("less than 1m", Fmt.span(59_000))
        assertEquals("12m", Fmt.span(12 * 60_000L))
        assertEquals("3h 20m", Fmt.span((3 * 3600 + 20 * 60) * 1000L))
        assertEquals("about 4 years", Fmt.longSpan(1458L * 86_400_000L))
        assertEquals("4d 1h", Fmt.longSpan((4 * 86400 + 3600) * 1000L))
        assertEquals("4d 1h", Fmt.span((4 * 86400 + 3600 + 59) * 1000L))
    }

    @Test
    fun timeLines() {
        val end = Drand.timeOf(1000L)
        val lock = Lock(LockType.DATE, round = 1000L)
        assertEquals("Draft, not locked yet", TimeLine.text(null, ItemStatus.DRAFT, null, 0L))
        assertEquals("Released", TimeLine.text(lock, ItemStatus.RELEASED, null, 0L))
        assertEquals("Permanent, no way out", TimeLine.text(Lock(LockType.PERMANENT), ItemStatus.LOCKED, null, 0L))
        assertEquals("Opens in 1h 0m", TimeLine.text(lock, ItemStatus.LOCKED, end - 3_600_000L, 0L))
        assertEquals("Ending now", TimeLine.text(lock, ItemStatus.LOCKED, end + 1L, 0L))
        assertEquals("Not verified yet, ~2h 0m", TimeLine.text(lock, ItemStatus.LOCKED, null, end - 7_200_000L))
        assertEquals("Not verified yet, soon", TimeLine.text(lock, ItemStatus.LOCKED, null, end + 5L))
        assertEquals("", TimeLine.endsText(Lock(LockType.PERMANENT)))
        assertTrue(TimeLine.endsText(lock).startsWith("Ends "))
    }
}
