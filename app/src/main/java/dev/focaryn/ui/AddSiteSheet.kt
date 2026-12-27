package dev.focaryn.ui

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
import dev.focaryn.engine.Domains
import dev.focaryn.engine.Mirror
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.SiteRule
import dev.focaryn.resolve.SiteLine
import dev.focaryn.resolve.SiteLines
import dev.focaryn.resolve.SiteResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private enum class SitePhase { ENTER, LOADING, PREVIEW }

/**
 * The add box for sites: one text field, one preview, one confirmation.
 * Confirm creates a Draft item. Nothing is blocked until the item is locked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSiteSheet(onDismiss: () -> Unit, onAdded: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { AppSettings.get(ctx) }

    var typed by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf(SitePhase.ENTER) }
    var lines by remember { mutableStateOf<List<SiteLine>>(emptyList()) }
    var notes by remember { mutableStateOf<List<String>>(emptyList()) }
    var label by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var extra by remember { mutableStateOf("") }
    var extraError by remember { mutableStateOf("") }
    val ticks = remember { mutableStateMapOf<String, Boolean>() }
    val existing = remember { existingDomains(ctx) }

    val chosen = lines.filter { ticks[it.domain] ?: it.ticked }.map { it.domain }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Add a site", color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                HelpDot("sites.add")
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = typed,
                onValueChange = {
                    typed = it
                    if (phase != SitePhase.ENTER) {
                        phase = SitePhase.ENTER
                        lines = emptyList()
                        notes = emptyList()
                        label = ""
                    }
                },
                label = { Text("Site address or name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors(),
            )
            Text("Examples: reddit.com, youtube, https://x.com/home", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(12.dp))

            WithHelp("sites.add") {
                PrimaryButton("Find", enabled = typed.isNotBlank() && phase != SitePhase.LOADING, onClick = {
                    phase = SitePhase.LOADING
                    val q = typed.trim()
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { SiteResolver.resolve(ctx, q, settings.onlineNames) }
                        lines = r.lines
                        notes = r.notes
                        label = r.label
                        ticks.clear()
                        phase = SitePhase.PREVIEW
                    }
                })
            }

            if (phase == SitePhase.LOADING) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Looking it up...", color = c.muted)
                }
            }

            if (phase == SitePhase.PREVIEW) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("What will be blocked", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    HelpDot("sites.whole")
                }
                if (lines.isEmpty()) {
                    Text("Nothing was found yet. Add an address below.", color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
                for (l in lines) {
                    val on = ticks[l.domain] ?: l.ticked
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(
                            checked = on,
                            onCheckedChange = { ticks[l.domain] = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = c.accent,
                                uncheckedColor = c.muted,
                                checkmarkColor = c.onAccent,
                            ),
                        )
                        Column(modifier = Modifier.weight(1f).padding(top = 12.dp)) {
                            Text(l.title, color = c.text, fontSize = 14.sp)
                            if (l.note.isNotEmpty()) Text(l.note, color = c.muted, fontSize = 12.sp)
                            val owner = existing[l.domain]
                            if (owner != null) Text("Already on your list as $owner.", color = c.muted, fontSize = 12.sp)
                        }
                    }
                }
                for (n in notes) Text(n, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))

                Spacer(Modifier.height(12.dp))
                Text("Another address for the same item", color = c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = extra,
                        onValueChange = {
                            extra = it
                            extraError = ""
                        },
                        label = { Text("For example youtu.be") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = fieldColors(),
                    )
                    TextButton(enabled = extra.isNotBlank(), onClick = {
                        val m = SiteLines.manual(extra)
                        if (m == null) {
                            extraError = "That is not a site address."
                        } else {
                            lines = SiteLines.merge(lines, listOf(m))
                            ticks[m.domain] = true
                            extra = ""
                        }
                    }) { Text("Add", color = if (extra.isNotBlank()) c.accent else c.muted) }
                    HelpDot("sites.extra")
                }
                if (extraError.isNotEmpty()) Text(extraError, color = c.permanent, fontSize = 12.sp)

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton(
                        if (saving) "Adding..." else "Add as draft",
                        enabled = chosen.isNotEmpty() && !saving,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            saving = true
                            scope.launch {
                                withContext(Dispatchers.IO) { saveSiteDraft(ctx, label, chosen, settings.onlineLogos) }
                                onAdded()
                            }
                        },
                    )
                    HelpDot("add.draft")
                }
                Text("A draft blocks nothing yet. You choose the lock next.", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }

            if (phase != SitePhase.LOADING) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = typed.isNotBlank(),
                        onClick = {
                            val host = Domains.clean(typed)
                            if (host == null) {
                                lines = emptyList()
                                notes = listOf("That is not a site address. Type something like example.com.")
                            } else {
                                lines = listOf(SiteLine(host, host, "Exactly what you typed. This address and all its subdomains.", true, "Typed"))
                                notes = emptyList()
                            }
                            label = ""
                            ticks.clear()
                            phase = SitePhase.PREVIEW
                        },
                    ) { Text("Block exactly what I typed", color = if (typed.isNotBlank()) c.accent else c.muted) }
                    HelpDot("add.exact")
                }
            }
        }
    }
}

@Composable
private fun fieldColors() = Focary.colors.let { c ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = c.text,
        unfocusedTextColor = c.text,
        focusedBorderColor = c.accent,
        unfocusedBorderColor = c.outline,
        focusedLabelColor = c.accent,
        unfocusedLabelColor = c.muted,
        cursorColor = c.accent,
    )
}

/** Domain -> title of the site item that already has it. */
private fun existingDomains(ctx: android.content.Context): Map<String, String> {
    val out = HashMap<String, String>()
    for (i in Items.list(ctx, ItemKind.SITE)) {
        if (i.status == ItemStatus.RELEASED) continue
        for (d in ItemData.fromJson(i.json).site?.domains ?: emptyList()) out[d] = i.title
    }
    return out
}

private fun saveSiteDraft(ctx: android.content.Context, label: String, chosen: List<String>, logos: Boolean) {
    val domains = Domains.tidy(chosen)
    if (domains.isEmpty()) return
    val first = chosen.firstOrNull { it in domains } ?: domains.first()
    val title = label.ifBlank { first }
    val logo = if (logos) dev.focaryn.resolve.SiteResolver.fetchLogo(ctx, first) else ""
    val id = UUID.randomUUID().toString()
    val data = ItemData(site = SiteRule(domains), logo = logo)
    val ok = Items.insert(ctx, Item(id, ItemKind.SITE, title, ItemStatus.DRAFT, data.toJson(), System.currentTimeMillis()))
    if (ok) {
        EventLog.add(ctx, Cat.SITES, "Added $title as a draft", id)
        Mirror.write(ctx)
    }
}
