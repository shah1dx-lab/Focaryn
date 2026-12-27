package dev.focaryn.data

/**
 * Pure helpers for the one-time settings migration (v2.1). Kept free of Android so it can be unit tested.
 * Theme names are plain strings here so this file needs no enum.
 */
object SettingsMigration {
    /** Settings version written once the v2.1 clean-up has run. */
    const val VERSION = 2

    /**
     * Old stored theme name (FOLLOW, LIGHT, DARK, AMOLED, missing or garbage) to
     * (new theme name, AMOLED switch). Follow-phone and AMOLED become Dark with AMOLED on.
     */
    fun theme(old: String?): Pair<String, Boolean> = when (old) {
        "LIGHT" -> "LIGHT" to false
        "DARK" -> "DARK" to false
        else -> "DARK" to true
    }
}
