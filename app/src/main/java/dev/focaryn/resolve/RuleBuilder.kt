package dev.focaryn.resolve

import android.content.Context
import android.content.pm.PackageManager
import dev.focaryn.engine.Apps
import dev.focaryn.engine.Matcher
import dev.focaryn.lock.AppRule
import java.util.Locale

enum class LineKind { PACKAGE, FAMILY, NAME, SIGNER }

/** One tick-box line on the preview sheet. [value] is what goes into the rule when ticked. */
data class Line(
    val id: String,
    val kind: LineKind,
    val value: String,
    val title: String,
    val note: String,
    val ticked: Boolean,
    val enabled: Boolean = true,
    /** PACKAGE lines only: false when the app is not on the phone yet. */
    val installed: Boolean = true,
    /** PACKAGE lines only: the logo address from the look-up, or "". */
    val iconUrl: String = "",
)

/**
 * Builds the confirmation lines and the final rule. The pure helpers at the top have unit tests; [build] needs a Context.
 */
object RuleBuilder {
    /** Families that are far too wide to offer as one rule. */
    private val BROAD = listOf("com.google.", "com.android.", "com.samsung.", "com.microsoft.", "com.facebook.", "com.huawei.", "com.xiaomi.")

    /** "org.torproject.torbrowser" -> "org.torproject."; null for ids with fewer than 3 parts or broad families. */
    fun familyPrefix(pkg: String): String? {
        val parts = pkg.lowercase(Locale.ROOT).split(".")
        if (parts.size < 3) return null
        val prefix = parts[0] + "." + parts[1] + "."
        return if (BROAD.contains(prefix)) null else prefix
    }

    /** The prefix shared by two or more of the ids, or null. The largest group wins. */
    fun sharedFamily(pkgs: List<String>): String? {
        val groups = pkgs.mapNotNull { familyPrefix(it) }.groupingBy { it }.eachCount()
        val best = groups.filter { it.value >= 2 }.maxByOrNull { it.value } ?: return null
        return best.key
    }

    /** A single word of 4 letters or fewer (such as "tor") matches too much to add by default. */
    fun isShortWord(typed: String): Boolean {
        val t = typed.trim()
        return t.isNotEmpty() && !t.contains(Regex("\\s")) && t.length <= 4
    }

    /** Remove duplicates ignoring case, drop blanks and names shorter than 3 characters. */
    fun dedupeNames(names: List<String>): List<String> {
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        for (n in names) {
            val t = n.trim()
            if (t.length < 3) continue
            if (seen.add(t.lowercase(Locale.ROOT))) out.add(t)
        }
        return out
    }

    fun capitalize(s: String): String {
        val t = s.trim()
        return if (t.isEmpty()) t else t.substring(0, 1).uppercase(Locale.getDefault()) + t.substring(1)
    }

    /** "Block exactly what I typed": a package id becomes a package rule, anything else a name rule. */
    fun exact(typed: String): AppRule {
        val t = typed.trim()
        return if (OnlineSources.looksLikePackage(t)) AppRule(packages = listOf(t)) else AppRule(names = listOf(t))
    }

    /** The rule from the ticked lines. */
    fun toRule(lines: List<Line>, ticks: Map<String, Boolean>): AppRule {
        fun on(l: Line) = l.enabled && (ticks[l.id] ?: l.ticked)
        val packages = ArrayList<String>()
        val prefixes = ArrayList<String>()
        val names = ArrayList<String>()
        val signers = ArrayList<String>()
        var learn = false
        for (l in lines) {
            if (!on(l)) continue
            when (l.kind) {
                LineKind.PACKAGE -> {
                    packages.add(l.value)
                    if (!l.installed) learn = true
                }
                LineKind.FAMILY -> prefixes.add(l.value)
                LineKind.NAME -> names.add(l.value)
                LineKind.SIGNER -> signers.add(l.value)
            }
        }
        return AppRule(packages.distinct(), prefixes.distinct(), dedupeNames(names), signers.distinct(), learn)
    }

    /** The title for the new item: the app's name when one app is picked, otherwise what was typed. */
    fun title(typed: String, lines: List<Line>, ticks: Map<String, Boolean>): String {
        val picked = lines.filter { it.kind == LineKind.PACKAGE && it.enabled && (ticks[it.id] ?: it.ticked) }
        return if (picked.size == 1) picked[0].title else capitalize(typed)
    }

    /** Build the preview lines. Slow (reads signing keys): call off the main thread. */
    fun build(ctx: Context, typed: String, candidates: List<Candidate>): List<Line> {
        val lines = ArrayList<Line>()
        val q = typed.trim()

        // Packages
        for (c in candidates) {
            val nameHit = Matcher.labelHit(c.name, listOf(q)) != null
            val on = !c.skipped && (c.installed || nameHit)
            val note = c.pkg + " · " + c.source + (if (c.skipped) " · the phone needs it, kept" else "") +
                (if (c.warn.isNotEmpty()) " · " + c.warn else "")
            lines.add(Line("pkg:" + c.pkg, LineKind.PACKAGE, c.pkg, c.name, note, on, !c.skipped, c.installed, c.icon))
        }
        val pickedPkgs = lines.filter { it.kind == LineKind.PACKAGE && it.ticked }

        // Family
        val shared = sharedFamily(pickedPkgs.map { it.value })
        if (shared != null) {
            lines.add(Line("fam:$shared", LineKind.FAMILY, shared, "Every app whose id starts with $shared", "", true))
        } else if (pickedPkgs.isNotEmpty()) {
            val single = familyPrefix(pickedPkgs[0].value)
            if (single != null) {
                lines.add(Line("fam:$single", LineKind.FAMILY, single, "Every app whose id starts with $single", "Offered, not ticked", false))
            }
        }

        // Names: what was typed, then the picked apps' names.
        val typedShort = isShortWord(q)
        if (q.isNotEmpty()) {
            val note = if (typedShort) "Short word: it may hit other apps. Tick it only if you want that." else "Whole words only"
            lines.add(Line("name:" + q.lowercase(Locale.ROOT), LineKind.NAME, q, "Name \"$q\"", note, !typedShort))
        }
        val have = HashSet<String>()
        have.add(q.lowercase(Locale.ROOT))
        for (p in pickedPkgs) {
            val n = p.title.trim()
            if (n.length >= 3 && have.add(n.lowercase(Locale.ROOT))) {
                lines.add(Line("name:" + n.lowercase(Locale.ROOT), LineKind.NAME, n, "Name \"$n\"", "Whole words only", true))
            }
        }

        // Signing keys of installed picks
        val pm = ctx.packageManager
        val installedPicks = pickedPkgs.filter { it.installed }.map { it.value }
        if (installedPicks.isNotEmpty()) {
            val pickKeys = HashMap<String, String>() // hash -> an app that has it
            for (p in installedPicks) for (h in Apps.signerHashes(pm, p)) pickKeys.putIfAbsent(h, p)
            if (pickKeys.isNotEmpty()) {
                val others = HashMap<String, MutableList<String>>() // hash -> other app names
                val pickSet = pickedPkgs.map { it.value }.toSet()
                val all = try {
                    pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)
                } catch (_: Throwable) {
                    emptyList()
                }
                for (pi in all) {
                    val ai = pi.applicationInfo ?: continue
                    if (ai.packageName in pickSet) continue
                    for (h in Apps.signerHashes(pm, ai.packageName)) {
                        if (h in pickKeys) {
                            val nm = try {
                                pm.getApplicationLabel(ai).toString()
                            } catch (_: Throwable) {
                                ai.packageName
                            }
                            others.getOrPut(h) { ArrayList() }.add(nm)
                        }
                    }
                }
                for ((h, _) in pickKeys) {
                    val same = others[h]
                    val title = "Signing key " + h.take(12)
                    if (same == null || same.isEmpty()) {
                        lines.add(Line("sig:$h", LineKind.SIGNER, h, title, "Also catches renamed copies signed by the same key", true))
                    } else {
                        val list = same.take(5).joinToString(", ") + (if (same.size > 5) " and more" else "")
                        lines.add(Line("sig:$h", LineKind.SIGNER, h, title, "Also signs other apps you have: $list. Not ticked.", false))
                    }
                }
            }
        }
        return lines
    }
}
