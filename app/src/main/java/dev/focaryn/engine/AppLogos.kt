package dev.focaryn.engine

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import dev.focaryn.Guardian
import dev.focaryn.data.ItemKind
import dev.focaryn.data.Items
import dev.focaryn.lock.ItemData
import dev.focaryn.net.Http
import dev.focaryn.resolve.Candidate
import dev.focaryn.resolve.LogoSources
import dev.focaryn.resolve.OnlineSources
import java.util.concurrent.Executors

/**
 * Gets the logo of an app item that has none, for example an app that is not on the phone. Runs in
 * the background right after adding, and once per app start for older items. Only the logo name of
 * an item is ever changed here.
 */
object AppLogos {
    /** Goes up each time a logo arrives, so the list reloads. */
    var revision by mutableIntStateOf(0)
        private set

    private val worker = Executors.newSingleThreadExecutor()
    private val tried = HashSet<String>()

    /** [hints] is package id to logo address, as the look-up just returned them. */
    fun fetch(ctx: Context, itemId: String, hints: Map<String, String> = emptyMap()) {
        val c = ctx.applicationContext
        synchronized(tried) { tried.add(itemId) }
        worker.execute {
            try {
                work(c, itemId, hints)
            } catch (_: Throwable) {
            }
        }
    }

    /** Every app item without a logo, each tried once while the app process lives. */
    fun backfill(ctx: Context) {
        val c = ctx.applicationContext
        for (i in Items.list(c, ItemKind.APP)) {
            if (synchronized(tried) { i.id in tried }) continue
            if (ItemData.fromJson(i.json).logo.isEmpty()) fetch(c, i.id)
        }
    }

    private fun download(c: Context, url: String, name: String): String {
        if (url.isEmpty()) return ""
        val bytes = Http.getBytes(url) ?: return ""
        return IconCache.saveBytes(c, name, bytes)
    }

    private fun work(c: Context, itemId: String, hints: Map<String, String>) {
        val item = Items.get(c, itemId) ?: return
        val data = ItemData.fromJson(item.json)
        if (data.logo.isNotEmpty()) return
        val rule = data.app ?: return
        val pkgs = (listOf(data.iconPkg) + rule.packages).filter { it.isNotEmpty() && OnlineSources.looksLikePackage(it) }.distinct().take(4)

        var logo = ""
        var from = ""
        // 1. The app is on the phone.
        for (p in pkgs) {
            logo = IconCache.save(c, p)
            if (logo.isNotEmpty()) {
                from = p
                break
            }
        }
        // 2. The address the look-up gave, 3. Aptoide and the Play Store by package id.
        if (logo.isEmpty()) {
            for (p in pkgs) {
                val name = IconCache.nameFor(p)
                logo = download(c, hints[p] ?: "", name)
                if (logo.isEmpty()) {
                    logo = download(c, LogoSources.parseAptoideMeta(Http.get(LogoSources.aptoideMetaUrl(p)) ?: ""), name)
                }
                if (logo.isEmpty()) {
                    logo = download(c, LogoSources.parsePlayPage(Http.getStart(LogoSources.playPageUrl(p)) ?: ""), name)
                }
                if (logo.isNotEmpty()) {
                    from = p
                    break
                }
            }
        }
        // 4. By name, for rules without a package id.
        if (logo.isEmpty()) {
            for (q in (rule.names + item.title).distinct().take(2)) {
                val found = ArrayList<Candidate>()
                found.addAll(OnlineSources.aptoide(q) ?: emptyList())
                found.addAll(OnlineSources.fdroid(q) ?: emptyList())
                val best = LogoSources.bestByName(q, found) ?: continue
                logo = download(c, best.icon, "app_" + IconCache.nameFor(itemId))
                if (logo.isNotEmpty()) break
            }
        }
        if (logo.isEmpty()) return

        // Read the item again so that nothing changed in the meantime is overwritten.
        synchronized(Guardian) {
            val now = Items.get(c, itemId) ?: return
            val d = ItemData.fromJson(now.json)
            if (d.logo.isNotEmpty()) return
            val pkg = d.iconPkg.ifEmpty { from }
            Items.update(c, now.copy(json = d.copy(logo = logo, iconPkg = pkg).toJson()))
        }
        Mirror.write(c)
        revision += 1
    }
}
