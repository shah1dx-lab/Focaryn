package dev.focaryn.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.watch.Watch

/**
 * Setup: numbered cards with copy buttons for the adb commands, each ending with the output to
 * expect, and a Check again button. The commands use this build's own package name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(state: AppState, onBack: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val pkg = ctx.packageName
    val ownerCmd = "adb shell dpm set-device-owner $pkg/dev.focaryn.AdminReceiver"
    val secureCmd = "adb shell pm grant $pkg android.permission.WRITE_SECURE_SETTINGS"

    Scaffold(
        containerColor = Focary.screen,
        topBar = {
            TopAppBar(
                title = { Text("Setup", fontWeight = FontWeight.SemiBold) },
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
            Text("Control Your Digital Space", color = c.muted, fontSize = 14.sp)

            StepCard(
                number = 1,
                title = "Clear the phone first",
                done = null,
                body = "Android only allows a device owner when the phone has no accounts, no second space, no work profile and no extra users. Remove them in Settings first.",
            )

            StepCard(
                number = 2,
                title = "Make Focaryn the device owner",
                done = state.deviceOwner,
                body = "Run this in Termux with wireless debugging connected. Device owner is what lets Focaryn block apps and settings.",
                command = ownerCmd,
                expect = "Success: Device owner set to package ... (it names this app)",
                helpId = "setup.owner",
            )

            StepCard(
                number = 3,
                title = "Allow it to close wireless debugging",
                done = state.secureSettings,
                body = "One permission, given once. It lets Focaryn switch wireless debugging off after Shizuku has started, and keep Browser watch switched on.",
                command = secureCmd,
                expect = "Nothing is printed when it works",
                helpId = "perm.secure",
            )

            StepCard(
                number = 4,
                title = "Keep Focaryn awake",
                done = state.batteryUnrestricted,
                body = "Tap the button and choose Allow. Without it, Android may put Focaryn to sleep and pause the lock.",
                helpId = "perm.battery",
                actionLabel = "Allow unrestricted battery",
                onAction = {
                    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))
                    try {
                        ctx.startActivity(direct)
                    } catch (_: ActivityNotFoundException) {
                        try {
                            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        } catch (_: Exception) {
                        }
                    }
                },
            )

            StepCard(
                number = 5,
                title = "Turn on Browser watch",
                done = state.watchOn,
                body = "Blocks your locked sites inside every browser, Firefox too. Focaryn only sees web browsers. " +
                    "If the button opens Android's list instead, tap Focaryn Browser watch and switch it on. " +
                    "If Android says it is restricted, open App info, tap the three dots, then Allow restricted settings.",
                helpId = "watch.what",
                actionLabel = if (state.watchOn) null else "Turn on Browser watch",
                onAction = {
                    if (!Watch.turnOn(ctx)) Watch.openSettings(ctx)
                    state.refresh()
                },
                secondLabel = if (state.watchOn) null else "Open App info",
                onSecond = { Watch.openAppInfo(ctx) },
            )

            WithHelp("setup.check") { PrimaryButton("Check again", onClick = { state.refresh() }) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StepCard(
    number: Int,
    title: String,
    done: Boolean?,
    body: String,
    command: String? = null,
    expect: String? = null,
    helpId: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondLabel: String? = null,
    onSecond: (() -> Unit)? = null,
) {
    val c = Focary.colors
    val clipboard = LocalClipboardManager.current
    FCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$number.  $title", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (done == true) TagChip("Done", c.ok)
            if (done == false) TagChip("Not yet", c.muted)
            if (helpId != null) HelpDot(helpId)
        }
        Spacer(Modifier.height(6.dp))
        Text(body, color = c.muted, fontSize = 13.sp)
        if (command != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                command,
                color = c.text,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.background)
                    .padding(12.dp),
            )
            Spacer(Modifier.height(8.dp))
            WithHelp("setup.copy") {
                SecondaryButton("Copy the command", onClick = { clipboard.setText(AnnotatedString(command)) })
            }
        }
        if (expect != null) {
            Spacer(Modifier.height(6.dp))
            Row {
                Text("Expect: ", color = c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(expect, color = c.muted, fontSize = 12.sp)
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(10.dp))
            SecondaryButton(actionLabel, onClick = onAction)
        }
        if (secondLabel != null && onSecond != null) {
            Spacer(Modifier.height(6.dp))
            SecondaryButton(secondLabel, onClick = onSecond)
        }
    }
}
