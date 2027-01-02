package dev.focaryn.engine

import dev.focaryn.data.BrowserGuard
import org.json.JSONObject

/** One browser that reads a URL blocklist from managed configuration (assets/browsers.json). */
data class PolicyBrowser(
    val pkg: String,
    val key: String,
    /** "array" (a list of strings) or "json" (one string holding a JSON list). The coverage test settles which works. */
    val format: String,
)

/** What the coverage test found out about a browser. */
enum class Cover { COVERED, NOT_COVERED, UNTESTED }

/** One installed browser as the guard sees it. */
data class BrowserRow(
    val pkg: String,
    val label: String,
    /** The saved test result, or UNTESTED (also when the browser was updated since the test). */
    val tested: Cover,
    /** Apps on the phone-needs list can be warned about but are never stopped. */
    val canSuspend: Boolean,
)

object BrowserTable {
    /** Never written to, even if the file lists it: Focaryn itself. Nothing else is special. */
    private val NO_POLICY = listOf("dev.focaryn")

    /** Never returns null; a broken file gives an empty list (no policy is written). */
    fun parse(json: String): List<PolicyBrowser> {
        val out = ArrayList<PolicyBrowser>()
        try {
            val arr = JSONObject(json).getJSONArray("browsers")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pkg = o.optString("pkg", "")
                val key = o.optString("key", "URLBlocklist")
                val format = o.optString("format", "array")
                if (pkg.isNotEmpty() && key.isNotEmpty() && NO_POLICY.none { pkg.startsWith(it) }) {
                    out.add(PolicyBrowser(pkg, key, if (format == "json") "json" else "array"))
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    private val GECKO = listOf("org.mozilla.", "org.torproject.", "us.spotco.", "io.github.forkmaintainers.iceraven")

    /** Firefox-family browsers: they count as not covered until a test shows otherwise. */
    fun geckoFamily(pkg: String): Boolean {
        val p = pkg.lowercase()
        return GECKO.any { p.startsWith(it) } || p.contains("firefox") || p.contains("fennec")
    }

    /** The saved test result wins; with none, a Firefox-family browser counts as not covered. */
    fun effective(tested: Cover, pkg: String): Cover =
        if (tested != Cover.UNTESTED) tested else if (geckoFamily(pkg)) Cover.NOT_COVERED else Cover.UNTESTED
}

/** What the browser guard does on one tick. */
object GuardPlan {
    data class Plan(
        /** Browsers to warn about. */
        val warn: List<String>,
        /** Browsers that must be suspended now. */
        val suspend: List<String>,
    )

    /**
     * Only browsers that are (or count as) NOT covered are touched, and only while a site lock
     * exists. A browser that cannot be stopped (the phone needs it) gets a warning instead.
     */
    fun decide(
        mode: BrowserGuard,
        hasSiteLock: Boolean,
        rows: List<BrowserRow>,
        watching: Boolean = false,
        /** The payment pause: every browser that has not passed the coverage test is stopped. */
        strict: Boolean = false,
    ): Plan {
        if (hasSiteLock && strict) {
            val stop = rows.filter { it.canSuspend && it.tested != Cover.COVERED }.map { it.pkg }
            return Plan(emptyList(), stop)
        }
        // While Browser watch runs, sites are blocked inside every browser, so none is stopped.
        if (!hasSiteLock || mode == BrowserGuard.OFF || watching) return Plan(emptyList(), emptyList())
        val warn = ArrayList<String>()
        val suspend = ArrayList<String>()
        for (r in rows) {
            if (BrowserTable.effective(r.tested, r.pkg) != Cover.NOT_COVERED) continue
            if (mode == BrowserGuard.SUSPEND && r.canSuspend) suspend.add(r.pkg) else warn.add(r.pkg)
        }
        return Plan(warn, suspend)
    }
}
