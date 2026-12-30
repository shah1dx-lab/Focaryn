package dev.focaryn.resolve

import org.json.JSONObject

/**
 * Where the logo of an app that is not on the phone can come from. Pure parsing, so it is unit
 * tested; the downloading is in engine/AppLogos.kt. Only a package id or an app name is sent.
 */
object LogoSources {
    fun aptoideMetaUrl(pkg: String): String = "https://ws75.aptoide.com/api/7/app/getMeta?package_name=$pkg"

    fun playPageUrl(pkg: String): String = "https://play.google.com/store/apps/details?id=$pkg&hl=en"

    private fun webAddress(s: String): String = if (s.startsWith("https://")) s else ""

    /** The icon address in Aptoide's answer about one package, or "". */
    fun parseAptoideMeta(body: String): String = try {
        webAddress(JSONObject(body).optJSONObject("data")?.optString("icon", "") ?: "")
    } catch (_: Throwable) {
        ""
    }

    private val OG_IMAGE = listOf(
        Regex("<meta[^>]+property=\"og:image\"[^>]+content=\"([^\"]+)\""),
        Regex("<meta[^>]+content=\"([^\"]+)\"[^>]+property=\"og:image\""),
    )

    /** The app icon address named at the top of a Play Store page, or "". */
    fun parsePlayPage(html: String): String {
        for (r in OG_IMAGE) {
            val found = r.find(html)?.groupValues?.get(1) ?: continue
            val url = webAddress(found.replace("&amp;", "&"))
            if (url.isEmpty()) continue
            // Google's image server takes a size at the end; ask for a small one.
            val sized = url.contains("googleusercontent.com") && !url.substringAfterLast('/').contains('=')
            return if (sized) "$url=s192" else url
        }
        return ""
    }

    /**
     * From search results, the app that best fits [typed]: the same name first, then the shortest
     * name that contains every typed word. Entries without an icon are skipped.
     */
    fun bestByName(typed: String, found: List<Candidate>): Candidate? {
        val q = typed.trim().lowercase()
        if (q.length < 3) return null
        val words = q.split(Regex("\\s+"))
        val withIcon = found.filter { it.icon.isNotEmpty() }
        withIcon.firstOrNull { it.name.trim().lowercase() == q }?.let { return it }
        return withIcon
            .filter { c -> words.all { w -> c.name.lowercase().contains(w) } }
            .minByOrNull { it.name.length }
    }
}
