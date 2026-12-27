package dev.focaryn.resolve

import dev.focaryn.net.Http
import org.json.JSONObject
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Finds the official website of a thing typed by name, such as "reddit". Two public Wikidata calls: search the name, then read the
 * "official website" property (P856) of the best matches. Only the typed words are sent.
 * Parsers are public for tests.
 */
object Wikidata {
    data class Hit(val id: String, val label: String, val description: String)
    data class Site(val hit: Hit, val url: String)

    private const val API = "https://www.wikidata.org/w/api.php"

    /** {"search":[{"id":"Q1136","label":"Reddit","description":"..."}]} */
    fun parseSearch(body: String): List<Hit>? {
        return try {
            val arr = JSONObject(body).optJSONArray("search") ?: return null
            val out = ArrayList<Hit>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (!id.matches(Regex("Q[0-9]+"))) continue
                out.add(Hit(id, o.optString("label", id), o.optString("description", "")))
            }
            out
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * {"claims":{"P856":[{"mainsnak":{"datavalue":{"value":"https://www.reddit.com"}},"rank":"normal"}]}}
     * A statement with rank "deprecated" or with an end time (qualifier P582) is skipped; a
     * "preferred" statement wins.
     */
    fun parseWebsite(body: String): String? {
        return try {
            val arr = JSONObject(body).optJSONObject("claims")?.optJSONArray("P856") ?: return null
            var best: String? = null
            for (i in 0 until arr.length()) {
                val st = arr.optJSONObject(i) ?: continue
                val rank = st.optString("rank", "normal")
                if (rank == "deprecated") continue
                if (st.optJSONObject("qualifiers")?.has("P582") == true) continue
                val v = st.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optString("value", "") ?: ""
                if (v.isEmpty()) continue
                if (rank == "preferred") return v
                if (best == null) best = v
            }
            best
        } catch (_: Throwable) {
            null
        }
    }

    /** Search by name, then fetch the websites of the first [max] matches in parallel. Null if the search failed. */
    fun lookup(name: String, max: Int = 4): List<Site>? {
        val q = Http.enc(name)
        val hits = parseSearch(
            Http.get("$API?action=wbsearchentities&search=$q&language=en&uselang=en&limit=6&type=item&format=json") ?: return null,
        ) ?: return null
        val pool = Executors.newFixedThreadPool(max)
        try {
            val jobs = hits.take(max).map { h ->
                h to pool.submit(Callable<String?> {
                    parseWebsite(Http.get("$API?action=wbgetclaims&entity=${h.id}&property=P856&format=json") ?: return@Callable null)
                })
            }
            val out = ArrayList<Site>()
            for ((h, f) in jobs) {
                val url = try {
                    f.get(6, TimeUnit.SECONDS)
                } catch (_: Throwable) {
                    null
                }
                if (url != null) out.add(Site(h, url))
            }
            return out
        } finally {
            pool.shutdownNow()
        }
    }
}
