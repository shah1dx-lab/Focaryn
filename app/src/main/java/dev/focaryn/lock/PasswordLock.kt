package dev.focaryn.lock

import java.security.SecureRandom

/**
 * The secret of a drand password lock. Pure Kotlin, so
 * it is unit tested. The secret S is made by the app, time-locked with tlock, and only its
 * verifier is kept in readable form.
 */
object PasswordLock {
    /** 32 characters, no 0/O/1/I, so it is easy to read and type. 20 of them are about 100 bits. */
    const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    const val SECRET_LEN = 20

    fun newSecret(rng: SecureRandom = SecureRandom()): String {
        val sb = StringBuilder(SECRET_LEN)
        repeat(SECRET_LEN) { sb.append(ALPHABET[rng.nextInt(ALPHABET.length)]) }
        return sb.toString()
    }

    /** K7QM-X2PD-... in groups of four. */
    fun pretty(secret: String): String = secret.chunked(4).joinToString("-")

    /** Upper case, dashes and spaces dropped: what a person types or pastes, made comparable. */
    fun normalize(typed: String): String =
        typed.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    /** What the verifier covers: the secret, plus the person's own passphrase when that switch is on. */
    fun covered(secret: String, passphrase: String, usePassphrase: Boolean): String =
        normalize(secret) + (if (usePassphrase) passphrase.trim() else "")

    /** A new in-app lock: the verifier of the secret (and passphrase). */
    fun verifierFor(secret: String, passphrase: String, usePassphrase: Boolean): String =
        Verifier.make(covered(secret, passphrase, usePassphrase))

    /**
     * Is [typed] (with [passphrase]) the right code for [lock]? An in-app lock (it has a
     * ciphertext) compares the normalized code; a v1 hash import compares the password exactly as
     * made by make-release.sh (it is mixed case, so it is NOT upper-cased).
     */
    fun verify(lock: Lock, typed: String, passphrase: String): Boolean {
        if (lock.type != LockType.DRAND || lock.verifier.isEmpty()) return false
        return if (lock.ciphertext.isNotEmpty()) {
            val n = normalize(typed)
            n.length == SECRET_LEN && Verifier.check(lock.verifier, covered(n, passphrase, lock.passphrase))
        } else {
            Verifier.check(lock.verifier, typed.trim())
        }
    }
}

/** A safe file name for the saved time-locked file: letters, digits, space and . _ - only. */
object LockFile {
    fun name(title: String, round: Long): String {
        val clean = buildString {
            for (ch in title) {
                if (ch.isLetterOrDigit() || ch == ' ' || ch == '.' || ch == '_' || ch == '-') append(ch)
            }
        }.trim().replace(Regex(" +"), " ").trim('.', ' ').take(40)
        val base = if (clean.isEmpty()) "Focaryn" else clean
        return "$base time-locked round $round.txt"
    }
}

/** Three wrong codes in a row pause the screen for 10 minutes. Pure state machine. */
object Lockout {
    const val MAX_WRONG = 3
    const val PAUSE_MS = 10L * 60L * 1000L

    /** [boot] is the boot count. After a reboot the elapsed clock restarts, so the state is dropped. */
    data class State(val wrong: Int = 0, val pausedUntilEl: Long = 0L, val boot: Int = -1)

    private fun fresh(s: State, boot: Int): State = if (s.boot != boot) State(boot = boot) else s

    /** Milliseconds left in a pause, 0 when not paused. */
    fun pausedMs(s: State, nowEl: Long, boot: Int): Long {
        val f = fresh(s, boot)
        return if (f.pausedUntilEl > nowEl) f.pausedUntilEl - nowEl else 0L
    }

    fun afterWrong(s: State, nowEl: Long, boot: Int): State {
        val f = fresh(s, boot)
        val n = f.wrong + 1
        return if (n >= MAX_WRONG) State(0, nowEl + PAUSE_MS, boot) else State(n, f.pausedUntilEl, boot)
    }

    fun triesLeft(s: State, boot: Int): Int = (MAX_WRONG - fresh(s, boot).wrong).coerceAtLeast(0)

    fun encode(s: State): String = "${s.wrong}|${s.pausedUntilEl}|${s.boot}"

    fun decode(text: String?): State {
        val p = (text ?: return State()).split("|")
        if (p.size != 3) return State()
        return State(p[0].toIntOrNull() ?: 0, p[1].toLongOrNull() ?: 0L, p[2].toIntOrNull() ?: -1)
    }
}
