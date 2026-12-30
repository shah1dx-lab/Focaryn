package dev.focaryn.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.data.AppSettings
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.data.Item
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.engine.Apps
import dev.focaryn.engine.AppLogos
import dev.focaryn.engine.IconCache
import dev.focaryn.engine.Mirror
import dev.focaryn.lock.ItemData
import dev.focaryn.resolve.AppResolver
import dev.focaryn.resolve.Line
import dev.focaryn.resolve.LineKind
import dev.focaryn.resolve.OnlineSources
import dev.focaryn.resolve.RuleBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private enum class Phase { ENTER, LOADING, PREVIEW }

/**
 * The add box for apps: one text field, one preview, one confirmation.
 * Confirm creates a Draft item. Nothing is enforced until the item is locked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAppSheet(onDismiss: () -> Unit, onAdded: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { AppSettings.get(ctx) }

    var typed by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf(Phase.ENTER) }
    var lines by remember { mutableStateOf<List<Line>>(emptyList()) }
    var notes by remember { mutableStateOf<List<String>>(emptyList()) }
    var removeNow by remember { mutableStateOf<Apps.Preview?>(null) }
    var saving by remember { mutableStateOf(false) }
    val ticks = remember { mutableStateMapOf<String, Boolean>() }

    val rule = RuleBuilder.toRule(lines, ticks)

    LaunchedEffect(rule, phase) {
        if (phase == Phase.PREVIEW) {
            removeNow = null
            removeNow = if (rule.isEmpty()) Apps.Preview(emptyList(), emptyList(), emptyList()) else withContext(Dispatchers.IO) { Apps.preview(ctx, rule) }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Add an app", color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                HelpDot("apps.add")
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = typed,
                onValueChange = {
                    typed = it
                    if (phase != Phase.ENTER) {
                        phase = Phase.ENTER
                        lines = emptyList()
                    }
                },
                label = { Text("App name or package id") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = c.text,
                    unfocusedTextColor = c.text,
                    focusedBorderColor = c.accent,
                    unfocusedBorderColor = c.outline,
                    focusedLabelColor = c.accent,
                    unfocusedLabelColor = c.muted,
                    cursorColor = c.accent,
                ),
            )
            Text("Examples: Tor Browser, orbot, org.torproject.torbrowser", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                WithHelp("apps.add") {
                    PrimaryButton("Find", enabled = typed.isNotBlank() && phase != Phase.LOADING, onClick = {
                        phase = Phase.LOADING
                        val q = typed.trim()
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                val resolved = AppResolver.resolve(ctx, q, settings.onlineNames)
                                resolved to RuleBuilder.build(ctx, q, resolved.candidates)
                            }
                            notes = result.first.notes
                            lines = result.second
                            ticks.clear()
                            phase = Phase.PREVIEW
                        }
                    })
                }
            }

            if (phase == Phase.LOADING) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Looking it up...", color = c.muted)
                }
            }

            if (phase == Phase.PREVIEW) {
                Spacer(Modifier.height(16.dp))
                if (lines.none { it.kind == LineKind.PACKAGE }) {
                    Text("No app with that name was found. You can still block the name.", color = c.muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                }
                Group("Apps", lines.filter { it.kind == LineKind.PACKAGE }, ticks)
                Group("Same family", lines.filter { it.kind == LineKind.FAMILY }, ticks)
                Group("Names", lines.filter { it.kind == LineKind.NAME }, ticks)
                Group("Signing key", lines.filter { it.kind == LineKind.SIGNER }, ticks)
                for (n in notes) Text(n, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))

                Spacer(Modifier.height(12.dp))
                val rn = removeNow
                Text("On this phone right now", color = c.text, fontWeight = FontWeight.SemiBold)
                if (rn == null) {
                    Text("Checking...", color = c.muted, fontSize = 13.sp)
                } else {
                    Text(
                        if (rn.lock.isEmpty()) "Nothing would be locked." else "Would be locked now: " + rn.lock.joinToString(", "),
                        color = if (rn.lock.isEmpty()) c.muted else c.text,
                        fontSize = 13.sp,
                    )
                    if (rn.keep.isNotEmpty()) {
                        Text("Kept, the phone needs it: " + rn.keep.joinToString(", "), color = c.muted, fontSize = 12.sp)
                    }
                    for (w in rn.warn) Text(w, color = c.date, fontSize = 12.sp)
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton(
                        if (saving) "Adding..." else "Add as draft",
                        enabled = !rule.isEmpty() && !saving,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            saving = true
                            scope.launch {
                                withContext(Dispatchers.IO) { saveDraft(ctx, typed.trim(), lines, ticks) }
                                onAdded()
                            }
                        },
                    )
                    HelpDot("add.draft")
                }
                Text("A draft blocks nothing yet. You choose the lock next.", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }

            if (phase != Phase.LOADING) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = typed.isNotBlank(),
                        onClick = {
                            val q = typed.trim()
                            scope.launch {
                                val built = withContext(Dispatchers.IO) { exactLines(ctx, q) }
                                lines = built
                                notes = emptyList()
                                ticks.clear()
                                phase = Phase.PREVIEW
                            }
                        },
                    ) { Text("Block exactly what I typed", color = if (typed.isNotBlank()) c.accent else c.muted) }
                    HelpDot("add.exact")
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, lines: List<Line>, ticks: MutableMap<String, Boolean>) {
    if (lines.isEmpty()) return
    val c = Focary.colors
    Text(title, color = c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
    for (l in lines) {
        val on = l.enabled && (ticks[l.id] ?: l.ticked)
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
            Checkbox(
                checked = on,
                enabled = l.enabled,
                onCheckedChange = { ticks[l.id] = it },
                colors = CheckboxDefaults.colors(
                    checkedColor = c.accent,
                    uncheckedColor = c.muted,
                    checkmarkColor = c.onAccent,
                    disabledUncheckedColor = c.outline,
                ),
            )
            Column(modifier = Modifier.weight(1f).padding(top = 12.dp)) {
                Text(l.title, color = if (l.enabled) c.text else c.muted, fontSize = 14.sp)
                if (l.note.isNotEmpty()) Text(l.note, color = c.muted, fontSize = 12.sp)
            }
        }
    }
}

/** "Block exactly what I typed": no look-ups, the rule is built from the text alone. */
private fun exactLines(ctx: android.content.Context, typed: String): List<Line> {
    val r = RuleBuilder.exact(typed)
    val out = ArrayList<Line>()
    for (p in r.packages) {
        val installed = try {
            ctx.packageManager.getApplicationInfo(p, android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES)
            true
        } catch (_: Throwable) {
            false
        }
        out.add(Line("pkg:$p", LineKind.PACKAGE, p, p, "Exactly what you typed", true, !dev.focaryn.engine.Floor.byId(p), installed))
    }
    for (n in r.names) {
        out.add(Line("name:" + n.lowercase(), LineKind.NAME, n, "Name \"$n\"", "Exactly what you typed. Whole words only.", true))
    }
    return out
}

private fun saveDraft(ctx: android.content.Context, typed: String, lines: List<Line>, ticks: Map<String, Boolean>) {
    val rule = RuleBuilder.toRule(lines, ticks)
    if (rule.isEmpty()) return
    val title = RuleBuilder.title(typed, lines, ticks)
    val picked = lines.filter { it.kind == LineKind.PACKAGE && it.enabled && (ticks[it.id] ?: it.ticked) }
    // The logo comes from an installed pick when there is one.
    val iconPkg = (picked.firstOrNull { it.installed } ?: picked.firstOrNull())?.value ?: ""
    val logo = if (iconPkg.isNotEmpty()) IconCache.save(ctx, iconPkg) else ""
    val id = UUID.randomUUID().toString()
    val data = ItemData(app = rule, iconPkg = iconPkg, logo = logo)
    val ok = Items.insert(ctx, Item(id, ItemKind.APP, title, ItemStatus.DRAFT, data.toJson(), System.currentTimeMillis()))
    if (ok) {
        EventLog.add(ctx, Cat.APPS, "Added $title as a draft", id)
        Mirror.write(ctx)
        // Not on the phone: fetch the logo now, in the background.
        if (logo.isEmpty()) AppLogos.fetch(ctx, id, lines.filter { it.iconUrl.isNotEmpty() }.associate { it.value to it.iconUrl })
    }
}
