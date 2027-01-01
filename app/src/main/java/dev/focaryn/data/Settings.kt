package dev.focaryn.data

import android.content.Context
import android.content.SharedPreferences

/** Light or Dark. AMOLED black is a separate switch (AppSettings.amoled) that only applies to Dark. */
enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
}

/** How the screens look. Material is the old look; Glass is see-through cards. */
enum class UiStyle(val label: String) {
    MATERIAL("Material"),
    GLASS("Glass"),
}

/** Debugging protection. */
enum class DebugMode(val label: String) {
    OFF("Off"),
    WINDOW("Shizuku window"),
    ALWAYS("Always blocked"),
}

/** How sites are blocked. */
enum class SiteMethod(val label: String) {
    FULL("System rules plus browser policy"),
    POLICY_ONLY("Browser policy only"),
    OFF("Off"),
}

/** What to do with a browser that cannot block sites. */
enum class BrowserGuard(val label: String) {
    OFF("Nothing"),
    WARN("Warn me"),
    SUSPEND("Stop it from opening"),
}

/**
 * Settings, kept in SharedPreferences in device-protected storage. Named AppSettings so it never
 * clashes with android.provider.Settings. Tightening rules that apply once something is locked
 * ("can only be shortened") are enforced by the engine when it applies a change, not here.
 */
class AppSettings private constructor(ctx: Context) {
    private val prefs: SharedPreferences =
        Db.deviceContext(ctx).getSharedPreferences("focaryn_settings", Context.MODE_PRIVATE)

    init {
        migrate()
    }

    /** v2.1: one-time clean-up of values whose settings were removed from the screen. */
    private fun migrate() {
        if (prefs.getInt(K_VERSION, 1) >= SettingsMigration.VERSION) return
        val (theme, amoled) = SettingsMigration.theme(prefs.getString(K_THEME, null))
        prefs.edit()
            .putString(K_THEME, theme)
            .putBoolean(K_AMOLED, amoled)
            .putString(K_SITE_METHOD, SiteMethod.FULL.name)
            .putString(K_BROWSER_GUARD, BrowserGuard.SUSPEND.name)
            .putInt(K_VERSION, SettingsMigration.VERSION)
            .commit()
    }

    var theme: ThemeMode
        get() = enumOf(K_THEME, ThemeMode.DARK)
        set(v) = prefs.edit().putString(K_THEME, v.name).apply()

    /** Pure black Dark theme. Only used when [theme] is DARK. */
    var amoled: Boolean
        get() = prefs.getBoolean(K_AMOLED, true)
        set(v) = prefs.edit().putBoolean(K_AMOLED, v).apply()

    var style: UiStyle
        get() = enumOf("style", UiStyle.MATERIAL)
        set(v) = prefs.edit().putString("style", v.name).apply()

    /** Shows the Shizuku options. Until chosen, it is on for people who already use the Shizuku window. */
    var useShizuku: Boolean
        get() = prefs.getBoolean("use_shizuku", debugMode == DebugMode.WINDOW)
        set(v) = prefs.edit().putBoolean("use_shizuku", v).apply()

    /** Typed words go to public app lists to find package names. Always on; no switch any more. */
    val onlineNames: Boolean = true

    /** A site's name goes to an icon service for its logo. Always on; no switch any more. */
    val onlineLogos: Boolean = true

    /** Version of the text of the user agreement that was accepted (0 = none). */
    var agreementVersion: Int
        get() = prefs.getInt(K_AGREEMENT_V, 0)
        set(v) = prefs.edit().putInt(K_AGREEMENT_V, v).apply()

    /** Phone time (epoch millis) when the agreement was accepted. */
    var agreementAt: Long
        get() = prefs.getLong(K_AGREEMENT_AT, 0L)
        set(v) = prefs.edit().putLong(K_AGREEMENT_AT, v).apply()

    var debugMode: DebugMode
        get() = enumOf(K_DEBUG_MODE, DebugMode.OFF)
        set(v) = prefs.edit().putString(K_DEBUG_MODE, v.name).apply()

    /** If Shizuku is never seen, close wireless debugging this many minutes after it was opened. */
    var closeAfterMin: Int
        get() = prefs.getInt(K_CLOSE_AFTER, 5).coerceIn(1, 30)
        set(v) = prefs.edit().putInt(K_CLOSE_AFTER, v.coerceIn(1, 30)).apply()

    /** Seconds to wait after Shizuku is seen before closing wireless debugging. */
    var graceSec: Int
        get() = prefs.getInt(K_GRACE, 10).coerceIn(5, 60)
        set(v) = prefs.edit().putInt(K_GRACE, v.coerceIn(5, 60)).apply()

    var windowsPerBoot: Int
        get() = prefs.getInt(K_WINDOWS, 1).coerceIn(1, 3)
        set(v) = prefs.edit().putInt(K_WINDOWS, v.coerceIn(1, 3)).apply()

    /** Minutes after boot in which wireless debugging may be opened. 0 means no limit. */
    var openWithinMin: Int
        get() = prefs.getInt(K_WITHIN, 0).let { if (it == 0) 0 else it.coerceIn(5, 120) }
        set(v) = prefs.edit().putInt(K_WITHIN, if (v == 0) 0 else v.coerceIn(5, 120)).apply()

    var siteMethod: SiteMethod
        get() = enumOf(K_SITE_METHOD, SiteMethod.FULL)
        set(v) = prefs.edit().putString(K_SITE_METHOD, v.name).apply()

    var browserGuard: BrowserGuard
        get() = enumOf(K_BROWSER_GUARD, BrowserGuard.SUSPEND)
        set(v) = prefs.edit().putString(K_BROWSER_GUARD, v.name).apply()

    private inline fun <reified T : Enum<T>> enumOf(key: String, default: T): T {
        val name = prefs.getString(key, null) ?: return default
        return enumValues<T>().firstOrNull { it.name == name } ?: default
    }

    companion object {
        private const val K_THEME = "theme"
        private const val K_AMOLED = "theme_amoled"
        private const val K_VERSION = "settings_v"
        private const val K_AGREEMENT_V = "agreement_v"
        private const val K_AGREEMENT_AT = "agreement_at"
        private const val K_DEBUG_MODE = "debug_mode"
        private const val K_CLOSE_AFTER = "debug_close_after_min"
        private const val K_GRACE = "debug_grace_sec"
        private const val K_WINDOWS = "debug_windows_per_boot"
        private const val K_WITHIN = "debug_open_within_min"
        private const val K_SITE_METHOD = "site_method"
        private const val K_BROWSER_GUARD = "browser_guard"

        @Volatile
        private var instance: AppSettings? = null

        fun get(ctx: Context): AppSettings {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: AppSettings(ctx).also { instance = it }
            }
        }
    }
}
