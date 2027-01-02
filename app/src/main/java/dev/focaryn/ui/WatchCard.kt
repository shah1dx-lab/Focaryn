package dev.focaryn.ui

import androidx.compose.material3.Switch
import android.content.Intent
import android.provider.Settings
import dev.focaryn.guard
import dev.focaryn.watch.PayPause
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.watch.Watch

/** At the top of the Sites tab: whether Browser watch runs, and the button to turn it on. */
@Composable
fun WatchCard(state: AppState, onCoverage: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val on = state.watchOn
    val running = state.watchRunning
    FCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Browser watch", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TagChip(
                if (state.payPaused) "Paused for Google Pay" else if (!on) "Off" else if (running) "On" else "Not running",
                if (on && running) c.ok else c.muted,
            )
            HelpDot("watch.what")
        }
        Text(
            if (on) {
                "Your locked sites are blocked inside every browser."
            } else {
                "Turn it on to block your locked sites inside every browser, Firefox too."
            },
            color = c.muted, fontSize = 13.sp,
        )
        if (state.payPaused) {
            Spacer(Modifier.height(8.dp))
            SecondaryButton("Resume now", onClick = {
                PayPause.resume(ctx, "by you")
                state.refresh()
            })
        } else if (!on) {
            Spacer(Modifier.height(8.dp))
            WithHelp("watch.on") {
                PrimaryButton("Turn on", onClick = {
                    if (!Watch.turnOn(ctx)) Watch.openSettings(ctx)
                    state.refresh()
                })
            }
            if (!state.secureSettings) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "In the list that opens, tap Focaryn Browser watch and switch it on. If Android says the setting is restricted, open App info, tap the three dots, then Allow restricted settings.",
                    color = c.muted, fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.dp))
                WithHelp("watch.restricted") {
                    SecondaryButton("Open App info", onClick = { Watch.openAppInfo(ctx) })
                }
            }
        } else if (!state.siteLocked) {
            Spacer(Modifier.height(8.dp))
            WithHelp("watch.off") {
                SecondaryButton("Turn off", onClick = {
                    Watch.turnOff(ctx)
                    state.refresh()
                })
            }
        }
        if (state.payInstalled) PayRow(state)
        Spacer(Modifier.height(6.dp))
        CoverageRow(state, onCoverage)
    }
}

/** The switch that pauses accessibility while Google Pay is in use. */
@Composable
private fun PayRow(state: AppState) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val ready = state.secureSettings && state.usageAccess
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Pause for Google Pay", color = c.text, modifier = Modifier.weight(1f))
        HelpDot("watch.pay")
        Switch(
            checked = state.payChosen,
            enabled = ready || state.payChosen,
            onCheckedChange = {
                PayPause.setChosen(ctx, it)
                state.refresh()
            },
        )
    }
    if (!state.secureSettings) {
        Text(
            "Needs once: pm grant " + ctx.packageName + " android.permission.WRITE_SECURE_SETTINGS",
            color = c.muted, fontSize = 12.sp,
        )
    }
    if (!state.usageAccess) {
        Text("Needs usage access, so Focaryn knows when you leave Google Pay.", color = c.muted, fontSize = 12.sp)
        SecondaryButton("Allow usage access", onClick = {
            guard { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        })
    }
    if (state.payChosen && ready && !state.payPaused) {
        SecondaryButton("Open Google Pay", onClick = { PayPause.open(ctx) })
    }
}
