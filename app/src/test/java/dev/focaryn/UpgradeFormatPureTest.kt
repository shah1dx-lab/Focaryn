package dev.focaryn

import dev.focaryn.data.UpgradeRules
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.LockType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Protects updates. The strings below are rows exactly as version 2.2.0 stores them. Every later
 * version must still read them, so a person who updates keeps every lock and every item.
 * Never edit these strings to make a test pass: change the code so that they still decode.
 */
class UpgradeFormatPureTest {
    private val appPermanent =
        """{"app":{"packages":["com.example.app"],"prefixes":["com.example."],"names":["Example"],"signers":["ab12"],"learnKey":true},""" +
            """"lock":{"type":"PERMANENT","round":0,"ciphertext":"","verifier":"","passphrase":false,"lockedAt":1700000000000,"extended":0},""" +
            """"iconPkg":"com.example.app","logo":""}"""

    private val siteTime =
        """{"site":{"domains":["reddit.com","old.reddit.com"]},""" +
            """"lock":{"type":"DATE","round":5000000,"ciphertext":"","verifier":"","passphrase":false,"lockedAt":1700000000000,"extended":2},""" +
            """"iconPkg":"","logo":"reddit.com.png"}"""

    private val appPasswordLock =
        """{"app":{"packages":["a.b"],"prefixes":[],"names":[],"signers":[],"learnKey":false},""" +
            """"lock":{"type":"DRAND","round":6000000,"ciphertext":"-----BEGIN AGE ENCRYPTED FILE-----","verifier":"pbkdf2${'$'}200000${'$'}aa${'$'}bb","passphrase":true,"lockedAt":1700000000000,"extended":0},""" +
            """"iconPkg":"a.b","logo":""}"""

    private val siteSchedule =
        """{"site":{"domains":["youtube.com"]},""" +
            """"lock":{"type":"SCHEDULE","round":0,"ciphertext":"","verifier":"","passphrase":false,"lockedAt":0,"extended":0,""" +
            """"schedule":{"zone":"Asia/Kolkata","days":31,"start":1320,"end":480,"changeDay":7,"changedAt":1700000000000}},""" +
            """"iconPkg":"","logo":""}"""

    @Test
    fun permanentAppRowStillReads() {
        val d = ItemData.fromJson(appPermanent)
        assertEquals(listOf("com.example.app"), d.app!!.packages)
        assertEquals(listOf("com.example."), d.app!!.prefixes)
        assertEquals(listOf("Example"), d.app!!.names)
        assertEquals(listOf("ab12"), d.app!!.signers)
        assertTrue(d.app!!.learnKey)
        assertEquals(LockType.PERMANENT, d.lock!!.type)
        assertEquals(1700000000000L, d.lock!!.lockedAt)
        assertEquals("com.example.app", d.iconPkg)
    }

    @Test
    fun timeLockedSiteRowStillReads() {
        val d = ItemData.fromJson(siteTime)
        assertEquals(listOf("reddit.com", "old.reddit.com"), d.site!!.domains)
        assertEquals(LockType.DATE, d.lock!!.type)
        assertEquals(5000000L, d.lock!!.round)
        assertEquals(2, d.lock!!.extended)
        assertEquals("reddit.com.png", d.logo)
    }

    @Test
    fun passwordLockRowStillReads() {
        val d = ItemData.fromJson(appPasswordLock)
        assertEquals(LockType.DRAND, d.lock!!.type)
        assertTrue(d.lock!!.passphrase)
        assertEquals("pbkdf2\$200000\$aa\$bb", d.lock!!.verifier)
        assertTrue(d.lock!!.ciphertext.startsWith("-----BEGIN AGE"))
    }

    @Test
    fun scheduleRowStillReads() {
        val d = ItemData.fromJson(siteSchedule)
        val s = d.lock!!.schedule!!
        assertEquals(LockType.SCHEDULE, d.lock!!.type)
        assertEquals("Asia/Kolkata", s.zone)
        assertEquals(31, s.days)
        assertEquals(1320, s.startMin)
        assertEquals(480, s.endMin)
        assertEquals(7, s.changeDay)
    }

    @Test
    fun writingAndReadingAgainChangesNothing() {
        for (row in listOf(appPermanent, siteTime, appPasswordLock, siteSchedule)) {
            val once = ItemData.fromJson(row)
            assertEquals(once, ItemData.fromJson(once.toJson()))
        }
    }

    @Test
    fun fieldsAddedByALaterVersionAreIgnored() {
        val later = appPermanent.replaceFirst("{", """{"newFeature":{"x":1},""")
            .replace(""""extended":0}""", """"extended":0,"somethingNew":"y"}""")
        val d = ItemData.fromJson(later)
        assertEquals(listOf("com.example.app"), d.app!!.packages)
        assertEquals(LockType.PERMANENT, d.lock!!.type)
    }

    @Test
    fun fieldsMissingFromAnOldRowGetSafeDefaults() {
        val old = """{"app":{"packages":["a.b"]},"lock":{"type":"PERMANENT"}}"""
        val d = ItemData.fromJson(old)
        assertEquals(listOf("a.b"), d.app!!.packages)
        assertTrue(d.app!!.names.isEmpty())
        assertFalse(d.app!!.learnKey)
        assertEquals(LockType.PERMANENT, d.lock!!.type)
        assertEquals(0, d.lock!!.extended)
        assertNull(d.lock!!.schedule)
        assertEquals("", d.logo)
    }

    @Test
    fun aBrokenRowBlocksNothingAndDoesNotCrash() {
        val d = ItemData.fromJson("not json at all")
        assertNull(d.app)
        assertNull(d.site)
        assertNull(d.lock)
        assertNotNull(d)
    }

    // ---- UpgradeRules ----

    @Test
    fun kindOfStart() {
        assertEquals(UpgradeRules.Kind.FIRST_RUN, UpgradeRules.kind(0, 4))
        assertEquals(UpgradeRules.Kind.SAME, UpgradeRules.kind(4, 4))
        assertEquals(UpgradeRules.Kind.UPDATED, UpgradeRules.kind(4, 5))
        assertEquals(UpgradeRules.Kind.OLDER, UpgradeRules.kind(5, 4))
    }

    @Test
    fun onlyTheStepsInBetweenRun() {
        val steps = listOf(6, 4, 9)
        assertEquals(listOf(6, 9), UpgradeRules.due(4, 9, steps))
        assertEquals(listOf(4, 6), UpgradeRules.due(0, 7, steps))
        assertEquals(emptyList<Int>(), UpgradeRules.due(9, 9, steps))
        assertEquals(emptyList<Int>(), UpgradeRules.due(9, 5, steps))
    }
}
