package dev.focaryn.resolve

import dev.focaryn.net.Http
import org.json.JSONArray
import org.json.JSONObject

/**
 * The two online app look-ups. Each is a small adapter so a changed endpoint is a one-file fix.
 * The endpoint shapes are checked by the unit tests on their parsers.
 * Only the words the person typed are sent, never their installed apps.
 */
object OnlineSources {
    private val PKG = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

    fun looksLikePackage(s: String): Boolean = PKG.matches(s.trim())

    /** F-Droid: https://search.f-droid.org/api/search_apps?q=<words> */
    fun fdroid(typed: String): List<Candidate>? {
        val body = Http.get("https://search.f-droid.org/api/search_apps?q=" + Http.enc(typed)) ?: return null
        return parseFdroid(body)
    }

    /** Aptoide: https://ws75.aptoide.com/api/7/apps/search?query=<words>&limit=10 */
    fun aptoide(typed: String): List<Candidate>? {
        val body = Http.get("https://ws75.aptoide.com/api/7/apps/search?query=" + Http.enc(typed) + "&limit=10")
            ?: return null
        return parseAptoide(body)
    }

    /** Public so it can be unit tested with a saved answer. Returns null when the shape is unknown. */
    fun parseFdroid(body: String): List<Candidate>? {
        return try {
            val root = JSONObject(body)
            val apps: JSONArray = root.optJSONArray("apps") ?: return null
            val out = ArrayList<Candidate>()
            for (i in 0 until apps.length()) {
                val o = apps.optJSONObject(i) ?: continue
                val name = o.optString("name", "").trim()
                var pkg = ""
                for (k in listOf("packageName", "package_name", "id")) {
                    val v = o.optString(k, "")
                    if (looksLikePackage(v)) {
                        pkg = v
                        break
                    }
                }
                if (pkg.isEmpty()) {
                    val url = o.optString("url", "")
                    val last = url.trimEnd('/').substringAfterLast('/')
                    if (looksLikePackage(last)) pkg = last
                }
                val icon = o.optString("icon", "").takeIf { it.startsWith("https://") } ?: ""
                if (pkg.isNotEmpty()) out.add(Candidate(pkg, name.ifEmpty { pkg }, false, "F-Droid", icon = icon))
            }
            out
        } catch (_: Throwable) {
            null
        }
    }

    fun parseAptoide(body: String): List<Candidate>? {
        return try {
            val list: JSONArray = JSONObject(body).optJSONObject("datalist")?.optJSONArray("list") ?: return null
            val out = ArrayList<Candidate>()
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val pkg = o.optString("package", "")
                if (!looksLikePackage(pkg)) continue
                val name = o.optString("name", "").trim()
                val icon = o.optString("icon", "").takeIf { it.startsWith("https://") } ?: ""
                out.add(Candidate(pkg, name.ifEmpty { pkg }, false, "Aptoide", icon = icon))
            }
            out
        } catch (_: Throwable) {
            null
        }
    }
}
