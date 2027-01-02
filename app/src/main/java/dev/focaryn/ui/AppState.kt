package dev.focaryn.ui

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.net.TrustedClock
import dev.focaryn.watch.PayPause
import dev.focaryn.watch.Watch

/** What the screens show about the phone. Refreshed when the app comes to the front. */
class AppState(private val app: Context) {
    var deviceOwner by mutableStateOf(false)
        private set
    var secureSettings by mutableStateOf(false)
        private set
    var batteryUnrestricted by mutableStateOf(false)
        private set
    var anyLocked by mutableStateOf(false)
        private set
    var clockVerified by mutableStateOf(false)
        private set

    /** True while at least one SITE item is locked (the site settings can then only get stricter). */
    var siteLocked by mutableStateOf(false)
        private set

    /** Browser watch is switched on in Android, and whether its service is running. */
    var watchOn by mutableStateOf(false)
        private set
    var watchRunning by mutableStateOf(false)
        private set
    var payInstalled by mutableStateOf(false)
        private set
    var payChosen by mutableStateOf(false)
        private set
    var payPaused by mutableStateOf(false)
        private set
    var usageAccess by mutableStateOf(false)
        private set

    /** Bumped on every refresh so lists reload. */
    var tick by mutableIntStateOf(0)
        private set

    fun refresh() {
        try {
            val dpm = app.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            deviceOwner = dpm.isDeviceOwnerApp(app.packageName)
        } catch (_: Exception) {
            deviceOwner = false
        }
        secureSettings =
            app.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED
        try {
            val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            batteryUnrestricted = pm.isIgnoringBatteryOptimizations(app.packageName)
        } catch (_: Exception) {
            batteryUnrestricted = false
        }
        anyLocked = Items.anyLocked(app)
        siteLocked = Items.list(app, ItemKind.SITE).any { it.status == ItemStatus.LOCKED }
        clockVerified = TrustedClock.status(app).verified
        watchOn = Watch.enabled(app)
        watchRunning = Watch.active(app)
        payInstalled = PayPause.installed(app)
        payChosen = PayPause.chosen(app)
        payPaused = PayPause.paused(app)
        usageAccess = PayPause.hasUsageAccess(app)
        tick += 1
    }
}
