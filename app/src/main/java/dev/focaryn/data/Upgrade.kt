package dev.focaryn.data

import android.content.Context

/**
 * Runs once after every install or update. An update keeps everything that is stored (items, locks,
 * settings, the log), so this only does two things: runs the one-time data steps of the versions that
 * were skipped, and writes one line to the log. Nothing here ever deletes or rewrites an item.
 *
 * To change stored data in a later release, add a step to [STEPS] with that release's versionCode.
 * A step must be safe to run on a fresh install and safe to run twice.
 */
object Upgrade {
    private const val KEY = "app_version_code"

    /** versionCode to the step that belongs to it. Empty so far: nothing had to be changed yet. */
    private val STEPS: List<Pair<Int, (Context) -> Unit>> = emptyList()

    fun run(ctx: Context, versionCode: Int, versionName: String) {
        val app = ctx.applicationContext ?: ctx
        val p = Db.deviceContext(app).getSharedPreferences("focaryn_app", Context.MODE_PRIVATE)
        val saved = p.getInt(KEY, 0)
        val kind = UpgradeRules.kind(saved, versionCode)
        if (kind == UpgradeRules.Kind.SAME) return

        for (code in UpgradeRules.due(saved, versionCode, STEPS.map { it.first })) {
            STEPS.filter { it.first == code }.forEach { it.second(app) }
        }
        // The new number is written only after the steps ran, so a step that was cut short runs again.
        p.edit().putInt(KEY, versionCode).commit()

        val kept = Items.count(app)
        val text = when (kind) {
            UpgradeRules.Kind.UPDATED -> "Focaryn was updated to $versionName. All $kept items and settings were kept"
            UpgradeRules.Kind.OLDER -> "Focaryn now runs an older version ($versionName). Items and settings were kept"
            else -> "Focaryn $versionName is installed"
        }
        EventLog.add(app, Cat.SYSTEM, text)
    }
}
