package dev.focaryn.sleep

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.provider.AlarmClock
import dev.focaryn.engine.Sites
import dev.focaryn.guard

/**
 * The apps allowed to ring on the lock screen: the phone's own clock, plus the ones the person ticked.
 * Every query also matches apps that cannot run before the first PIN after a restart, so the list is
 * the same before and after it.
 */
object SleepAlarms {
    private const val BOOT = PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE

    private fun handlers(c: Context): Set<String> {
        val out = LinkedHashSet<String>()
        for (action in listOf(AlarmClock.ACTION_SHOW_ALARMS, AlarmClock.ACTION_SET_ALARM)) {
            guard {
                c.packageManager.queryIntentActivities(Intent(action), BOOT)
                    .forEach { out.add(it.activityInfo.packageName) }
            }
        }
        out.remove("com.android.settings")
        out.remove(c.packageName)
        return out
    }

    private fun info(c: Context, pkg: String): ApplicationInfo? = try {
        c.packageManager.getApplicationInfo(pkg, BOOT)
    } catch (_: Throwable) {
        null
    }

    fun installed(c: Context, pkg: String): Boolean = info(c, pkg) != null

    /** The clock that came with the phone. Always allowed. */
    fun systemClocks(c: Context): Set<String> =
        handlers(c).filter { ((info(c, it)?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0 }.toSet()

    /** The app that set the phone's next alarm, or null. */
    fun nextAlarmApp(c: Context): String? = try {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.nextAlarmClock?.showIntent?.creatorPackage?.takeIf { it != c.packageName && it != "com.android.settings" }
    } catch (_: Throwable) {
        null
    }

    /** What Focaryn allowed before there was a list to tick. Kept for a Sleep mode that was already on. */
    private fun guessed(c: Context): Set<String> = handlers(c) + setOfNotNull(nextAlarmApp(c))

    /** The ticked apps: the saved list, or the old guess when Sleep is on and nothing was ticked yet. */
    fun ticked(c: Context): Set<String> =
        SleepStore.alarmApps(c) ?: if (SleepStore.enabled(c)) guessed(c) else emptySet()

    /** Everything that may open at night for alarms. */
    fun allowed(c: Context): Set<String> = systemClocks(c) + ticked(c).filter { installed(c, it) }

    /** Apps to show in the list: the clocks, likely alarm apps, and whatever is ticked already. */
    fun offered(c: Context): Set<String> {
        val pm = c.packageManager
        val handlers = handlers(c)
        val next = nextAlarmApp(c)
        val browsers = try {
            Sites.realBrowsers(c)
        } catch (_: Throwable) {
            emptySet()
        }
        val out = LinkedHashSet<String>()
        out.addAll(systemClocks(c))
        out.addAll(ticked(c).filter { installed(c, it) })
        val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }.toSet() - c.packageName
        for (pkg in launchable) {
            val p: PackageInfo = try {
                pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
            } catch (_: Throwable) {
                continue
            }
            val asked = p.requestedPermissions?.map { it.substringAfterLast('.') }?.toSet() ?: emptySet()
            val app = p.applicationInfo ?: continue
            val media = app.category == ApplicationInfo.CATEGORY_VIDEO || app.category == ApplicationInfo.CATEGORY_AUDIO ||
                app.category == ApplicationInfo.CATEGORY_GAME || app.category == ApplicationInfo.CATEGORY_SOCIAL
            val offer = AlarmPick.offer(
                name = pkg + " " + pm.getApplicationLabel(app),
                alarmIntent = pkg in handlers,
                nextAlarm = pkg == next,
                exactAlarm = "USE_EXACT_ALARM" in asked || "SCHEDULE_EXACT_ALARM" in asked,
                fullScreen = "USE_FULL_SCREEN_INTENT" in asked,
                browser = pkg in browsers,
                media = media,
            )
            if (offer) out.add(pkg)
        }
        return out
    }

    fun label(c: Context, pkg: String): String = try {
        c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, BOOT)).toString()
    } catch (_: Throwable) {
        pkg
    }
}
