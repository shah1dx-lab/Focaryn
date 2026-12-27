package dev.focaryn.engine

import java.net.IDN
import java.util.Locale

/**
 * Site addresses: cleaning what the person typed, and the "whole site" rule. Pure Kotlin, so it is unit tested.
 */
object Domains {
    private val LABEL = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?$")

    /**
     * Turns "https://www.Reddit.com:443/r/x?y=1" into "reddit.com". Scheme, user info, path, query,
     * port and one leading "www." are removed; the name is lower-cased and made punycode.
     * Returns null when the text is not a host name (a word with no dot, an IP address, spaces...).
     */
    fun clean(typed: String): String? {
        var s = typed.trim().lowercase(Locale.ROOT)
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        val sch = s.indexOf("://")
        if (sch in 1..12) s = s.substring(sch + 3)
        for (ch in charArrayOf('/', '?', '#')) {
            val i = s.indexOf(ch)
            if (i >= 0) s = s.substring(0, i)
        }
        val at = s.lastIndexOf('@')
        if (at >= 0) s = s.substring(at + 1)
        if (s.startsWith("[")) return null
        val colon = s.indexOf(':')
        if (colon >= 0) s = s.substring(0, colon)
        s = s.trim('.')
        if (s.startsWith("www.") && s.indexOf('.', 4) > 0) s = s.substring(4)
        if (s.isEmpty()) return null
        val ascii = try {
            IDN.toASCII(s, IDN.ALLOW_UNASSIGNED).lowercase(Locale.ROOT)
        } catch (_: Throwable) {
            return null
        }
        return if (valid(ascii)) ascii else null
    }

    /** A host name made of valid labels, at least two of them, and not an IPv4 address. */
    fun valid(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        for (l in labels) {
            if (l.length !in 1..63 || !LABEL.matches(l)) return false
        }
        if (labels.all { l -> l.all { it.isDigit() } }) return false
        if (labels.last().all { it.isDigit() }) return false
        return true
    }

    /** True when [host] is [domain] or one of its subdomains. */
    fun covers(domain: String, host: String): Boolean = host == domain || host.endsWith(".$domain")

    /**
     * The list the engine really uses: valid, lower case, no duplicates, and no entry that is
     * already covered by a shorter one in the list. Sorted, so the PAC text does not change
     * unless the list does.
     */
    fun tidy(all: Collection<String>): List<String> {
        val ok = all.mapNotNull { clean(it) }.toSortedSet()
        val out = ArrayList<String>()
        for (d in ok) {
            if (ok.none { other -> other != d && covers(other, d) }) out.add(d)
        }
        return out
    }
}

/**
 * The Public Suffix List: which part of a host belongs to the registry ("co.uk") so that the whole
 * site ("bbc.co.uk") can be offered. CI downloads the real list into the assets (psl.dat); when it
 * is missing a small built-in list is used.
 */
class Psl(private val rules: Set<String>, private val wild: Set<String>, private val exc: Set<String>) {

    /** How many labels of [labels] are the public suffix. */
    private fun suffixLen(labels: List<String>): Int {
        var best = 1
        for (i in labels.indices) {
            val n = labels.size - i
            val cand = labels.subList(i, labels.size).joinToString(".")
            if (cand in exc) return n - 1
            if (cand in rules && n > best) best = n
            if (n >= 2) {
                val parent = labels.subList(i + 1, labels.size).joinToString(".")
                if (parent in wild && n > best) best = n
            }
        }
        return best
    }

    /** "m.youtube.com" -> "youtube.com"; "bbc.co.uk" -> "bbc.co.uk"; "co.uk" -> null. */
    fun registrable(host: String): String? {
        val labels = host.split('.')
        val n = suffixLen(labels)
        if (labels.size <= n) return null
        return labels.subList(labels.size - n - 1, labels.size).joinToString(".")
    }

    companion object {
        /** Parses the text of public_suffix_list.dat. Unicode rules are turned into punycode. */
        fun parse(text: String): Psl {
            val rules = HashSet<String>()
            val wild = HashSet<String>()
            val exc = HashSet<String>()
            for (raw in text.lineSequence()) {
                val line = raw.trim().substringBefore(' ')
                if (line.isEmpty() || line.startsWith("//")) continue
                var r = line.lowercase(Locale.ROOT)
                var kind = 0
                if (r.startsWith("!")) {
                    kind = 2
                    r = r.substring(1)
                } else if (r.startsWith("*.")) {
                    kind = 1
                    r = r.substring(2)
                }
                if (r.any { it.code > 127 }) {
                    r = try {
                        IDN.toASCII(r, IDN.ALLOW_UNASSIGNED).lowercase(Locale.ROOT)
                    } catch (_: Throwable) {
                        continue
                    }
                }
                when (kind) {
                    0 -> rules.add(r)
                    1 -> wild.add(r)
                    else -> exc.add(r)
                }
            }
            return Psl(rules, wild, exc)
        }

        private const val FALLBACK = """
com
org
net
edu
gov
mil
int
info
biz
io
co
me
tv
app
dev
co.uk
org.uk
ac.uk
gov.uk
me.uk
com.au
net.au
org.au
edu.au
co.jp
ne.jp
or.jp
co.in
net.in
org.in
com.br
co.za
com.cn
com.mx
co.nz
com.tr
com.pk
com.bd
github.io
blogspot.com
"""

        /** Small list used when the asset could not be downloaded at build time. */
        fun builtIn(): Psl = parse(FALLBACK)
    }
}
