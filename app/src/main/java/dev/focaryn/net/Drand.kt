package dev.focaryn.net

/**
 * Drand quicknet facts and the round arithmetic.
 * Pure Kotlin: no Android classes, so it is unit tested.
 */
object Drand {
    const val CHAIN_HASH = "52db9ba70e0cc0f6eaf7803dd07447a1f5477735fd3f661792ba94600c84e971"
    const val PERIOD_S = 3L
    const val GENESIS_S = 1692803367L

    /**
     * The rest of the quicknet info, pinned in the app. The public key and the
     * group hash are the published values; [infoHash] proves they belong to [CHAIN_HASH]
     * (checked by a unit test), so the password lock never has to trust a relay for them.
     */
    const val PUBLIC_KEY =
        "83cf0f2896adee7eb8b5f01fcad3912212c437e0073e911fb90022d3e760183c8c4b450b6a0a6c3ac6a5776a2d1064510d1fec758c921cc22b0e17e63aaf4bcb5ed66304de9cf809bd274ca73bab4af5a6e9c76a4bc09e76eae8991ef5ece45a"
    const val GROUP_HASH = "f477d5c89f21a17c863a7f937c6a6d15859414d2be09cd448d4279af331c5d3e"
    const val SCHEME_ID = "bls-unchained-g1-rfc9380"
    const val BEACON_ID = "quicknet"

    /** The chain info as the tlock library expects it. Built from the pinned values, no network. */
    fun pinnedInfoJson(): String =
        "{\"public_key\":\"$PUBLIC_KEY\",\"period\":$PERIOD_S,\"genesis_time\":$GENESIS_S," +
            "\"hash\":\"$CHAIN_HASH\",\"groupHash\":\"$GROUP_HASH\",\"schemeID\":\"$SCHEME_ID\"," +
            "\"metadata\":{\"beaconID\":\"$BEACON_ID\"}}"

    private fun unhex(h: String): ByteArray =
        ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /**
     * drand's chain hash: SHA-256 over period (uint32, big endian), genesis time (int64, big
     * endian), the public key, the group hash, and the beacon id. Worked out from the published
     * quicknet values (the unit test reproduces CHAIN_HASH from them).
     */
    fun infoHash(period: Long, genesis: Long, publicKeyHex: String, groupHashHex: String, beaconId: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update(java.nio.ByteBuffer.allocate(4).putInt(period.toInt()).array())
        md.update(java.nio.ByteBuffer.allocate(8).putLong(genesis).array())
        md.update(unhex(publicKeyHex))
        md.update(unhex(groupHashHex))
        md.update(beaconId.toByteArray(Charsets.UTF_8))
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** True when the pinned values really hash to the pinned chain hash. */
    fun pinnedConsistent(): Boolean = infoHash(PERIOD_S, GENESIS_S, PUBLIC_KEY, GROUP_HASH, BEACON_ID) == CHAIN_HASH

    /**
     * The path of one round on a relay: `<relay>/<chain hash>/public/<round>`.
     */
    fun beaconUrl(relay: String, round: Long): String = "$relay/$CHAIN_HASH/public/$round"

    /**
     * Checks a /public/<round> answer: the round must be the one asked for and the signature must be
     * 96 hex characters (a compressed G1 point). Returns a small JSON the tlock bundle can use, or
     * null. The signature itself is checked by tlock when it decrypts: a wrong one cannot open it.
     */
    fun parseBeacon(body: String, round: Long): String? {
        val r = parseRound(body) ?: return null
        if (r != round) return null
        val sig = Regex("\"signature\"\\s*:\\s*\"([0-9a-fA-F]{96})\"").find(body)?.groupValues?.get(1)?.lowercase() ?: return null
        return "{\"round\":$round,\"signature\":\"$sig\"}"
    }

    /** Relays asked for the latest round. Plain https base URLs, no trailing slash. */
    val RELAYS = listOf(
        "https://api.drand.sh",
        "https://api2.drand.sh",
        "https://api3.drand.sh",
        "https://drand.cloudflare.com",
        "https://api.drand.secureweb3.com:6875",
    )

    /** round = floor((t - genesis) / period) + 1, and 0 before genesis. t is epoch millis. */
    fun roundAt(epochMs: Long): Long {
        val s = Math.floorDiv(epochMs, 1000L)
        if (s < GENESIS_S) return 0L
        return (s - GENESIS_S) / PERIOD_S + 1L
    }

    /** The moment (epoch millis) at which [round] is published. Round 1 is at genesis. */
    fun timeOf(round: Long): Long {
        if (round < 1L) return GENESIS_S * 1000L
        return (GENESIS_S + (round - 1L) * PERIOD_S) * 1000L
    }

    /** Two relays count as agreeing when their latest rounds are at most this far apart. */
    const val AGREE_ROUNDS = 2L

    /**
     * From the rounds the relays reported, return the round to trust, or null.
     * At least two relays must agree within [AGREE_ROUNDS]. When more than one group agrees, the
     * LOWEST round wins, because a lower round can only delay a release, never hasten one.
     */
    fun agree(rounds: List<Long>): Long? {
        val sorted = rounds.filter { it > 0L }.sorted()
        for (r in sorted) {
            val group = sorted.count { it >= r && it - r <= AGREE_ROUNDS }
            if (group >= 2) return r
        }
        return null
    }

    /** Pull "round" out of a /public/latest answer without a JSON library. Null if absent. */
    fun parseRound(body: String): Long? {
        val m = Regex("\"round\"\\s*:\\s*(\\d{1,18})").find(body) ?: return null
        return m.groupValues[1].toLongOrNull()
    }

    /** Check a /info answer against the pinned values. */
    fun infoMatches(body: String): Boolean {
        val hash = Regex("\"hash\"\\s*:\\s*\"([0-9a-fA-F]{64})\"").find(body)?.groupValues?.get(1)?.lowercase()
        val period = Regex("\"period\"\\s*:\\s*(\\d+)").find(body)?.groupValues?.get(1)?.toLongOrNull()
        val genesis = Regex("\"genesis_time\"\\s*:\\s*(\\d+)").find(body)?.groupValues?.get(1)?.toLongOrNull()
        return hash == CHAIN_HASH && period == PERIOD_S && genesis == GENESIS_S
    }
}
