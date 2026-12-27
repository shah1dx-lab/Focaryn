package dev.focaryn.engine

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import dev.focaryn.Policy
import dev.focaryn.UninstallResultReceiver
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.data.Item
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.data.Db
import dev.focaryn.guard
import dev.focaryn.lock.AppRule
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.LockType
import java.security.MessageDigest

/**
 * Finds installed apps that match a LOCKED app item and removes them. Nothing else on the phone
 * is touched. Removal order: hide, then uninstall; if the package is
 * still there on a later pass, unhide, uninstall, hide again.
 */
object Apps {
    private class LockedApp(val item: Item, val rule: AppRule)

    /** "pkg:lastUpdate" already checked and fine. Cleared whenever the locked rules change. */
    private val clean = HashSet<String>()
    private val attempts = HashMap<String, Int>()
    private var rulesKey = 0

    private fun prefs(ctx: Context) =
        Db.deviceContext(ctx).getSharedPreferences("focaryn_engine", Context.MODE_PRIVATE)

    private fun lockedApps(ctx: Context): List<LockedApp> {
        val out = ArrayList<LockedApp>()
        for (row in Items.list(ctx, ItemKind.APP)) {
            if (row.status != ItemStatus.LOCKED) continue
            val data = ItemData.fromJson(row.json)
            // A schedule never hides or removes anything: ScheduleEngine only pauses the app in locked hours.
            if (data.lock?.type == LockType.SCHEDULE) continue
            val rule = data.app ?: continue
            if (rule.isEmpty()) continue
            out.add(LockedApp(row, rule))
        }
        return out
    }

    private fun sha256Hex(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    /** SHA-256 of every signing certificate of a package (the history too, so key rotation counts). */
    fun signerHashes(pm: PackageManager, pkg: String): Set<String> {
        return try {
            val pi = pm.getPackageInfo(
                pkg,
                PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.MATCH_UNINSTALLED_PACKAGES,
            )
            val si = pi.signingInfo ?: return emptySet()
            val sigs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            sigs.map { sha256Hex(it.toByteArray()) }.toSet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun label(pm: PackageManager, ai: ApplicationInfo): String =
        try {
            pm.getApplicationLabel(ai).toString()
        } catch (_: Throwable) {
            ""
        }

    private fun isInstalled(ai: ApplicationInfo) = (ai.flags and ApplicationInfo.FLAG_INSTALLED) != 0

    private fun hiddenSet(ctx: Context): MutableSet<String> =
        HashSet(prefs(ctx).getStringSet("hidden", emptySet()) ?: emptySet())

    private fun saveHidden(ctx: Context, s: Set<String>) {
        prefs(ctx).edit().putStringSet("hidden", s).commit()
    }

    private fun uninstall(ctx: Context, pkg: String) {
        val i = Intent(ctx, UninstallResultReceiver::class.java).setPackage(ctx.packageName)
        val pi = PendingIntent.getBroadcast(
            ctx, pkg.hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        ctx.packageManager.packageInstaller.uninstall(pkg, pi.intentSender)
    }

    /** Which locked item (if any) matches this app, and why. Used by the sweep and by previews. */
    private fun firstHit(ctx: Context, apps: List<LockedApp>, ai: ApplicationInfo): Pair<LockedApp, String>? {
        val pm = ctx.packageManager
        val name = label(pm, ai)
        val needSigners = apps.any { it.rule.signers.isNotEmpty() }
        val signers = if (needSigners) signerHashes(pm, ai.packageName) else emptySet()
        for (a in apps) {
            val r = Matcher.reason(a.rule, ai.packageName, name, signers)
            if (r != null) return a to r
        }
        return null
    }

    private fun handle(ctx: Context, apps: List<LockedApp>, ai: ApplicationInfo, key: String, why: String): Boolean {
        val pkg = ai.packageName
        if (PhoneNeeds.blocked(ctx, pkg)) {
            clean.add(key)
            return false
        }
        val hit = firstHit(ctx, apps, ai)
        if (hit == null) {
            clean.add(key)
            return false
        }
        val locked = hit.first
        val reason = hit.second
        val pm = ctx.packageManager
        val title = label(pm, ai).ifBlank { pkg }

        // Remember the icon first: the list still shows a logo after the app is gone.
        val icon = IconCache.save(ctx, pkg)

        // Learn the signing key, but only when the match was by package id, never by name alone.
        var rule = locked.rule
        var changed = false
        if (rule.learnKey && Matcher.isIdReason(reason)) {
            val fresh = signerHashes(pm, pkg).filter { it !in rule.signers }
            if (fresh.isNotEmpty()) {
                rule = rule.copy(signers = rule.signers + fresh)
                changed = true
                EventLog.add(ctx, Cat.APPS, "Saved the signing key of $title to the rule", locked.item.id)
            }
        }
        val data = ItemData.fromJson(locked.item.json)
        var newData = data.copy(app = rule)
        if (data.logo.isEmpty() && icon.isNotEmpty()) {
            newData = newData.copy(logo = icon)
            changed = true
        }
        if (changed) {
            Items.update(ctx, locked.item.copy(json = newData.toJson()))
            clean.clear()
        }

        val d = Policy.dpm(ctx)
        val a = Policy.admin(ctx)
        val hidden = hiddenSet(ctx)
        val n = (attempts[pkg] ?: 0) + 1
        attempts[pkg] = n
        // A system app cannot be uninstalled: it is hidden (an updated one also loses its updates once).
        val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val updatedSystem = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        if (n == 1 || pkg !in hidden) {
            // Hide first: from that moment the app cannot be opened. Then remove it for good.
            guard { d.setApplicationHidden(a, pkg, true) }
            if (!system || updatedSystem) guard { uninstall(ctx, pkg) }
            if (hidden.add(pkg)) saveHidden(ctx, hidden)
            if (n <= 3) {
                val verb = if (system && !updatedSystem) "Hiding $title ($pkg) (system app, not removed)" else "Removing $title ($pkg)"
                EventLog.add(ctx, Cat.APPS, "$verb [$reason, $why]", locked.item.id)
            }
        } else if (system) {
            // Already hidden: just make sure it stays hidden (no unhide flash, no second uninstall).
            guard { d.setApplicationHidden(a, pkg, true) }
        } else {
            // The package was still there after a hidden uninstall: try it unhidden.
            guard { d.setApplicationHidden(a, pkg, false) }
            guard { uninstall(ctx, pkg) }
            guard { d.setApplicationHidden(a, pkg, true) }
            if (n <= 3) EventLog.add(ctx, Cat.APPS, "$title ($pkg) was still installed; tried again unhidden [attempt $n]", locked.item.id)
        }
        return true
    }

    /** Full pass over every installed package (hidden ones included). */
    @Synchronized
    fun sweep(ctx: Context, why: String): Int {
        if (!Policy.isOwner(ctx)) return 0
        val apps = lockedApps(ctx)
        if (apps.isEmpty()) return 0
        val key = apps.joinToString("|") { it.item.json }.hashCode()
        if (key != rulesKey) {
            rulesKey = key
            clean.clear()
        }
        val pm = ctx.packageManager
        val all = try {
            pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)
        } catch (_: Throwable) {
            return 0
        }
        var hits = 0
        val present = HashSet<String>()
        for (pi in all) {
            val ai = pi.applicationInfo ?: continue
            if (!isInstalled(ai)) continue
            present.add(ai.packageName)
            val ck = ai.packageName + ":" + pi.lastUpdateTime
            if (ck in clean) continue
            if (handle(ctx, apps, ai, ck, why)) hits++
        }
        // Packages that are gone: forget them.
        attempts.keys.retainAll(present)
        val hidden = hiddenSet(ctx)
        if (hidden.retainAll(present)) saveHidden(ctx, hidden)
        restoreHidden(ctx, apps)
        return hits
    }

    /** Fast path for a package that was just installed or updated. */
    @Synchronized
    fun sweepOne(ctx: Context, pkg: String, why: String) {
        if (!Policy.isOwner(ctx)) return
        val apps = lockedApps(ctx)
        if (apps.isEmpty()) return
        try {
            val pi = ctx.packageManager.getPackageInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
            val ai = pi.applicationInfo ?: return
            if (!isInstalled(ai)) return
            handle(ctx, apps, ai, ai.packageName + ":" + pi.lastUpdateTime, why)
        } catch (_: Throwable) {
            // already gone
        }
    }

    /** Un-hide packages that no locked item matches any more (for example after a release). */
    private fun restoreHidden(ctx: Context, apps: List<LockedApp>) {
        val hidden = hiddenSet(ctx)
        if (hidden.isEmpty()) return
        val pm = ctx.packageManager
        val d = Policy.dpm(ctx)
        val a = Policy.admin(ctx)
        var changed = false
        for (pkg in hidden.toList()) {
            try {
                val ai = pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
                if (apps.isEmpty() || firstHit(ctx, apps, ai) == null) {
                    guard { d.setApplicationHidden(a, pkg, false) }
                    hidden.remove(pkg)
                    changed = true
                }
            } catch (_: Throwable) {
                hidden.remove(pkg)
                changed = true
            }
        }
        if (changed) saveHidden(ctx, hidden)
    }

    /** Called when nothing is locked any more: give every hidden package back. */
    @Synchronized
    fun releaseAll(ctx: Context) {
        if (!Policy.isOwner(ctx)) return
        restoreHidden(ctx, emptyList())
        clean.clear()
        attempts.clear()
    }

    /** What a rule would do right now: [lock] are locked, [keep] are kept (the phone needs them), [warn] are yellow lines. */
    class Preview(val lock: List<String>, val keep: List<String>, val warn: List<String>)

    /** Why [rule] matches [ai], or null. Public so the schedule engine matches exactly like the sweep. */
    fun matchReason(ctx: Context, rule: AppRule, ai: ApplicationInfo): String? {
        val pm = ctx.packageManager
        val signers = if (rule.signers.isNotEmpty()) signerHashes(pm, ai.packageName) else emptySet()
        return Matcher.reason(rule, ai.packageName, label(pm, ai), signers)
    }

    /** Preview helper for the add and lock sheets: which INSTALLED apps a rule matches right now. */
    fun preview(ctx: Context, rule: AppRule): Preview {
        val pm = ctx.packageManager
        val removed = ArrayList<String>()
        val skipped = ArrayList<String>()
        val warns = ArrayList<String>()
        val probe = LockedApp(Item("preview", ItemKind.APP, "", ItemStatus.DRAFT, "{}", 0L), rule)
        val all = try {
            pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)
        } catch (_: Throwable) {
            return Preview(removed, skipped, warns)
        }
        for (pi in all) {
            val ai = pi.applicationInfo ?: continue
            if (!isInstalled(ai)) continue
            val hit = firstHit(ctx, listOf(probe), ai) ?: continue
            val name = label(pm, ai).ifBlank { ai.packageName }
            if (PhoneNeeds.blocked(ctx, ai.packageName)) {
                skipped.add(name)
            } else {
                removed.add(name)
                Floor.warnFor(ai.packageName)?.let { warns.add("$name: $it") }
            }
        }
        return Preview(removed, skipped, warns)
    }
}
