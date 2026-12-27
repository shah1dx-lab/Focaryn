package dev.focaryn.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.Guardian
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.data.Item
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.engine.Apps
import dev.focaryn.engine.Mirror
import dev.focaryn.engine.ScheduleEngine
import dev.focaryn.lock.Fmt
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.Lock
import dev.focaryn.lock.LockRules
import dev.focaryn.lock.LockType
import dev.focaryn.lock.PasswordFlow
import dev.focaryn.lock.Schedule
import dev.focaryn.lock.ScheduleRule
import dev.focaryn.lock.TlockBridge
import dev.focaryn.lock.Verifier
import dev.focaryn.lock.TimeLine
import dev.focaryn.net.Drand
import dev.focaryn.net.TrustedClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.Calendar

/** What the lock sheet is doing. */
enum class LockMode { NEW, EXTEND, MAKE_PERMANENT }

private enum class Length(val label: String, val ms: Long) {
    H1("1 hour", 3_600_000L),
    H6("6 hours", 6 * 3_600_000L),
    H12("12 hours", 12 * 3_600_000L),
    D1("1 day", 86_400_000L),
    D7("7 days", 7 * 86_400_000L),
    D30("30 days", 30 * 86_400_000L),
    HM("Hours and minutes", 0L),
    CUSTOM("Date and time", 0L),
}

/** What the first choice on the lock sheet is. The stored lock type is derived from it and the password switch. */
private enum class Kind { PERMANENT, TIME, SCHEDULE }

private fun lockChipColor(type: LockType, c: FocaryColors) = when (type) {
    LockType.PERMANENT -> c.permanent
    LockType.DATE -> c.date
    LockType.DRAND -> c.drand
    LockType.SCHEDULE -> c.schedule
}

/** The item detail sheet: matchers, lock chip and time, and buttons by state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDetailSheet(item: Item, state: AppState, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val data = remember(item.json) { ItemData.fromJson(item.json) }
    val lock = data.lock
    val status = remember(state.tick) { TrustedClock.status(ctx) }
    var sheet by remember { mutableStateOf<LockMode?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    var endMsg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    // A schedule is judged on the drand clock only.
    val nowDrand = remember(state.tick) { TrustedClock.nowMs(ctx, allowBackup = false) }
    val shownNow = if (lock != null && lock.type == LockType.SCHEDULE) nowDrand else status.nowMs

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                if (lock != null && item.status == ItemStatus.LOCKED) TagChip(lock.type.label, lockChipColor(lock.type, c))
            }
            Spacer(Modifier.height(4.dp))
            Text(TimeLine.text(lock, item.status, shownNow, System.currentTimeMillis()), color = c.muted, fontSize = 13.sp)
            if (item.status == ItemStatus.LOCKED) {
                val ends = TimeLine.endsText(lock)
                if (ends.isNotEmpty()) Text(ends, color = c.muted, fontSize = 13.sp)
            }
            if (item.status == ItemStatus.LOCKED && lock != null && lock.type == LockType.SCHEDULE) {
                Spacer(Modifier.height(8.dp))
                val sc = lock.schedule
                if (sc == null || ScheduleRule.problem(sc) != null) {
                    Text("The schedule is damaged. The item stays locked. Only Make permanent is possible.", color = c.permanent, fontSize = 13.sp)
                } else {
                    Text("Days: " + ScheduleRule.daysText(sc.days), color = c.muted, fontSize = 13.sp)
                    Text("Hours: " + ScheduleRule.clock(sc.startMin) + " to " + ScheduleRule.clock(sc.endMin), color = c.muted, fontSize = 13.sp)
                    Text("Time zone: " + sc.zone, color = c.muted, fontSize = 13.sp)
                    val away = if (nowDrand == null) "" else ScheduleRule.daysUntilChangeDay(sc, nowDrand).let { if (it == 0) " (today)" else " (in $it days)" }
                    Text("Change day: " + ScheduleRule.dayName(sc.changeDay) + away, color = c.muted, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("What it blocks", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                HelpDot("item.rules")
            }
            val rule = data.app
            if (rule != null) {
                for (p in rule.packages) Text("App: $p", color = c.muted, fontSize = 13.sp)
                for (p in rule.prefixes) Text("Family: $p*", color = c.muted, fontSize = 13.sp)
                for (n in rule.names) Text("Name: $n", color = c.muted, fontSize = 13.sp)
                for (s in rule.signers) Text("Signing key: " + s.take(12), color = c.muted, fontSize = 13.sp)
                if (rule.learnKey) Text("Saves the signing key when a listed app first appears.", color = c.muted, fontSize = 12.sp)
            }
            val site = data.site
            if (site != null) for (d in site.domains) Text("Site: $d and its subdomains", color = c.muted, fontSize = 13.sp)

            Spacer(Modifier.height(20.dp))
            when (item.status) {
                ItemStatus.DRAFT -> Row(verticalAlignment = Alignment.CenterVertically) {
                    WithHelp("item.lock") { PrimaryButton("Lock", onClick = { sheet = LockMode.NEW }) }
                    Spacer(Modifier.padding(start = 12.dp))
                    WithHelp("item.remove") { SecondaryButton("Remove", onClick = { confirmRemove = true }) }
                }
                ItemStatus.LOCKED -> {
                    if (lock != null && lock.type == LockType.DRAND) {
                        WithHelp("reveal.release") { PrimaryButton("Reveal and release", onClick = { reveal = true }) }
                        Spacer(Modifier.height(8.dp))
                        if (lock.ciphertext.isNotEmpty()) {
                            SaveFileButton(item.title, lock)
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    if (lock != null && lock.type == LockType.SCHEDULE) {
                        val canEdit = LockRules.canEditSchedule(lock, nowDrand)
                        WithHelp("sched.edit") { SecondaryButton("Change schedule", enabled = canEdit, onClick = { editing = true }) }
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("End schedule", enabled = canEdit, onClick = { confirmEnd = true })
                        if (!canEdit) {
                            val why = lock.schedule?.let { ScheduleRule.changeLine(it, nowDrand) } ?: "This schedule cannot be changed."
                            Text(why, color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                        }
                        if (endMsg.isNotEmpty()) Text(endMsg, color = c.permanent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                        Spacer(Modifier.height(8.dp))
                    }
                    if (lock != null && (lock.type == LockType.DATE || lock.type == LockType.DRAND)) {
                        WithHelp("lock.extend") { SecondaryButton("Extend", onClick = { sheet = LockMode.EXTEND }) }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (lock != null && LockRules.canMakePermanent(lock)) {
                        WithHelp("lock.upgrade") { DangerButton("Make permanent", onClick = { sheet = LockMode.MAKE_PERMANENT }) }
                    }
                    if (lock == null || lock.type == LockType.PERMANENT) {
                        Text("This lock cannot be removed or shortened.", color = c.muted, fontSize = 13.sp)
                    }
                }
                ItemStatus.RELEASED -> WithHelp("lock.again") { PrimaryButton("Lock again", onClick = { sheet = LockMode.NEW }) }
            }
        }
    }

    if (reveal && lock != null) {
        RevealSheet(
            item = item,
            lock = lock,
            state = state,
            onDismiss = { reveal = false },
            onReleased = {
                reveal = false
                onChanged()
            },
        )
    }

    if (editing && lock != null) {
        ScheduleEditSheet(
            item = item,
            lock = lock,
            state = state,
            onDismiss = { editing = false },
            onDone = {
                editing = false
                onChanged()
            },
        )
    }

    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            containerColor = c.surface,
            title = { Text("End this schedule?", color = c.text) },
            text = { Text(item.title + " will not be locked any more.", color = c.text) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEnd = false
                    scope.launch {
                        val err = withContext(Dispatchers.IO) { ScheduleEngine.endSchedule(ctx, item.id) }
                        if (err.isEmpty()) onChanged() else endMsg = err
                    }
                }) { Text("End", color = c.permanent) }
            },
            dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text("Keep", color = c.muted) } },
        )
    }

    val mode = sheet
    if (mode != null) {
        LockSheet(
            item = item,
            mode = mode,
            state = state,
            onDismiss = { sheet = null },
            onDone = {
                sheet = null
                onChanged()
            },
        )
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            containerColor = c.surface,
            title = { Text("Remove this draft?", color = c.text) },
            text = { Text("It is not locked, so it can be removed.", color = c.text) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            if (item.status == ItemStatus.DRAFT && Items.delete(ctx, item.id)) {
                                EventLog.add(ctx, Cat.APPS, "Removed the draft ${item.title}", item.id)
                                Mirror.write(ctx)
                            }
                        }
                        onChanged()
                    }
                }) { Text("Remove", color = c.permanent) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel", color = c.muted) } },
        )
    }
}

/**
 * Choose and confirm a lock. A Date lock needs the drand clock, because
 * the end is a drand round. Dates only ever move later. A password lock also needs the tlock
 * engine (or a hash from make-release.sh, the v1 route).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LockSheet(item: Item, mode: LockMode, state: AppState, onDismiss: () -> Unit, onDone: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val data = remember(item.json) { ItemData.fromJson(item.json) }
    val oldLock = data.lock

    var kind by remember { mutableStateOf(if (mode == LockMode.MAKE_PERMANENT) Kind.PERMANENT else Kind.TIME) }
    // The switch "Ask for a password when it ends". Extending keeps what the old lock had, with no switch.
    var withPassword by remember { mutableStateOf(mode == LockMode.EXTEND && oldLock?.type == LockType.DRAND) }
    val type: LockType = when {
        kind == Kind.PERMANENT -> LockType.PERMANENT
        kind == Kind.SCHEDULE -> LockType.SCHEDULE
        withPassword -> LockType.DRAND
        else -> LockType.DATE
    }
    var length by remember { mutableStateOf(Length.D1) }
    var hText by remember { mutableStateOf("1") }
    var mText by remember { mutableStateOf("0") }
    var customMs by remember { mutableStateOf<Long?>(null) }
    var word by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var clockTick by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf("") }

    // Password lock choices.
    var engine by remember { mutableStateOf<Boolean?>(null) }
    var useImport by remember { mutableStateOf(false) }
    var hash by remember { mutableStateOf("") }
    var usePass by remember { mutableStateOf(false) }
    var pass1 by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var savedLock by remember { mutableStateOf<Lock?>(null) }

    LaunchedEffect(type) {
        if (type == LockType.DRAND && engine == null) {
            val ok = withContext(Dispatchers.IO) { TlockBridge.available(ctx) }
            engine = ok
            if (!ok) useImport = true
        }
    }

    val nowTrusted = remember(clockTick, state.tick) { TrustedClock.nowMs(ctx, allowBackup = true) }

    // Schedule lock: only the drand clock counts, and the phone's zone is read once and saved with the lock.
    val draft = remember { ScheduleDraft(null) }
    val zoneId = remember { ZoneId.systemDefault().id }
    val nowDrand = remember(clockTick, state.tick) { TrustedClock.nowMs(ctx, allowBackup = false) }
    var onPhone by remember { mutableStateOf<Apps.Preview?>(null) }
    LaunchedEffect(kind) {
        val rule = data.app
        if (kind == Kind.SCHEDULE && rule != null && onPhone == null) {
            onPhone = withContext(Dispatchers.IO) { Apps.preview(ctx, rule) }
        }
    }

    // The end moment, as epoch millis on the real calendar, and its drand round.
    val hmMs: Long? = LockRules.hmToMs(hText.trim().toIntOrNull() ?: -1, mText.trim().toIntOrNull() ?: -1)
    val endMs: Long? = when {
        type == LockType.PERMANENT -> null
        nowTrusted == null -> null
        length == Length.CUSTOM -> customMs
        length == Length.HM -> hmMs?.let { nowTrusted + it }
        else -> nowTrusted + length.ms
    }
    val round: Long? = endMs?.let { Drand.roundAt(it) }
    val span = if (endMs != null && nowTrusted != null) endMs - nowTrusted else null
    val importing = type == LockType.DRAND && (useImport || engine == false)

    val problem: String? = when {
        !state.deviceOwner -> "Locking needs device owner. Open Settings, then Permissions and setup."
        type == LockType.PERMANENT -> null
        type == LockType.SCHEDULE && nowDrand == null -> "Schedules use only the drand clock. Tap Check the clock (needs internet)."
        type == LockType.SCHEDULE -> ScheduleRule.problem(draft.toSchedule(zoneId, 0L))
        nowTrusted == null -> "The clock is not verified yet. Tap Check the clock (needs internet)."
        length == Length.HM && hmMs == null -> "Hours 0 to 24 and minutes 0 to 59. The total must be from 5 minutes to 24 hours."
        endMs == null -> "Pick a date and time."
        span == null || !LockRules.validLength(span) -> "The end must be between 5 minutes and 10 years from now."
        mode == LockMode.EXTEND && oldLock != null && round != null && !LockRules.canExtend(oldLock, round) ->
            "The new end must be later than the current one (" + Fmt.dateTime(Drand.timeOf(oldLock.round)) + ")."
        type == LockType.DRAND && engine == null -> "Checking the password lock engine..."
        importing && !Verifier.valid(hash) -> "Paste the hash that make-release.sh printed."
        type == LockType.DRAND && !importing && usePass && (pass1.trim().length < 6 || pass1 != pass2) ->
            "The passphrase needs 6 or more characters, typed twice the same."
        else -> null
    }
    val needWord = LockRules.confirmWord(type)
    val canGo = problem == null && LockRules.confirmOk(word, type) && !busy

    val title = when (mode) {
        LockMode.NEW -> "Lock " + item.title
        LockMode.EXTEND -> "Extend " + item.title
        LockMode.MAKE_PERMANENT -> "Make " + item.title + " permanent"
    }

    val go: () -> Unit = {
        busy = true
        message = if (type == LockType.DRAND && !importing) "Making the secret and time-locking it. This takes a few seconds..." else ""
        scope.launch {
            val choice = if (type == LockType.DRAND) DrandChoice(importing, hash, usePass, pass1) else null
            val sched = if (type == LockType.SCHEDULE) draft.toSchedule(zoneId, 0L) else null
            val stamp = if (type == LockType.SCHEDULE) nowDrand else nowTrusted
            val res = withContext(Dispatchers.IO) { applyLock(ctx, item, data, mode, type, round, stamp, choice, sched) }
            busy = false
            when {
                res.error.isNotEmpty() -> message = res.error
                res.lock != null && res.lock.ciphertext.isNotEmpty() -> {
                    message = ""
                    savedLock = res.lock
                }
                else -> onDone()
            }
        }
    }

    val checkClock: () -> Unit = {
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { TrustedClock.sync(ctx) }
            busy = false
            clockTick += 1
            message = if (ok) "" else "Could not reach the clock. Check the internet and try again."
            state.refresh()
        }
    }

    ModalBottomSheet(onDismissRequest = { if (savedLock != null) onDone() else onDismiss() }, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            val made = savedLock
            if (made != null) {
                Text("Locked: " + item.title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    "The secret code is time-locked until " + Fmt.dateTimeYear(Drand.timeOf(made.round)) + ". Nobody can read it before then, including you.",
                    color = c.muted, fontSize = 14.sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Optional: save a copy of the time-locked file somewhere safe. It opens with tle -d in Termux after that date, so losing the app's data does not lose the code.",
                    color = c.muted, fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                SaveFileButton(item.title, made)
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Done", onClick = onDone, modifier = Modifier.fillMaxWidth())
            } else {
                Text(title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Spacer(Modifier.height(12.dp))

                if (mode == LockMode.NEW) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FChip("Time lock", kind == Kind.TIME, { kind = Kind.TIME; word = "" }, color = c.date)
                        HelpDot("lock.date")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FChip("Permanent", kind == Kind.PERMANENT, { kind = Kind.PERMANENT; word = "" }, color = c.permanent)
                        HelpDot("lock.permanent")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FChip("Schedule", kind == Kind.SCHEDULE, { kind = Kind.SCHEDULE; word = "" }, color = c.schedule)
                        HelpDot("lock.schedule")
                    }
                    if (kind == Kind.TIME) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                            Switch(
                                checked = withPassword,
                                onCheckedChange = { withPassword = it; word = "" },
                                colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.onAccent),
                            )
                            Text("Ask for a password when it ends", color = c.text, modifier = Modifier.padding(start = 12.dp).weight(1f))
                            HelpDot("lock.drand")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (type == LockType.SCHEDULE) {
                    ScheduleForm(draft, nowDrand, zoneId, item.kind == ItemKind.SITE, item.title, "Saved with the schedule.")
                    if (nowDrand == null) {
                        Spacer(Modifier.height(8.dp))
                        WithHelp("clock.check") {
                            SecondaryButton(if (busy) "Checking..." else "Check the clock", enabled = !busy, onClick = checkClock)
                        }
                    }
                    val seen = onPhone
                    if (seen != null) {
                        if (seen.lock.isNotEmpty()) {
                            Text("On this phone now: " + seen.lock.joinToString(", "), color = c.text, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                        }
                        if (seen.keep.isNotEmpty()) {
                            Text("Kept, the phone needs it: " + seen.keep.joinToString(", "), color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        for (w in seen.warn) Text(w, color = c.date, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                } else if (type != LockType.PERMANENT) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("How long", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        HelpDot("lock.length")
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (l in Length.values()) {
                            FChip(l.label, length == l, {
                                length = l
                                if (l == Length.CUSTOM) {
                                    pickDateTime(ctx) { customMs = it }
                                }
                            }, color = if (type == LockType.DRAND) c.drand else c.date)
                        }
                    }
                    if (length == Length.HM) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            OutlinedTextField(
                                value = hText, onValueChange = { hText = it.filter(Char::isDigit).take(2) }, label = { Text("Hours") },
                                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f), colors = lockFieldColors(),
                            )
                            OutlinedTextField(
                                value = mText, onValueChange = { mText = it.filter(Char::isDigit).take(2) }, label = { Text("Minutes") },
                                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f), colors = lockFieldColors(),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (nowTrusted == null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WithHelp("clock.check") {
                                SecondaryButton(if (busy) "Checking..." else "Check the clock", enabled = !busy, onClick = checkClock)
                            }
                        }
                    }
                    if (endMs != null && round != null) {
                        Text("Ends: " + Fmt.dateTimeYear(endMs) + " (round " + round + ")", color = c.text, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                } else {
                    Text(
                        "Permanent means no way out except a factory reset. Nothing in Focaryn can undo it.",
                        color = c.permanent,
                        fontSize = 14.sp,
                    )
                    if (mode == LockMode.MAKE_PERMANENT && oldLock?.type == LockType.SCHEDULE && data.app != null) {
                        Text(
                            "For an app, Permanent removes it for good. A schedule only paused it.",
                            color = c.permanent, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                if (type == LockType.DRAND) {
                    Spacer(Modifier.height(12.dp))
                    if (engine == null) {
                        Text("Checking the password lock engine...", color = c.muted, fontSize = 13.sp)
                    } else if (!importing) {
                        Text(
                            "The app makes a secret code and time-locks it with drand. You never see it now. After the end you reveal it and type it to release this item.",
                            color = c.muted, fontSize = 13.sp,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Switch(
                                checked = usePass,
                                onCheckedChange = { usePass = it },
                                colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.onAccent),
                            )
                            Text("Also ask for my own passphrase", color = c.text, modifier = Modifier.padding(start = 12.dp).weight(1f))
                            HelpDot("lock.passphrase")
                        }
                        if (usePass) {
                            OutlinedTextField(
                                value = pass1, onValueChange = { pass1 = it }, label = { Text("Passphrase") },
                                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(), colors = lockFieldColors(),
                            )
                            OutlinedTextField(
                                value = pass2, onValueChange = { pass2 = it }, label = { Text("Passphrase again") },
                                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = lockFieldColors(),
                            )
                            Text(
                                "Forget this passphrase and only a factory reset can free the item.",
                                color = c.permanent, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { useImport = true }) { Text("Use a hash from make-release.sh instead", color = c.muted) }
                            HelpDot("lock.import")
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Hash from make-release.sh", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            HelpDot("lock.import")
                        }
                        Text(
                            "In Termux run scripts/make-release.sh with the same length (for example 7d). Paste the hash it prints. Keep the time-locked file it saves.",
                            color = c.muted, fontSize = 13.sp,
                        )
                        OutlinedTextField(
                            value = hash, onValueChange = { hash = it }, label = { Text("pbkdf2\$...") },
                            singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = lockFieldColors(),
                        )
                        if (engine == false) {
                            Text(
                                "The in-app password lock is not available: " + TlockBridge.reason,
                                color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { useImport = false }) { Text("Let the app make the secret instead", color = c.muted) }
                                HelpDot("lock.drand")
                            }
                        }
                    }
                }

                if (problem != null) Text(problem, color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                if (message.isNotEmpty()) Text(message, color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))

                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Type $needWord to confirm", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    HelpDot("lock.confirm")
                }
                OutlinedTextField(
                    value = word,
                    onValueChange = { word = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = lockFieldColors(),
                )
                Spacer(Modifier.height(12.dp))
                val action = when (mode) {
                    LockMode.NEW -> when (type) {
                        LockType.PERMANENT -> "Lock permanently"
                        LockType.SCHEDULE -> "Lock on schedule"
                        else -> "Lock"
                    }
                    LockMode.EXTEND -> "Extend"
                    LockMode.MAKE_PERMANENT -> "Make permanent"
                }
                if (type == LockType.PERMANENT) {
                    DangerButton(action, enabled = canGo, modifier = Modifier.fillMaxWidth(), onClick = go)
                } else {
                    PrimaryButton(action, enabled = canGo, modifier = Modifier.fillMaxWidth(), onClick = go)
                }
            }
        }
    }
}

@Composable
internal fun lockFieldColors() = Focary.colors.let { c ->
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

/** Two platform pickers in a row: date, then time. Calls back with epoch millis in the phone's time zone. */
private fun pickDateTime(ctx: android.content.Context, onPicked: (Long) -> Unit) {
    val now = Calendar.getInstance()
    DatePickerDialog(ctx, { _, y, m, d ->
        TimePickerDialog(ctx, { _, hh, mm ->
            val cal = Calendar.getInstance()
            cal.set(y, m, d, hh, mm, 0)
            cal.set(Calendar.MILLISECOND, 0)
            onPicked(cal.timeInMillis)
        }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show()
    }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).show()
}

/** What the password lock section chose. */
private class DrandChoice(val fromHash: Boolean, val hash: String, val usePassphrase: Boolean, val passphrase: String)

/** [error] is empty on success; [lock] is the lock that was written. */
private class ApplyResult(val error: String = "", val lock: Lock? = null)

/** Write the new lock, log it, and run one tick so the protections start at once. */
private fun applyLock(
    ctx: android.content.Context,
    item: Item,
    data: ItemData,
    mode: LockMode,
    type: LockType,
    round: Long?,
    nowTrusted: Long?,
    drand: DrandChoice?,
    schedule: Schedule?,
): ApplyResult {
    val old = data.lock
    val newLock: Lock = when (mode) {
        LockMode.MAKE_PERMANENT -> {
            if (old == null || !LockRules.canMakePermanent(old)) return ApplyResult("This lock cannot be made permanent.")
            LockRules.makePermanent(old)
        }
        LockMode.EXTEND -> {
            if (old == null || round == null || !LockRules.canExtend(old, round)) return ApplyResult("The new end must be later than the current one.")
            if (old.type == LockType.DRAND) {
                if (drand == null) return ApplyResult("Missing password lock choices.")
                val made = makeDrand(ctx, round, drand, old.lockedAt, old.extended + 1)
                if (made.lock == null) return ApplyResult(made.error)
                made.lock
            } else {
                LockRules.extend(old, round)
            }
        }
        LockMode.NEW -> when (type) {
            LockType.PERMANENT -> Lock(LockType.PERMANENT, lockedAt = nowTrusted ?: 0L)
            LockType.DATE -> {
                if (round == null) return ApplyResult("Pick an end first.")
                Lock(LockType.DATE, round = round, lockedAt = nowTrusted ?: 0L)
            }
            LockType.DRAND -> {
                if (round == null || drand == null) return ApplyResult("Pick an end first.")
                val made = makeDrand(ctx, round, drand, nowTrusted ?: 0L, 0)
                if (made.lock == null) return ApplyResult(made.error)
                made.lock
            }
            LockType.SCHEDULE -> {
                if (schedule == null || nowTrusted == null) return ApplyResult("The clock is not verified yet.")
                ScheduleRule.problem(schedule)?.let { return ApplyResult(it) }
                Lock(LockType.SCHEDULE, lockedAt = nowTrusted, schedule = schedule.copy(changedAt = nowTrusted))
            }
        }
    }
    val updated = item.copy(status = ItemStatus.LOCKED, json = data.copy(lock = newLock).toJson())
    if (!Items.update(ctx, updated)) return ApplyResult("Could not save the lock.")
    val what = when (mode) {
        LockMode.NEW -> when (newLock.type) {
            LockType.PERMANENT -> "Locked ${item.title} permanently"
            LockType.DRAND -> "Locked ${item.title} with a password until " + Fmt.dateTimeYear(Drand.timeOf(newLock.round))
            LockType.SCHEDULE -> "Locked ${item.title} on a schedule: " + (newLock.schedule?.let { ScheduleRule.describe(it) } ?: "")
            else -> "Locked ${item.title} until " + Fmt.dateTimeYear(Drand.timeOf(newLock.round))
        }
        LockMode.EXTEND -> "Extended ${item.title} until " + Fmt.dateTimeYear(Drand.timeOf(newLock.round))
        LockMode.MAKE_PERMANENT -> "Made ${item.title} permanent"
    }
    EventLog.add(ctx, Cat.LOCKS, what, item.id)
    Mirror.write(ctx)
    Guardian.tick(ctx, "lock")
    return ApplyResult("", newLock)
}

private fun makeDrand(ctx: android.content.Context, round: Long, d: DrandChoice, lockedAt: Long, extended: Int): PasswordFlow.Made =
    if (d.fromHash) {
        if (!Verifier.valid(d.hash)) PasswordFlow.Made(null, "That is not a valid hash.")
        else PasswordFlow.Made(PasswordFlow.importHash(round, d.hash, lockedAt, extended), "")
    } else {
        PasswordFlow.create(ctx, round, d.usePassphrase, d.passphrase, lockedAt, extended)
    }
