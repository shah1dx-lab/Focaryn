package dev.focaryn.engine

/**
 * The "phone needs it" list. Nothing is protected for its own sake: Brave,
 * Chrome, Shizuku and every other app can be locked. Only apps whose loss would make the phone
 * unusable, or would lock Focaryn itself, are kept. Roles (launcher, dialer, keyboard, WebView) are
 * asked from Android at run time in PhoneNeeds. This file is pure so it can be unit tested.
 */
object Floor {
    private val EXACT = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.providers.settings",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
    )

    /** Focaryn itself (dev.focaryn). */
    private const val SELF_PREFIX = "dev.focaryn"

    fun byId(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p in EXACT || p.startsWith(SELF_PREFIX)
    }

    /** A yellow warning for apps that can be locked but that Focaryn itself leans on, or null. */
    fun warnFor(pkg: String): String? {
        val p = pkg.lowercase()
        return when {
            p.startsWith("moe.shizuku.") ->
                "Shizuku is how Focaryn closes wireless debugging. If you lock it, that can stop working."
            p == "com.google.android.gms" || p == "com.google.android.gsf" ->
                "Google Play services. Many apps stop working without it."
            else -> null
        }
    }
}
