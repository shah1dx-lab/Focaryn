package dev.focaryn

import dev.focaryn.engine.BlockLines
import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.UserManager
import dev.focaryn.data.AppSettings
import dev.focaryn.data.DebugMode
import dev.focaryn.sleep.SleepEngine

/** Everything we ask Android (as Device Owner) to enforce. Re-applied on every tick while locked. */
object Policy {
    fun dpm(ctx: Context): DevicePolicyManager =
        ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    fun admin(ctx: Context): ComponentName = ComponentName(ctx, AdminReceiver::class.java)

    fun isOwner(ctx: Context): Boolean = try {
        dpm(ctx).isDeviceOwnerApp(ctx.packageName)
    } catch (_: Throwable) {
        false
    }

    // Closing the "install it somewhere we cannot see" doors. Work profiles (Shelter, Island),
    // extra users, clone and private spaces each have their own app list that we do not sweep.
    // "no_config_credentials" stops a certificate of your own being used to fake drand answers.
    private val RESTRICTIONS = listOf(
        UserManager.DISALLOW_ADD_USER,
        UserManager.DISALLOW_ADD_MANAGED_PROFILE,
        "no_add_clone_profile",
        "no_add_private_profile",
        UserManager.DISALLOW_CONFIG_CREDENTIALS,
    )

    private val SLEEP_RESTRICTIONS = listOf(
        UserManager.DISALLOW_SAFE_BOOT,
        UserManager.DISALLOW_CONFIG_DATE_TIME,
    )

    /** Switch the protections on. Factory reset is never blocked: it is the emergency exit. */
    fun apply(ctx: Context) {
        if (!isOwner(ctx)) return
        val d = dpm(ctx)
        val a = admin(ctx)
        val me = ctx.packageName

        // Our own app: cannot be uninstalled, and Settings cannot force-stop it or clear its data.
        // Whether a shell-level "am force-stop" is also stopped depends on the phone, so it is checked there.
        guard { d.setUninstallBlocked(a, me, true) }
        guard { d.setUserControlDisabledPackages(a, listOf(me)) }

        for (r in RESTRICTIONS) guard { d.addUserRestriction(a, r) }
        guard { d.setShortSupportMessage(a, BlockLines.today()) }

        // Debugging: only "Always blocked" is a plain restriction. The Shizuku window switches
        // wireless debugging off by itself and never uses this restriction.
        if (AppSettings.get(ctx).debugMode == DebugMode.ALWAYS || SleepEngine.nightRunning(ctx)) {
            guard { d.addUserRestriction(a, UserManager.DISALLOW_DEBUGGING_FEATURES) }
        } else {
            guard { d.clearUserRestriction(a, UserManager.DISALLOW_DEBUGGING_FEATURES) }
        }

        // Sleep mode: no safe mode, and no changing the clock to jump to morning.
        if (SleepEngine.active(ctx)) {
            guard { d.addUserRestriction(a, UserManager.DISALLOW_SAFE_BOOT) }
            guard { d.addUserRestriction(a, UserManager.DISALLOW_CONFIG_DATE_TIME) }
            guard { d.setAutoTimeEnabled(a, true) }
        } else {
            for (r in SLEEP_RESTRICTIONS) guard { d.clearUserRestriction(a, r) }
        }

        guard {
            d.setPermissionGrantState(
                a, me, Manifest.permission.POST_NOTIFICATIONS,
                DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED,
            )
        }
    }

    /** Undo everything. Called when the last lock has ended. Device owner status is kept (idle). */
    fun clear(ctx: Context) {
        if (!isOwner(ctx)) return
        val d = dpm(ctx)
        val a = admin(ctx)
        for (r in RESTRICTIONS + SLEEP_RESTRICTIONS + UserManager.DISALLOW_DEBUGGING_FEATURES) {
            guard { d.clearUserRestriction(a, r) }
        }
        guard { d.setShortSupportMessage(a, null) }
        guard { d.setUserControlDisabledPackages(a, emptyList()) }
        guard { d.setUninstallBlocked(a, ctx.packageName, false) }
    }
}
