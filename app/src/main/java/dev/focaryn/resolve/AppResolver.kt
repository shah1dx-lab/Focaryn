package dev.focaryn.resolve

import android.content.Context
import android.content.pm.PackageManager
import dev.focaryn.engine.Matcher
import dev.focaryn.engine.Floor
import dev.focaryn.engine.PhoneNeeds
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Turns one typed line into candidate apps. */
object AppResolver {
    /** Installed apps: whole-word match on the name, contains-match on the package id. */
    fun installed(ctx: Context, typed: String): List<Candidate> {
        val q = typed.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        val pm = ctx.packageManager
        val out = ArrayList<Candidate>()
        val all = try {
            pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)
        } catch (_: Throwable) {
            return out
        }
        for (pi in all) {
            val ai = pi.applicationInfo ?: continue
            if ((ai.flags and android.content.pm.ApplicationInfo.FLAG_INSTALLED) == 0) continue
            val name = try {
                pm.getApplicationLabel(ai).toString()
            } catch (_: Throwable) {
                ""
            }
            val byName = Matcher.labelHit(name, listOf(q)) != null
            val byId = q.length >= 3 && ai.packageName.lowercase(Locale.ROOT).contains(q)
            if (byName || byId) {
                out.add(Candidate(ai.packageName, name.ifBlank { ai.packageName }, true, "Installed", PhoneNeeds.blocked(ctx, ai.packageName), Floor.warnFor(ai.packageName) ?: ""))
            }
        }
        return out.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    /**
     * Runs the installed search and, when [online] is true, both online sources at the same time,
     * each with its own 6 second limit. A source that fails adds one grey line, never an error.
     */
    fun resolve(ctx: Context, typed: String, online: Boolean): Resolved {
        val notes = ArrayList<String>()
        val found = ArrayList<Candidate>()
        found.addAll(installed(ctx, typed))
        if (online) {
            val pool = Executors.newFixedThreadPool(2)
            try {
                val f1 = pool.submit(Callable<List<Candidate>?> { OnlineSources.fdroid(typed) })
                val f2 = pool.submit(Callable<List<Candidate>?> { OnlineSources.aptoide(typed) })
                for ((label, f) in listOf("F-Droid" to f1, "Aptoide" to f2)) {
                    val r = try {
                        f.get(7, TimeUnit.SECONDS)
                    } catch (_: Throwable) {
                        null
                    }
                    if (r == null) notes.add("$label did not answer.") else found.addAll(r)
                }
            } finally {
                pool.shutdownNow()
            }
        } else {
            notes.add("Online look-ups are off in Settings.")
        }
        // One line per package id. An installed line wins over an online line.
        val seen = HashSet<String>()
        val merged = ArrayList<Candidate>()
        // An online line that is dropped may still hold the only logo address: keep it.
        val icons = HashMap<String, String>()
        for (c in found) if (c.icon.isNotEmpty()) icons.putIfAbsent(c.pkg.lowercase(Locale.ROOT), c.icon)
        for (c in found.sortedBy { if (it.installed) 0 else 1 }) {
            val key = c.pkg.lowercase(Locale.ROOT)
            if (seen.add(key)) merged.add(if (c.icon.isEmpty()) c.copy(icon = icons[key] ?: "") else c)
        }
        // Online ids on the phone-needs list are kept too; online ids with a warning get it.
        val fixed = merged.map {
            it.copy(
                skipped = it.skipped || Floor.byId(it.pkg),
                warn = if (it.warn.isNotEmpty()) it.warn else (Floor.warnFor(it.pkg) ?: ""),
            )
        }
        return Resolved(fixed, notes)
    }
}
