package dev.focaryn.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.ProxyInfo
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import dev.focaryn.Policy
import dev.focaryn.SiteSinkService
import dev.focaryn.data.AppSettings
import dev.focaryn.data.Cat
import dev.focaryn.data.Db
import dev.focaryn.data.EventLog
import dev.focaryn.data.Item
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.data.SiteMethod
import dev.focaryn.guard
import dev.focaryn.lock.ItemData
import dev.focaryn.net.TrustedClock
import dev.focaryn.watch.PayPause
import dev.focaryn.watch.Watch
import dev.focaryn.watch.WatchRules
import org.json.JSONArray

/**
 * Site blocking on the phone. Three system layers, all driven from
 * one place so the tick can simply call [sync]:
 *  1. the system proxy: a PAC file served by [SiteSink], set with setRecommendedGlobalProxy;
 *  2. browser policy: a URL blocklist written with setApplicationRestrictions (Chrome family);
 *  3. the browser guard: warn about, or suspend, a browser that neither layer reaches.
 * Everything here is Device Owner only. How far each layer reaches depends on the browser, which
 * is why the coverage test and the browser guard exist. Browser watch ([Watch]) is a fourth layer:
 * while it runs, sites are blocked inside every browser and the guard stops none of them.
 */
object Sites {
    private const val MAX_POLICY = 1000
    private const val TEST_MS = 45_000L

    /** One installed browser, with what is known about it. */
    data class BrowserInfo(
        val pkg: String,
        val label: String,
        val version: String,
        /** The saved test result (UNTESTED when never tested or updated since). */
        val tested: Cover,
        /** What the guard uses: a Firefox-family browser counts as not covered until tested. */
        val effective: Cover,
        val canSuspend: Boolean,
        val inPolicyTable: Boolean,
        val suspended: Boolean,
    )

    /** What Health and the Sites tab show. */
    data class Status(
        val method: SiteMethod,
        val activeItems: Int,
        val domains: Int,
        val sinkListening: Boolean,
        val port: Int,
        val proxyUrl: String,
        val proxySet: Boolean?,
        val proxyError: String,
        val policyPkgs: List<String>,
        val suspended: List<String>,
        val testing: Boolean,
    )

    private fun prefs(c: Context) =
        Db.deviceContext(c).getSharedPreferences("focaryn_sites", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- what is locked

    /** Locked site items that block right now: a schedule item only counts in its locked hours. */
    fun activeItems(c: Context): List<Item> =
        Items.list(c, ItemKind.SITE).filter { it.status == ItemStatus.LOCKED && ScheduleEngine.activeNow(c, it) }

    /** The domains of every locked site item, tidy (no duplicates, no covered subdomains). */
    fun activeDomains(c: Context): List<String> =
        Domains.tidy(activeItems(c).flatMap { ItemData.fromJson(it.json).site?.domains ?: emptyList() })

    fun hasSiteLock(c: Context): Boolean = activeItems(c).isNotEmpty()

    /** The locked item that blocks [host], if any. */
    fun matchItem(c: Context, host: String): Item? {
        for (i in activeItems(c)) {
            val ds = ItemData.fromJson(i.json).site?.domains ?: continue
            if (ds.any { Domains.covers(it, host) }) return i
        }
        return null
    }

    private fun testActive(c: Context): Boolean {
        val p = prefs(c)
        return p.getInt("test_boot", -1) == TrustedClock.bootCount(c) &&
            p.getLong("test_until_el", 0L) > SystemClock.elapsedRealtime()
    }

    /** The PAC text for now. The sink serves this at /focaryn.pac. */
    fun pacText(c: Context): String {
        val list = ArrayList<String>(activeDomains(c))
        if (testActive(c)) list.add(Pac.TEST_HOST)
        return Pac.build(list, SiteSink.port(c))
    }

    // ---------------------------------------------------------------- the tick step

    /**
     * Brings the phone in line with the locked site items. Safe to call often: it only touches
     * Android when something differs. [force] sets the proxy again even if it looks right (used
     * once the sink is listening, so browsers fetch the PAC file fresh).
     */
    @Synchronized
    fun sync(ctx: Context, why: String, force: Boolean = false) {
        val c = ctx.applicationContext
        if (!Policy.isOwner(c)) return
        val method = AppSettings.get(c).siteMethod
        val domains = activeDomains(c)
        val testing = testActive(c)
        val wantProxy = method == SiteMethod.FULL && (domains.isNotEmpty() || testing)
        val wantPolicy = method != SiteMethod.OFF && domains.isNotEmpty()

        if (wantProxy) {
            if (domains.size > Pac.MAX_DOMAINS && !prefs(c).getBoolean("cap_logged", false)) {
                prefs(c).edit().putBoolean("cap_logged", true).apply()
                EventLog.add(c, Cat.SITES, "More than ${Pac.MAX_DOMAINS} sites: only the first ${Pac.MAX_DOMAINS} are in the system rules")
            }
            if (ensureSink(c)) applyProxy(c, force, domains.size) else noteProxyError(c, "The local site blocker is not running")
        } else {
            stopSink(c)
            clearProxy(c)
        }

        applyPolicy(c, if (wantPolicy) domains else emptyList())
        runGuard(c, domains.isNotEmpty())
    }

    /** Called when nothing at all is locked any more. */
    @Synchronized
    fun clear(ctx: Context) {
        val c = ctx.applicationContext
        if (!Policy.isOwner(c)) return
        stopSink(c)
        clearProxy(c)
        applyPolicy(c, emptyList())
        unsuspendAll(c)
        prefs(c).edit().remove("test_until_el").apply()
    }

    // ---------------------------------------------------------------- the sink

    private fun ensureSink(c: Context): Boolean {
        if (SiteSink.isListening() && SiteSink.ping(c)) return true
        guard { c.startForegroundService(Intent(c, SiteSinkService::class.java)) }
        for (i in 0 until 25) {
            if (SiteSink.isListening()) return true
            Thread.sleep(100)
        }
        return SiteSink.isListening()
    }

    private fun stopSink(c: Context) {
        guard { c.stopService(Intent(c, SiteSinkService::class.java)) }
        SiteSink.stop()
    }

    // ---------------------------------------------------------------- the system proxy

    /** The PAC address Android reports for the global proxy, or "" when none is set. */
    private fun currentProxyUrl(c: Context): String = try {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.defaultProxy?.pacFileUrl?.toString() ?: ""
    } catch (_: Throwable) {
        ""
    }

    private fun noteProxyError(c: Context, text: String) {
        val p = prefs(c)
        if (p.getString("proxy_err", "") != text) {
            p.edit().putString("proxy_err", text).apply()
            EventLog.add(c, Cat.SITES, text)
        }
    }

    private fun applyProxy(c: Context, force: Boolean, count: Int) {
        val p = prefs(c)
        val pac = pacText(c)
        val url = "http://127.0.0.1:${SiteSink.port(c)}/focaryn.pac?v=" + Pac.version(pac)
        val stored = p.getString("proxy_url", "") ?: ""
        val readbackOk = p.getBoolean("readback_ok", true)
        val seen = if (readbackOk) currentProxyUrl(c) else stored
        if (!force && seen == url) return
        val changedFromOutside = stored.isNotEmpty() && stored == url && readbackOk && seen != url
        try {
            Policy.dpm(c).setRecommendedGlobalProxy(Policy.admin(c), ProxyInfo.buildPacProxy(Uri.parse(url)))
        } catch (t: Throwable) {
            noteProxyError(c, "Android refused the system proxy (" + t.javaClass.simpleName + ")")
            return
        }
        val back = currentProxyUrl(c)
        p.edit()
            .putString("proxy_url", url)
            .putBoolean("readback_ok", back == url)
            .putString("proxy_err", "")
            .apply()
        if (changedFromOutside) {
            EventLog.add(c, Cat.SITES, "The system proxy was changed from outside. Set again.")
        } else if (stored != url) {
            EventLog.add(c, Cat.SITES, "System rules updated: $count site(s)")
        }
    }

    private fun clearProxy(c: Context) {
        val p = prefs(c)
        val stored = p.getString("proxy_url", "") ?: ""
        if (stored.isEmpty() && !currentProxyUrl(c).contains("/focaryn.pac")) return
        try {
            Policy.dpm(c).setRecommendedGlobalProxy(Policy.admin(c), null)
            p.edit().remove("proxy_url").remove("readback_ok").putString("proxy_err", "").apply()
            EventLog.add(c, Cat.SITES, "System proxy cleared")
        } catch (t: Throwable) {
            noteProxyError(c, "Could not clear the system proxy (" + t.javaClass.simpleName + ")")
        }
    }

    // ---------------------------------------------------------------- browser policy

    @Volatile
    private var table: List<PolicyBrowser>? = null

    private fun policyTable(c: Context): List<PolicyBrowser> {
        table?.let { return it }
        val parsed = try {
            BrowserTable.parse(c.assets.open("browsers.json").bufferedReader().use { it.readText() })
        } catch (_: Throwable) {
            emptyList()
        }
        table = parsed
        return parsed
    }

    private fun installed(pm: PackageManager, pkg: String): Boolean = try {
        pm.getApplicationInfo(pkg, 0)
        true
    } catch (_: Throwable) {
        false
    }

    private fun bundleFor(b: PolicyBrowser, domains: List<String>): Bundle {
        val out = Bundle()
        if (domains.isEmpty()) return out
        if (b.format == "json") out.putString(b.key, JSONArray(domains).toString())
        else out.putStringArray(b.key, domains.toTypedArray())
        return out
    }

    private fun sameBundle(a: Bundle, b: Bundle): Boolean {
        if (a.keySet() != b.keySet()) return false
        for (k in b.keySet()) {
            @Suppress("DEPRECATION")
            val x = a.get(k)
            @Suppress("DEPRECATION")
            val y = b.get(k)
            val same = if (x is Array<*> && y is Array<*>) x.contentEquals(y) else x == y
            if (!same) return false
        }
        return true
    }

    private fun applyPolicy(c: Context, domains: List<String>) {
        val p = prefs(c)
        val written = HashSet(p.getStringSet("policy_pkgs", emptySet()) ?: emptySet())
        val d = Policy.dpm(c)
        val a = Policy.admin(c)
        val pm = c.packageManager
        val list = domains.take(MAX_POLICY)
        for (b in policyTable(c)) {
            if (!installed(pm, b.pkg)) continue
            if (list.isEmpty() && b.pkg !in written) continue
            val want = bundleFor(b, list)
            val have = try {
                d.getApplicationRestrictions(a, b.pkg)
            } catch (_: Throwable) {
                Bundle()
            }
            if (sameBundle(have, want)) continue
            try {
                d.setApplicationRestrictions(a, b.pkg, want)
                if (list.isEmpty()) {
                    written.remove(b.pkg)
                    EventLog.add(c, Cat.SITES, "Browser policy cleared for ${b.pkg}")
                } else {
                    written.add(b.pkg)
                    EventLog.add(c, Cat.SITES, "Browser policy written for ${b.pkg}: ${list.size} site(s)")
                }
            } catch (t: Throwable) {
                EventLog.add(c, Cat.SITES, "Browser policy for ${b.pkg} failed (" + t.javaClass.simpleName + ")")
            }
        }
        p.edit().putStringSet("policy_pkgs", written).apply()
    }

    // ---------------------------------------------------------------- browsers and coverage

    private fun coverageOf(c: Context, pkg: String, version: String): Cover {
        return try {
            Db.get(c).readableDatabase.rawQuery(
                "SELECT version, covered FROM browsers WHERE pkg = ?", arrayOf(pkg),
            ).use { cur ->
                if (!cur.moveToFirst() || cur.getString(0) != version) Cover.UNTESTED
                else if (cur.getInt(1) == 1) Cover.COVERED else Cover.NOT_COVERED
            }
        } catch (_: Throwable) {
            Cover.UNTESTED
        }
    }

    private fun saveCoverage(c: Context, pkg: String, version: String, covered: Boolean) {
        guard {
            val v = ContentValues().apply {
                put("pkg", pkg)
                put("version", version)
                put("covered", if (covered) 1 else 0)
                put("tested_at", System.currentTimeMillis())
            }
            Db.get(c).writableDatabase.insertWithOnConflict("browsers", null, v, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun versionOf(pm: PackageManager, pkg: String): String = try {
        val pi = pm.getPackageInfo(pkg, 0)
        (pi.versionName ?: "") + "#" + pi.longVersionCode
    } catch (_: Throwable) {
        ""
    }

    /** The package names of the installed browsers, for Browser watch. */
    fun browserPackages(c: Context): Set<String> {
        val pm = c.packageManager
        val out = HashSet<String>()
        for (url in listOf("https://example.com/", "http://example.com/")) {
            val probe = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
            val found = try {
                pm.queryIntentActivities(probe, PackageManager.MATCH_ALL)
            } catch (_: Throwable) {
                emptyList()
            }
            for (ri in found) ri.activityInfo?.packageName?.let { out.add(it) }
        }
        out.remove(c.packageName)
        return out
    }

    /**
     * For the list on screen only: apps that open any web address, as Android's own "default browser"
     * rule does. Players and download apps that only take some links are left out. Blocking and
     * watching still use [browserPackages], which stays wide.
     */
    fun realBrowsers(c: Context): Set<String> {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE)
        val found = try {
            c.packageManager.queryIntentActivities(probe, PackageManager.MATCH_ALL or PackageManager.GET_RESOLVED_FILTER)
        } catch (_: Throwable) {
            emptyList()
        }
        val out = HashSet<String>()
        for (ri in found) {
            val f = ri.filter
            if (f == null || (f.countDataAuthorities() == 0 && f.countDataPaths() == 0)) {
                ri.activityInfo?.packageName?.let { out.add(it) }
            }
        }
        out.remove(c.packageName)
        return if (out.isEmpty()) browserPackages(c) else out
    }

    /** Browsers that block the locked sites by themselves, so Browser watch has nothing to do there. */
    fun leftAlone(c: Context): Set<String> {
        if (AppSettings.get(c).siteMethod == SiteMethod.OFF) return emptySet()
        val p = prefs(c)
        val written = p.getStringSet("policy_pkgs", emptySet()) ?: emptySet()
        val proxyOn = !p.getString("proxy_url", "").isNullOrEmpty() && p.getString("proxy_err", "").isNullOrEmpty()
        val pm = c.packageManager
        val all = browserPackages(c)
        val covered = all.filter { coverageOf(c, it, versionOf(pm, it)) == Cover.COVERED }
        return all.filter { WatchRules.leftAlone(it, written, covered, proxyOn) }.toSet()
    }

    /** Every app that can open an https link, minus Focaryn itself. */
    fun browsers(c: Context): List<BrowserInfo> {
        val pm = c.packageManager
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE)
        val found = try {
            pm.queryIntentActivities(probe, PackageManager.MATCH_ALL)
        } catch (_: Throwable) {
            emptyList()
        }
        val table = policyTable(c).map { it.pkg }.toSet()
        val d = Policy.dpm(c)
        val a = Policy.admin(c)
        val out = ArrayList<BrowserInfo>()
        val seen = HashSet<String>()
        for (ri in found) {
            val ai = ri.activityInfo?.applicationInfo ?: continue
            val pkg = ai.packageName
            if (pkg == c.packageName || !seen.add(pkg)) continue
            val label = try {
                pm.getApplicationLabel(ai).toString()
            } catch (_: Throwable) {
                pkg
            }
            val ver = versionOf(pm, pkg)
            val tested = coverageOf(c, pkg, ver)
            val suspended = try {
                d.isPackageSuspended(a, pkg)
            } catch (_: Throwable) {
                false
            }
            out.add(
                BrowserInfo(
                    pkg, label, ver, tested, BrowserTable.effective(tested, pkg),
                    canSuspend = !PhoneNeeds.blocked(c, pkg),
                    inPolicyTable = pkg in table,
                    suspended = suspended,
                ),
            )
        }
        return out.sortedBy { it.label.lowercase() }
    }

    /**
     * The coverage test. Turns the proxy on with a hidden test host, opens
     * it in [pkg], and waits 10 seconds for the sink to see the request. Blocks: call it off the
     * main thread. Returns one plain sentence for the screen.
     */
    fun testBrowser(ctx: Context, pkg: String): String {
        val c = ctx.applicationContext
        if (!Policy.isOwner(c)) return "Focaryn is not device owner yet, so the test cannot run."
        if (AppSettings.get(c).siteMethod != SiteMethod.FULL) {
            return "The test needs the method \"System rules plus browser policy\". Change it in Settings first."
        }
        val pm = c.packageManager
        val ver = versionOf(pm, pkg)
        val label = try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Throwable) {
            pkg
        }
        SiteSink.clearHit(Pac.TEST_HOST)
        prefs(c).edit()
            .putInt("test_boot", TrustedClock.bootCount(c))
            .putLong("test_until_el", SystemClock.elapsedRealtime() + TEST_MS)
            .apply()
        // While the test runs the guard skips every browser (a browser a schedule pauses stays paused),
        // so this sync lets the browser through; the sync after the test stops it again.
        sync(c, "coverage test", force = true)
        Thread.sleep(2500)

        val start = SystemClock.elapsedRealtime()
        try {
            val open = Intent(Intent.ACTION_VIEW, Uri.parse("http://${Pac.TEST_HOST}/"))
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            c.startActivity(open)
        } catch (_: Throwable) {
            finishTest(c)
            return "$label could not be opened for the test."
        }
        var seen = false
        while (SystemClock.elapsedRealtime() - start < 10_000L) {
            val h = SiteSink.lastHit(Pac.TEST_HOST)
            if (h != null && h >= start) {
                seen = true
                break
            }
            Thread.sleep(250)
        }
        saveCoverage(c, pkg, ver, seen)
        EventLog.add(c, Cat.SITES, "Coverage test: $label " + if (seen) "is covered" else "is NOT covered")
        finishTest(c)
        return if (seen) "$label is covered: its requests reach Focaryn." else "$label is not covered: no request reached Focaryn in 10 seconds."
    }

    private fun finishTest(c: Context) {
        prefs(c).edit().remove("test_until_el").apply()
        sync(c, "coverage test done", force = true)
    }

    // ---------------------------------------------------------------- browser guard

    /** Frees every browser the guard stopped (a package a schedule wants paused stays paused). */
    private fun unsuspendAll(c: Context) {
        val res = Suspender.clear(c, Suspender.Reason.GUARD)
        if (res.opened.isNotEmpty()) EventLog.add(c, Cat.SITES, "Browsers are no longer stopped")
    }

    private val failedLogged = HashSet<String>()

    private fun runGuard(c: Context, hasLock: Boolean) {
        val mode = AppSettings.get(c).browserGuard
        val list = browsers(c)
        val rows = list.map { BrowserRow(it.pkg, it.label, it.tested, it.canSuspend) }
        val plan = GuardPlan.decide(mode, hasLock, rows, watching = Watch.active(c), strict = PayPause.paused(c))
        val skip = if (testActive(c)) rows.map { it.pkg }.toSet() else emptySet()
        val names = list.associate { it.pkg to it.label }

        val res = Suspender.set(c, Suspender.Reason.GUARD, plan.suspend.toSet(), skip)
        for (p in res.opened) EventLog.add(c, Cat.SITES, "${names[p] ?: p} may open again")
        for (p in res.paused) EventLog.add(c, Cat.SITES, "${names[p] ?: p} is stopped: it cannot block your sites")
        for (p in res.failed) {
            if (failedLogged.add(p)) EventLog.add(c, Cat.SITES, "${names[p] ?: p} could not be stopped")
        }

        // Warnings: once a day per browser.
        val now = System.currentTimeMillis()
        for (p in plan.warn) {
            val key = "warned_$p"
            val last = prefs(c).getLong(key, 0L)
            if (now - last < 24L * 3600_000L) continue
            prefs(c).edit().putLong(key, now).apply()
            val name = names[p] ?: p
            val tested = list.firstOrNull { it.pkg == p }?.tested ?: Cover.UNTESTED
            val msg = if (tested == Cover.NOT_COVERED) "$name cannot block your locked sites. They may open there."
            else "$name may not block your locked sites (not tested). Open Focaryn, Sites, to test it."
            EventLog.add(c, Cat.SITES, msg)
            Notice.show(c, 7100 + (p.hashCode() and 0xff), "Browser warning", msg)
        }
    }

    // ---------------------------------------------------------------- for the screens

    fun status(c: Context): Status {
        val p = prefs(c)
        val method = AppSettings.get(c).siteMethod
        val active = activeItems(c)
        val stored = p.getString("proxy_url", "") ?: ""
        val readbackOk = p.getBoolean("readback_ok", true)
        val proxySet: Boolean? = when {
            stored.isEmpty() -> null
            readbackOk -> currentProxyUrl(c) == stored
            else -> true
        }
        return Status(
            method = method,
            activeItems = active.size,
            domains = activeDomains(c).size,
            sinkListening = SiteSink.isListening(),
            port = SiteSink.port(c),
            proxyUrl = stored,
            proxySet = proxySet,
            proxyError = p.getString("proxy_err", "") ?: "",
            policyPkgs = (p.getStringSet("policy_pkgs", emptySet()) ?: emptySet()).sorted(),
            suspended = Suspender.pausedByUs(c, Suspender.Reason.GUARD).sorted(),
            testing = testActive(c),
        )
    }
}
