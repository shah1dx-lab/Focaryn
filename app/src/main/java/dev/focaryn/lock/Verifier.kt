package dev.focaryn.lock

import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The secret verifier format of v1, kept unchanged so `scripts/make-release.sh` output still
 * works: `pbkdf2$<iterations>$<salt hex>$<hash hex>` (PBKDF2WithHmacSHA256).
 * Used by the drand password lock and by the v1 hash import.
 */
object Verifier {
    fun valid(h: String): Boolean {
        val p = h.trim().split("$")
        if (p.size != 4 || p[0] != "pbkdf2") return false
        val iters = p[1].toIntOrNull() ?: return false
        val hex = Regex("^[0-9a-f]+$")
        return iters >= 100_000 && hex.matches(p[2]) && hex.matches(p[3]) && p[2].length >= 16 && p[3].length >= 32
    }

    private fun unhex(h: String): ByteArray =
        ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    const val ITERATIONS = 200_000

    private fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    /** A new verifier of [secret] in the v1 format, with a random salt. */
    fun make(secret: String, iterations: Int = ITERATIONS, rng: java.security.SecureRandom = java.security.SecureRandom()): String {
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val spec = PBEKeySpec(secret.trim().toCharArray(), salt, iterations, 256)
        val out = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return "pbkdf2$" + iterations + "$" + hex(salt) + "$" + hex(out)
    }

    fun check(stored: String, secret: String): Boolean {
        if (!valid(stored) || secret.isEmpty()) return false
        return try {
            val p = stored.trim().split("$")
            val spec = PBEKeySpec(secret.trim().toCharArray(), unhex(p[2]), p[1].toInt(), p[3].length * 4)
            val out = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            MessageDigest.isEqual(out, unhex(p[3]))
        } catch (_: Throwable) {
            false
        }
    }
}
