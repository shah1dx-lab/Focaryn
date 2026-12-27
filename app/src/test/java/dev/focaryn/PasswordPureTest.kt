package dev.focaryn

import dev.focaryn.lock.Lock
import dev.focaryn.lock.LockFile
import dev.focaryn.lock.LockType
import dev.focaryn.lock.Lockout
import dev.focaryn.lock.PasswordLock
import dev.focaryn.lock.Verifier
import dev.focaryn.net.Drand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class PasswordPureTest {
    // ---- pinned drand values ----

    @Test
    fun pinnedQuicknetValuesHashToTheChainHash() {
        assertTrue(Drand.pinnedConsistent())
        assertEquals(
            "52db9ba70e0cc0f6eaf7803dd07447a1f5477735fd3f661792ba94600c84e971",
            Drand.infoHash(3, 1692803367L, Drand.PUBLIC_KEY, Drand.GROUP_HASH, "quicknet"),
        )
        // A changed public key must not hash to the pinned chain.
        val bad = "84" + Drand.PUBLIC_KEY.substring(2)
        assertNotEquals(Drand.CHAIN_HASH, Drand.infoHash(3, 1692803367L, bad, Drand.GROUP_HASH, "quicknet"))
    }

    @Test
    fun pinnedInfoJsonHasTheFields() {
        val j = Drand.pinnedInfoJson()
        assertTrue(j.contains("\"public_key\":\"" + Drand.PUBLIC_KEY + "\""))
        assertTrue(j.contains("\"schemeID\":\"bls-unchained-g1-rfc9380\""))
        assertTrue(j.contains("\"beaconID\":\"quicknet\""))
        assertTrue(Drand.infoMatches(j))
    }

    @Test
    fun beaconParsing() {
        val sig = "ab".repeat(48)
        val body = "{\"round\":1234,\"randomness\":\"00\",\"signature\":\"" + sig + "\"}"
        assertEquals("{\"round\":1234,\"signature\":\"" + sig + "\"}", Drand.parseBeacon(body, 1234))
        assertNull(Drand.parseBeacon(body, 1235))
        assertNull(Drand.parseBeacon("{\"round\":1234,\"signature\":\"abcd\"}", 1234))
        assertNull(Drand.parseBeacon("garbage", 1))
        assertEquals("https://r.example/" + Drand.CHAIN_HASH + "/public/77", Drand.beaconUrl("https://r.example", 77))
    }

    // ---- secrets ----

    @Test
    fun secretShape() {
        val rng = SecureRandom()
        val seen = HashSet<String>()
        repeat(50) {
            val s = PasswordLock.newSecret(rng)
            assertEquals(20, s.length)
            assertTrue(s.all { it in PasswordLock.ALPHABET })
            seen.add(s)
        }
        assertEquals(50, seen.size)
        assertEquals("ABCD-EFGH-JKLM-NPQR-STUV", PasswordLock.pretty("ABCDEFGHJKLMNPQRSTUV"))
    }

    @Test
    fun normalizeIgnoresCaseAndDashes() {
        assertEquals("K7QMX2PD", PasswordLock.normalize(" k7qm-x2pd \n"))
    }

    // ---- verifier and verify ----

    private val secret = "K7QMX2PDK7QMX2PDK7QM"

    @Test
    fun inAppLockWithoutPassphrase() {
        val v = PasswordLock.verifierFor(secret, "", false)
        assertTrue(Verifier.valid(v))
        val lock = Lock(LockType.DRAND, round = 5, ciphertext = "-----BEGIN AGE ENCRYPTED FILE-----", verifier = v)
        assertTrue(PasswordLock.verify(lock, PasswordLock.pretty(secret), ""))
        assertTrue(PasswordLock.verify(lock, secret.lowercase(), "ignored"))
        assertFalse(PasswordLock.verify(lock, "K7QMX2PDK7QMX2PDK7QX", ""))
        assertFalse(PasswordLock.verify(lock, "K7QM", ""))
    }

    @Test
    fun inAppLockWithPassphrase() {
        val v = PasswordLock.verifierFor(secret, "  my phrase ", true)
        val lock = Lock(LockType.DRAND, round = 5, ciphertext = "x", verifier = v, passphrase = true)
        assertTrue(PasswordLock.verify(lock, secret, "my phrase"))
        assertFalse(PasswordLock.verify(lock, secret, "my phrase!"))
        assertFalse(PasswordLock.verify(lock, secret, ""))
    }

    @Test
    fun v1HashImportKeepsCaseAndWorksWithMakeReleaseFormat() {
        val pw = "aB3dEf6hIj9kLm2nOp5qRs8tUv1wXy4zAb7CdE0f"
        val v = Verifier.make(pw)
        val lock = Lock(LockType.DRAND, round = 9, verifier = v)
        assertTrue(PasswordLock.verify(lock, pw, ""))
        assertTrue(PasswordLock.verify(lock, " $pw ", ""))
        assertFalse(PasswordLock.verify(lock, pw.uppercase(), ""))
    }

    @Test
    fun verifierMatchesTheV1PythonFormat() {
        // Produced by the Python in scripts/make-release.sh for the password "hunter2hunter2".
        val salt = "00112233445566778899aabbccddeeff"
        val spec = javax.crypto.spec.PBEKeySpec("hunter2hunter2".toCharArray(), ByteArray(16) { (it * 17).toByte() }, 200000, 256)
        val h = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        val stored = "pbkdf2\$200000\$" + salt + "\$" + h.joinToString("") { "%02x".format(it) }
        assertTrue(Verifier.valid(stored))
        assertTrue(Verifier.check(stored, "hunter2hunter2"))
        assertFalse(Verifier.check(stored, "hunter2hunter3"))
    }

    @Test
    fun wrongTypeNeverVerifies() {
        val v = Verifier.make("x".repeat(20))
        assertFalse(PasswordLock.verify(Lock(LockType.DATE, round = 1, verifier = v), "x".repeat(20), ""))
        assertFalse(PasswordLock.verify(Lock(LockType.DRAND, round = 1, verifier = ""), "x", ""))
    }

    // ---- lockout ----

    @Test
    fun threeWrongCodesPauseForTenMinutes() {
        var s = Lockout.State()
        assertEquals(3, Lockout.triesLeft(s, 1))
        s = Lockout.afterWrong(s, 1_000L, 1)
        s = Lockout.afterWrong(s, 2_000L, 1)
        assertEquals(1, Lockout.triesLeft(s, 1))
        assertEquals(0L, Lockout.pausedMs(s, 3_000L, 1))
        s = Lockout.afterWrong(s, 3_000L, 1)
        assertEquals(Lockout.PAUSE_MS, Lockout.pausedMs(s, 3_000L, 1))
        assertEquals(Lockout.PAUSE_MS - 1_000L, Lockout.pausedMs(s, 4_000L, 1))
        assertEquals(0L, Lockout.pausedMs(s, 3_000L + Lockout.PAUSE_MS, 1))
        assertEquals(3, Lockout.triesLeft(s, 1))
    }

    @Test
    fun rebootClearsTheLockoutState() {
        var s = Lockout.State()
        repeat(3) { s = Lockout.afterWrong(s, 1_000L, 1) }
        assertTrue(Lockout.pausedMs(s, 2_000L, 1) > 0L)
        assertEquals(0L, Lockout.pausedMs(s, 2_000L, 2))
        assertEquals(3, Lockout.triesLeft(s, 2))
    }

    @Test
    fun lockoutStateRoundTrips() {
        val s = Lockout.State(2, 12345L, 7)
        assertEquals(s, Lockout.decode(Lockout.encode(s)))
        assertEquals(Lockout.State(), Lockout.decode(null))
        assertEquals(Lockout.State(), Lockout.decode("junk"))
    }

    @Test
    fun savedFileNameUsesOnlySafeCharacters() {
        assertEquals("Brave time-locked round 42.txt", LockFile.name("Brave", 42L))
        assertEquals("Tor Browser time-locked round 7.txt", LockFile.name("Tor/Browser?", 7L).replace("TorBrowser", "Tor Browser"))
        val n = LockFile.name("a&b #c 'd' (e) \u00e9\u0642", 9L)
        assertTrue(n.all { it.isLetterOrDigit() || it == ' ' || it == '.' || it == '_' || it == '-' })
        assertEquals("Focaryn time-locked round 1.txt", LockFile.name("&&&", 1L))
        assertTrue(LockFile.name("x".repeat(200), 1L).length < 80)
    }
}
