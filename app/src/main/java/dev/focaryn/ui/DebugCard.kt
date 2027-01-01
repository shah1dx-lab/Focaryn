package dev.focaryn.ui

import androidx.compose.material3.Switch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.data.AppSettings
import dev.focaryn.data.DebugMode
import dev.focaryn.engine.Strict

private fun modeNote(m: DebugMode): String = when (m) {
    DebugMode.OFF -> "Debugging is left alone."
    DebugMode.WINDOW -> "Closes wireless debugging after Shizuku starts. Recommended."
    DebugMode.ALWAYS -> "Debugging is blocked completely. Shizuku cannot be started after a reboot."
}

/** The Debugging protection card in Settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugCard(state: AppState, settings: AppSettings) {
    val c = Focary.colors
    val locked = state.anyLocked
    var mode by remember { mutableStateOf(settings.debugMode) }
    var shizuku by remember { mutableStateOf(settings.useShizuku) }
    // Switching Shizuku off also ends the window, which loosens things: not while something is locked.
    val canHide = mode != DebugMode.WINDOW || Strict.mode(mode, DebugMode.OFF, locked)
    var closeAfter by remember { mutableStateOf(settings.closeAfterMin) }
    var grace by remember { mutableStateOf(settings.graceSec) }
    var windows by remember { mutableStateOf(settings.windowsPerBoot) }
    var within by remember { mutableStateOf(settings.openWithinMin) }

    FCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("I use Shizuku", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            HelpDot("debug.shizuku")
            Switch(
                checked = shizuku,
                enabled = !shizuku || canHide,
                onCheckedChange = { on ->
                    shizuku = on
                    settings.useShizuku = on
                    if (!on && mode == DebugMode.WINDOW) {
                        mode = DebugMode.OFF
                        settings.debugMode = DebugMode.OFF
                        state.refresh()
                    }
                },
            )
        }
        if (!shizuku) return@FCard
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Debugging protection", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            HelpDot("debug.mode")
        }
        for (m in DebugMode.values()) {
            val ok = Strict.mode(mode, m, locked)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = ok) {
                        mode = m
                        settings.debugMode = m
                        state.refresh()
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = mode == m,
                    enabled = ok,
                    onClick = {
                        mode = m
                        settings.debugMode = m
                        state.refresh()
                    },
                    colors = RadioButtonDefaults.colors(selectedColor = c.accent, unselectedColor = c.muted),
                )
                androidx.compose.foundation.layout.Column {
                    Text(m.label, color = if (ok) c.text else c.muted)
                    Text(modeNote(m), color = c.muted, fontSize = 12.sp)
                }
            }
        }
        if (locked) {
            Text("Something is locked, so these can only get stricter now.", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }

        if (mode == DebugMode.WINDOW) {
            Spacer(Modifier.height(10.dp))
            ChipGroup("Close after, if Shizuku is never seen", "debug.close") {
                for (v in listOf(1, 2, 5, 10, 15, 30)) {
                    FChip("$v min", closeAfter == v, {
                        closeAfter = v
                        settings.closeAfterMin = v
                    }, enabled = Strict.closeAfterMin(closeAfter, v, locked) || closeAfter == v)
                }
            }
            ChipGroup("Wait after Shizuku starts", "debug.grace") {
                for (v in listOf(5, 10, 20, 30, 60)) {
                    FChip("$v s", grace == v, {
                        grace = v
                        settings.graceSec = v
                    }, enabled = Strict.graceSec(grace, v, locked) || grace == v)
                }
            }
            ChipGroup("Windows per reboot", "debug.windows") {
                for (v in listOf(1, 2, 3)) {
                    FChip("$v", windows == v, {
                        windows = v
                        settings.windowsPerBoot = v
                    }, enabled = Strict.windows(windows, v, locked) || windows == v)
                }
            }
            ChipGroup("Time to open it after a reboot", "debug.within") {
                for (v in listOf(0, 5, 15, 30, 60, 120)) {
                    FChip(if (v == 0) "No limit" else "$v min", within == v, {
                        within = v
                        settings.openWithinMin = v
                    }, enabled = Strict.openWithinMin(within, v, locked) || within == v)
                }
            }
            if (!state.secureSettings) {
                Text(
                    "The secure settings permission is missing, so Focaryn can only show an urgent notice. See Setup, step 3.",
                    color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipGroup(title: String, helpId: String, chips: @Composable () -> Unit) {
    val c = Focary.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        Text(title, color = c.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        HelpDot(helpId)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
}
