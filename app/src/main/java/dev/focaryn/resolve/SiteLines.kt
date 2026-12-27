package dev.focaryn.resolve

import dev.focaryn.engine.Domains
import dev.focaryn.engine.Psl

/** One line of the add-site preview: a domain that can be ticked or unticked. */
data class SiteLine(
    val domain: String,
    val title: String,
    val note: String,
    val ticked: Boolean,
    /** "Typed", "Wikidata" or "Added by you". */
    val source: String,
)

/** What the site look-ups found. [notes] holds one grey line per source that failed or was skipped. */
data class SitesResolved(val lines: List<SiteLine>, val notes: List<String>, val label: String)

/**
 * Turns hosts into preview lines. If the host sits under
 * a larger site, the whole site is offered and ticked, and the exact host is offered unticked.
 * Pure Kotlin, so it is unit tested.
 */
object SiteLines {
    fun forHost(host: String, psl: Psl, source: String, extraNote: String = ""): List<SiteLine> {
        val reg = psl.registrable(host)
        val tail = if (extraNote.isEmpty()) "" else " $extraNote"
        if (reg == null || reg == host) {
            return listOf(SiteLine(host, host, "This address and all its subdomains.$tail", true, source))
        }
        return listOf(
            SiteLine(reg, reg, "The whole site, with every subdomain (including $host).$tail", true, source),
            SiteLine(host, host, "Only this part: $host and what is under it.", false, source),
        )
    }

    /** A line for an address the person added by hand. Null if it is not a site address. */
    fun manual(typed: String): SiteLine? {
        val d = Domains.clean(typed) ?: return null
        return SiteLine(d, d, "Added by you. This address and all its subdomains.", true, "Added by you")
    }

    /** Merge lists, one line per domain, the first one wins. */
    fun merge(vararg lists: List<SiteLine>): List<SiteLine> {
        val seen = HashSet<String>()
        val out = ArrayList<SiteLine>()
        for (l in lists) for (x in l) if (seen.add(x.domain)) out.add(x)
        return out
    }
}
