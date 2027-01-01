package dev.focaryn.ui

import android.app.NotificationManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.Guardian
import dev.focaryn.engine.DebugEngine
import dev.focaryn.engine.DebugWindow
import dev.focaryn.engine.ScheduleEngine
import dev.focaryn.engine.Sites
import dev.focaryn.lock.Fmt
import dev.focaryn.lock.TlockBridge
import dev.focaryn.net.TrustedClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Health: every permission and capability as a green or red row, so a missing piece is visible
 * and never silent. Grey rows are facts, not problems.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(state: AppState, onBack: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    var testResult by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var engineBusy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { state.refresh() }
    val snap = remember(state.tick, bump) { DebugEngine.snapshot(ctx) }
    val clock = remember(state.tick, bump) { TrustedClock.status(ctx) }
    val tickAgo = remember(state.tick, bump) { Guardian.lastTickAgoMs(ctx) }
    val site = remember(state.tick, bump) { Sites.status(ctx) }
    val sched = remember(state.tick, bump) { ScheduleEngine.status(ctx) }
    val notifyOn = remember(state.tick, bump) { notificationsOn(ctx) }
    val engineOk = remember(state.tick, bump) { TlockBridge.cachedAvailable() }
    val engineBundle = remember(state.tick, bump) { TlockBridge.bundlePresent(ctx) }

    Scaffold(
        containerColor = Focary.screen,
        topBar = {
            TopAppBar(
                title = { Text("Health", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = c.muted)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Focary.screen,
                    scrolledContainerColor = Focary.screen,
                    titleContentColor = c.text,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FCard(modifier = Modifier.fillMaxWidth()) {
                Text("Permissions", color = c.text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row3("Device owner", state.deviceOwner, if (state.deviceOwner) "Set" else "Not set. See Setup.", "setup.owner")
                Row3("Secure settings permission", snap.secureGranted, if (snap.secureGranted) "Granted" else "Missing. See Setup, step 3.", "perm.secure")
                Row3("Battery unrestricted", state.batteryUnrestricted, if (state.batteryUnrestricted) "Yes" else "No. See Setup, step 4.", "perm.battery")
                Row3("Notifications", notifyOn, if (notifyOn) "Allowed" else "Blocked. The urgent notice would be hidden.", "health.notify")
                Row3("Clock", clock.verified, if (clock.verified) "Verified by " + (clock.source?.label ?: "drand") else "Not verified yet", "time.status")
                val ago = tickAgo
                if (!state.anyLocked && !dev.focaryn.sleep.SleepStore.enabled(LocalContext.current)) {
                    Row3("Engine", null, "Idle, nothing is locked", "health.tick")
                } else if (ago == null) {
                    Row3("Engine", false, "No pass seen since the last reboot", "health.tick")
                } else {
                    Row3("Engine", ago < 3 * 60_000L, "Last pass " + Fmt.span(ago) + " ago", "health.tick")
                }
            }

            if (dev.focaryn.data.AppSettings.get(ctx).useShizuku) {
            FCard(modifier = Modifier.fillMaxWidth()) {
                Text("Shizuku and debugging", color = c.text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row3(
                    "Shizuku",
                    null,
                    (if (snap.shizukuSeen) "Seen since reboot" else "Not seen since reboot") + ", " + (if (snap.shizukuAlive) "running now" else "not running now"),
                    "health.shizuku",
                )
                Row3("Wireless debugging", null, if (snap.wireless) "On now" else "Off now", "debug.mode")
                Row3("USB debugging", null, (if (snap.usb) "On" else "Off") + ", Developer options " + (if (snap.devOptions) "on" else "off"), "health.usb")
                val phase = snap.phase
                Row3(
                    "Window",
                    null,
                    when (phase) {
                        null -> "Not in use (needs Shizuku window mode and a lock)"
                        DebugWindow.Phase.ARMED -> "Armed, waiting for you to turn wireless debugging on"
                        DebugWindow.Phase.OPEN -> "Open"
                        DebugWindow.Phase.CLOSED -> "Closed for this reboot"
                    },
                    "debug.mode",
                )
                Row3(
                    "Device owner call",
                    null,
                    when (snap.doCall) {
                        "yes" -> "Works for closing"
                        "no" -> "Refused by Android"
                        else -> "Not tried yet"
                    },
                    "health.close",
                )
                if (snap.lastClose.isNotEmpty()) Row3("Last close", null, "Closed with the " + snap.lastClose, "health.close")

                Spacer(Modifier.height(8.dp))
                WithHelp("health.test") {
                    SecondaryButton(if (testing) "Testing..." else "Test close method", enabled = !testing, onClick = {
                        testing = true
                        scope.launch {
                            val r = withContext(Dispatchers.IO) { DebugEngine.testClose(ctx) }
                            testResult = r
                            testing = false
                            bump += 1
                        }
                    })
                }
                if (testResult.isNotEmpty()) Text(testResult, color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
            }

            FCard(modifier = Modifier.fillMaxWidth()) {
                Text("Sites", color = c.text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row3("Method", null, site.method.label + ", " + site.domains + " site(s) locked", "sites.method")
                Row3(
                    "Browser watch",
                    if (site.domains > 0) state.watchRunning else null,
                    when {
                        state.watchRunning -> "On"
                        state.watchOn -> "Switched on, but not running"
                        else -> "Off. Turn it on in the Sites tab"
                    },
                    "watch.what",
                )
                val needsProxy = site.method == dev.focaryn.data.SiteMethod.FULL && site.domains > 0
                Row3(
                    "Local site blocker",
                    if (needsProxy) site.sinkListening else null,
                    if (site.sinkListening) "Listening on 127.0.0.1:" + site.port else if (needsProxy) "Not running" else "Not needed now",
                    "health.sink",
                )
                Row3(
                    "System proxy",
                    if (needsProxy) site.proxySet == true else null,
                    when {
                        site.proxyError.isNotEmpty() -> site.proxyError
                        site.proxySet == true -> "Set"
                        site.proxySet == false -> "Android does not show our proxy"
                        else -> "Not set"
                    },
                    "health.proxy",
                )
                Row3(
                    "Browser policy",
                    null,
                    if (site.policyPkgs.isEmpty()) "Not written" else "Written for " + site.policyPkgs.joinToString(", "),
                    "health.policy",
                )
                Row3(
                    "Stopped browsers",
                    null,
                    if (site.suspended.isEmpty()) "None" else site.suspended.joinToString(", "),
                    "sites.guard",
                )
            }

            FCard(modifier = Modifier.fillMaxWidth()) {
                Text("Schedules", color = c.text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row3(
                    "Schedule locks",
                    null,
                    if (sched.items == 0) "None" else sched.items.toString() + " (" + sched.lockedNow + " locked right now)",
                    "health.schedule",
                )
                Row3(
                    "Drand clock",
                    if (sched.items == 0) null else sched.clockVerified,
                    if (sched.clockVerified) "Verified" else "Not verified: schedules stay locked",
                    "health.schedule",
                )
                Row3(
                    "Exact alarms",
                    sched.exactAlarms,
                    when (sched.exactAlarms) {
                        null -> "Not needed on this Android"
                        true -> "Allowed"
                        false -> "Not allowed: changes can come a few minutes late"
                    },
                    "health.schedule",
                )
                Row3(
                    "Paused apps",
                    if (sched.failed > 0) false else null,
                    sched.paused.toString() + (if (sched.failed > 0) ", " + sched.failed + " could not be paused" else ""),
                    "health.schedule",
                )
            }

            FCard(modifier = Modifier.fillMaxWidth()) {
                Text("Password lock", color = c.text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row3(
                    "Password lock engine",
                    if (!engineBundle) false else engineOk,
                    when {
                        !engineBundle -> "Not in this build. Hash import still works."
                        engineOk == true -> "Ready"
                        engineOk == false -> "Not available: " + TlockBridge.reason
                        else -> "Not tested yet"
                    },
                    "health.tlock",
                )
                if (engineBundle) {
                    Spacer(Modifier.height(6.dp))
                    SecondaryButton(if (engineBusy) "Testing..." else "Test the password lock", enabled = !engineBusy, onClick = {
                        engineBusy = true
                        scope.launch {
                            withContext(Dispatchers.IO) { TlockBridge.retest(ctx) }
                            engineBusy = false
                            bump += 1
                        }
                    })
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun notificationsOn(ctx: Context): Boolean = try {
    (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()
} catch (_: Throwable) {
    false
}

/** One row: a dot (green, red or grey), a label, a value and a help dot. [ok] null means a plain fact. */
@Composable
private fun Row3(label: String, ok: Boolean?, value: String, helpId: String) {
    val c = Focary.colors
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(
                    when (ok) {
                        true -> c.ok
                        false -> c.permanent
                        null -> c.muted
                    },
                ),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = c.text, fontSize = 14.sp)
            Text(value, color = c.muted, fontSize = 12.sp)
        }
        HelpDot(helpId)
    }
}
