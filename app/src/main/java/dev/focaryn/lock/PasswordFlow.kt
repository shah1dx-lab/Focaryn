package dev.focaryn.lock

import android.content.Context
import android.os.SystemClock
import dev.focaryn.data.Db
import dev.focaryn.net.Drand
import dev.focaryn.net.Http
import dev.focaryn.net.TrustedClock

/** The phone-side steps of a drand password lock: make it, reveal the code, check the code. */
object PasswordFlow {
    data class Made(val lock: Lock?, val error: String)

    /**
     * Makes a new in-app password lock for [round]. The secret is created here, time-locked, and
     * never shown: only the verifier (and the armored ciphertext) are kept.
     * [extended] is the old lock's count when this replaces one.
     */
    fun create(ctx: Context, round: Long, usePassphrase: Boolean, passphrase: String, lockedAt: Long, extended: Int): Made {
        if (!TlockBridge.available(ctx)) return Made(null, TlockBridge.reason.ifEmpty { "The password lock is not available." })
        val secret = PasswordLock.newSecret()
        val enc = TlockBridge.encrypt(ctx, round, secret)
        val armored = enc.getOrNull()
        if (armored == null || !armored.startsWith("-----BEGIN AGE ENCRYPTED FILE-----")) {
            return Made(null, "Time-locking failed: " + (enc.exceptionOrNull()?.message ?: "no answer"))
        }
        val verifier = PasswordLock.verifierFor(secret, passphrase, usePassphrase)
        return Made(
            Lock(
                LockType.DRAND, round = round, ciphertext = armored, verifier = verifier,
                passphrase = usePassphrase, lockedAt = lockedAt, extended = extended,
            ),
            "",
        )
    }

    /** A lock made from a hash printed by scripts/make-release.sh (the v1 route). No ciphertext. */
    fun importHash(round: Long, hash: String, lockedAt: Long, extended: Int): Lock =
        Lock(LockType.DRAND, round = round, verifier = hash.trim(), lockedAt = lockedAt, extended = extended)

    data class Revealed(val code: String?, val error: String)

    /**
     * From the lock's round on: ask the relays for the beacon of that round and let tlock open the
     * ciphertext. Returns the code in groups of four. A relay that has no such round yet, or sends
     * something wrong, simply makes the next relay get asked.
     */
    fun reveal(ctx: Context, lock: Lock): Revealed {
        if (lock.ciphertext.isEmpty()) return Revealed(null, "This lock came from a hash, so there is no code inside the app. Open your time-locked file with tle.")
        if (!TlockBridge.available(ctx)) return Revealed(null, TlockBridge.reason.ifEmpty { "The password lock engine is not available." })
        var beacon: String? = null
        for (relay in Drand.RELAYS) {
            val body = Http.get(Drand.beaconUrl(relay, lock.round)) ?: continue
            beacon = Drand.parseBeacon(body, lock.round)
            if (beacon != null) break
        }
        if (beacon == null) return Revealed(null, "Could not get round ${lock.round} from the drand relays. Check the internet and try again.")
        val r = TlockBridge.decrypt(ctx, lock.ciphertext, beacon)
        val text = r.getOrNull()?.trim()
        if (text == null || PasswordLock.normalize(text).length != PasswordLock.SECRET_LEN) {
            return Revealed(null, "The code could not be opened: " + (r.exceptionOrNull()?.message ?: "unexpected result"))
        }
        return Revealed(PasswordLock.pretty(PasswordLock.normalize(text)), "")
    }

    // ---- wrong-code pause, saved per item ----

    private fun prefs(ctx: Context) =
        Db.deviceContext(ctx).getSharedPreferences("focaryn_pw", Context.MODE_PRIVATE)

    fun lockoutState(ctx: Context, itemId: String): Lockout.State = Lockout.decode(prefs(ctx).getString("item_$itemId", null))

    /** Milliseconds left in a wrong-code pause for this item, 0 when none. */
    fun pausedMs(ctx: Context, itemId: String): Long =
        Lockout.pausedMs(lockoutState(ctx, itemId), SystemClock.elapsedRealtime(), TrustedClock.bootCount(ctx))

    fun triesLeft(ctx: Context, itemId: String): Int = Lockout.triesLeft(lockoutState(ctx, itemId), TrustedClock.bootCount(ctx))

    fun noteWrong(ctx: Context, itemId: String) {
        val s = Lockout.afterWrong(lockoutState(ctx, itemId), SystemClock.elapsedRealtime(), TrustedClock.bootCount(ctx))
        prefs(ctx).edit().putString("item_$itemId", Lockout.encode(s)).apply()
    }

    fun clearLockout(ctx: Context, itemId: String) {
        prefs(ctx).edit().remove("item_$itemId").apply()
    }
}
