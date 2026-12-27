package dev.focaryn.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.data.Item
import dev.focaryn.data.ItemKind
import dev.focaryn.engine.ScheduleEngine
import dev.focaryn.lock.Lock
import dev.focaryn.lock.LockRules
import dev.focaryn.lock.ScheduleRule
import dev.focaryn.net.TrustedClock
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Change a locked schedule (only on its change day; the engine checks again when saving). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleEditSheet(item: Item, lock: Lock, state: AppState, onDismiss: () -> Unit, onDone: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val draft = remember { ScheduleDraft(lock.schedule) }
    val zoneId = remember { ZoneId.systemDefault().id }
    val nowDrand = remember(state.tick) { TrustedClock.nowMs(ctx, allowBackup = false) }
    var word by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    val problem: String? = when {
        nowDrand == null -> "The clock is not verified yet."
        !LockRules.canEditSchedule(lock, nowDrand) -> lock.schedule?.let { ScheduleRule.changeLine(it, nowDrand) } ?: "This schedule cannot be changed."
        else -> ScheduleRule.problem(draft.toSchedule(zoneId, 0L))
    }
    val canSave = problem == null && LockRules.confirmOk(word, dev.focaryn.lock.LockType.SCHEDULE) && !busy

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Text("Change the schedule of " + item.title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            ScheduleForm(draft, nowDrand, zoneId, item.kind == ItemKind.SITE, item.title, "Will be saved.")
            if (problem != null) Text(problem, color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            if (message.isNotEmpty()) Text(message, color = c.permanent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            Text("Type LOCK to confirm", color = c.text, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = word, onValueChange = { word = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), colors = lockFieldColors(),
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(if (busy) "Saving..." else "Save changes", enabled = canSave, modifier = Modifier.fillMaxWidth(), onClick = {
                busy = true
                message = ""
                scope.launch {
                    val err = withContext(Dispatchers.IO) { ScheduleEngine.saveEdit(ctx, item.id, draft.toSchedule(zoneId, 0L)) }
                    busy = false
                    if (err.isEmpty()) onDone() else message = err
                }
            })
        }
    }
}
