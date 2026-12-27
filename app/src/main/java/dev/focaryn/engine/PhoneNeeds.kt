package dev.focaryn.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import android.telecom.TelecomManager
import android.webkit.WebView

/**
 * Apps the phone needs (Floor.byId plus the roles Android reports right now: launcher, Settings,
 * dialer, keyboard, WebView provider). Never throws; a failed question only gives a smaller set.
 */
object PhoneNeeds {
    private const val TTL_MS = 5L * 60L * 1000L

    @Volatile private var cached: Set<String> = emptySet()
    @Volatile private var cachedAt = 0L

    fun blocked(ctx: Context, pkg: String): Boolean {
        if (Floor.byId(pkg) || pkg == ctx.packageName) return true
        return pkg in roles(ctx)
    }

    @Synchronized
    private fun roles(ctx: Context): Set<String> {
        val now = SystemClock.elapsedRealtime()
        if (cachedAt != 0L && now >= cachedAt && now - cachedAt < TTL_MS) return cached
        val c = ctx.applicationContext
        val out = HashSet<String>()
        val pm = c.packageManager

        try {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val def = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            if (def != null && def != "android") {
                out.add(def)
            } else {
                // Android answered with its chooser: keep every launcher.
                for (ri in pm.queryIntentActivities(home, PackageManager.MATCH_ALL)) {
                    ri.activityInfo?.packageName?.let { out.add(it) }
                }
            }
        } catch (_: Throwable) {
        }
        try {
            pm.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName?.let { out.add(it) }
        } catch (_: Throwable) {
        }
        try {
            val tm = c.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            tm.defaultDialerPackage?.let { out.add(it) }
        } catch (_: Throwable) {
        }
        try {
            val ime = Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ComponentName.unflattenFromString(ime ?: "")?.packageName?.let { out.add(it) }
        } catch (_: Throwable) {
        }
        try {
            WebView.getCurrentWebViewPackage()?.packageName?.let { out.add(it) }
        } catch (_: Throwable) {
        }

        cached = out
        cachedAt = now
        return out
    }
}
