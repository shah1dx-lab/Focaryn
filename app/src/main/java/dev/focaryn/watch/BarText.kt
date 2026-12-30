package dev.focaryn.watch

import dev.focaryn.engine.Domains

/**
 * Turns the text of a browser's address bar into a host name. Pure Kotlin, so it is unit tested.
 * Search words are not addresses: "reddit.com alternatives" gives nothing.
 */
object BarText {
    private val SPACES = Regex("\\s+")
    private val TRAILING = charArrayOf('.', ',', ';', ':', '|', '\u2026')

    /** Words some browsers add after the address for screen readers. */
    private val STATUS = Regex(
        "^[^a-z0-9]*(connection|secure|not secure|insecure|site information|loading|verified|web ?page|website|page|tab|lock)\\b.*",
        RegexOption.IGNORE_CASE,
    )

    /** Without invisible direction marks and outer spaces. */
    fun tidy(raw: CharSequence?): String {
        if (raw == null) return ""
        val s = StringBuilder()
        for (ch in raw) if (Character.getType(ch) != Character.FORMAT.toInt()) s.append(ch)
        return s.toString().trim()
    }

    /** The host shown in the bar, or null when the text is not an address. */
    fun host(raw: CharSequence?): String? {
        var s = tidy(raw)
        if (s.isEmpty() || s.length > 4096) return null
        s = s.removePrefix("view-source:").removePrefix("blob:")
        var parts = s.split(SPACES)
        // A label in front of the address, such as "Address:".
        if (parts.size > 1 && parts[0].endsWith(":") && !parts[0].contains('.')) parts = parts.drop(1)
        val first = parts[0]
        val token = first.trimEnd(*TRAILING)
        val host = Domains.clean(token) ?: return null
        if (parts.size == 1) return host
        val rest = parts.drop(1).joinToString(" ")
        val cut = token.length < first.length
        return if (cut || STATUS.matches(rest)) host else null
    }
}
