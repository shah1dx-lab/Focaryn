package dev.focaryn.engine

import dev.focaryn.lock.AppRule
import java.util.Locale

/**
 * Decides whether an installed app matches an app rule. Pure Kotlin (no Android classes), so it
 * is unit tested. Name matching is by WHOLE WORDS: "tor" never matches "Torrent".
 */
object Matcher {
    /** "tor vpn" also matches "tor-vpn" and "torvpn"; the two edges must still be word edges. */
    fun labelHit(label: String, phrases: Collection<String>): String? {
        val l = label.lowercase(Locale.ROOT)
        for (ph in phrases) {
            val words = ph.lowercase(Locale.ROOT).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            val body = words.joinToString("[^a-z0-9]*") { Regex.escape(it) }
            val re = Regex("(^|[^a-z0-9])$body($|[^a-z0-9])")
            if (re.containsMatchIn(l)) return ph
        }
        return null
    }

    /**
     * Returns a short plain reason when the app matches, otherwise null.
     * [signerHashes] is only needed when the rule has signers; pass an empty set otherwise.
     */
    fun reason(rule: AppRule, pkg: String, label: String, signerHashes: Set<String>): String? {
        val id = pkg.lowercase(Locale.ROOT)
        if (rule.packages.any { it.lowercase(Locale.ROOT) == id }) return "package $pkg"
        for (p in rule.prefixes) {
            val pl = p.lowercase(Locale.ROOT)
            if (pl.isNotEmpty() && id.startsWith(pl)) return "package $p*"
        }
        labelHit(label, rule.names)?.let { return "name \"$it\"" }
        if (rule.signers.isNotEmpty() && signerHashes.any { it in rule.signers }) return "signing key"
        return null
    }

    /** True when the rule match came from the package id (exact or prefix), not from a name. */
    fun isIdReason(reason: String): Boolean = reason.startsWith("package ")
}
