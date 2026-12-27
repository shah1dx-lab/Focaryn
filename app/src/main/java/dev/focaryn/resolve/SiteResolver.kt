package dev.focaryn.resolve

import android.content.Context
import dev.focaryn.engine.Domains
import dev.focaryn.engine.IconCache
import dev.focaryn.engine.Psl
import dev.focaryn.net.Http

/** Turns one typed line into site lines. */
object SiteResolver {
    @Volatile
    private var psl: Psl? = null

    /** The Public Suffix List from the assets (CI downloads it), or the small built-in one. */
    fun psl(ctx: Context): Psl {
        psl?.let { return it }
        val loaded = try {
            Psl.parse(ctx.assets.open("psl.dat").bufferedReader().use { it.readText() })
        } catch (_: Throwable) {
            Psl.builtIn()
        }
        psl = loaded
        return loaded
    }

    /**
     * A typed address is cleaned and offered as the whole site. A typed name is looked up on
     * Wikidata (only when [online] is true). Blocks on the network: call it off the main thread.
     */
    fun resolve(ctx: Context, typed: String, online: Boolean): SitesResolved {
        val list = psl(ctx)
        val t = typed.trim()
        val host = Domains.clean(t)
        if (host != null) {
            return SitesResolved(SiteLines.forHost(host, list, "Typed"), emptyList(), "")
        }
        if (!online) {
            return SitesResolved(
                emptyList(),
                listOf("Online look-ups are off in Settings. Type an address such as example.com."),
                "",
            )
        }
        val sites = Wikidata.lookup(t)
            ?: return SitesResolved(emptyList(), listOf("Wikidata did not answer. Type the address instead."), "")
        if (sites.isEmpty()) {
            return SitesResolved(emptyList(), listOf("No official website was found for that name. Type the address instead."), "")
        }
        val groups = ArrayList<List<SiteLine>>()
        var label = ""
        for (s in sites) {
            val h = Domains.clean(s.url) ?: continue
            val note = "(" + s.hit.label + (if (s.hit.description.isNotEmpty()) ": " + s.hit.description else "") + ")"
            var lines = SiteLines.forHost(h, list, "Wikidata", note)
            // Only the best match is ticked; the others are offered.
            if (groups.isNotEmpty()) lines = lines.map { it.copy(ticked = false) }
            if (groups.isEmpty()) label = s.hit.label
            groups.add(lines)
        }
        return SitesResolved(SiteLines.merge(*groups.toTypedArray()), emptyList(), label)
    }

    /** The logo of [domain] from the DuckDuckGo icon service (only the domain is sent). "" if none. */
    fun fetchLogo(ctx: Context, domain: String): String {
        val bytes = Http.getBytes("https://icons.duckduckgo.com/ip3/$domain.ico") ?: return ""
        return IconCache.saveBytes(ctx, IconCache.siteName(domain), bytes)
    }
}
