package dev.focaryn.ui

import androidx.compose.runtime.saveable.rememberSaveable
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.lock.ScheduleRule
import dev.focaryn.sleep.SleepAlarms
import dev.focaryn.sleep.SleepEngine
import dev.focaryn.sleep.SleepRule
import dev.focaryn.sleep.SleepRules
import dev.focaryn.sleep.SleepStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class AlarmRow(val pkg: String, val name: String, val clock: Boolean)

private val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

private fun pick(ctx: Context, minute: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(ctx, { _, h, m -> onPicked(h * 60 + m) }, minute / 60, minute % 60, DateFormat.is24HourFormat(ctx)).show()
}

/** "tonight 11:00 PM", "tomorrow 11:00 PM" or "Fri 11:00 PM". */
private fun nextText(rule: SleepRule, nowMs: Long): String {
    val night = SleepRules.nextNight(rule, nowMs) ?: return "not set"
    val zone = ZoneId.of(rule.zone)
    val at = Instant.ofEpochMilli(night.start).atZone(zone)
    val today: LocalDate = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val clock = ScheduleRule.clock(at.hour * 60 + at.minute)
    return when (at.toLocalDate()) {
        today -> "tonight $clock"
        today.plusDays(1) -> "tomorrow $clock"
        else -> DAYS[at.dayOfWeek.value - 1] + " " + clock
    }
}

@Composable
private fun Head(title: String, help: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Focary.colors.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        HelpDot(help)
    }
}

/** Sleep mode: everything for it is on this one screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WellbeingTab(state: AppState) {
    val c = Focary.colors
    val ctx = LocalContext.current.applicationContext
    val dialogCtx = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000L)
            reload += 1
        }
    }
    val now = remember(reload, state.tick) { System.currentTimeMillis() }
    val enabled = remember(reload, state.tick) { SleepStore.enabled(ctx) }
    val saved = remember(reload, state.tick) { SleepStore.rule(ctx) }
    val testDone = remember(reload, state.tick) { SleepStore.testDone(ctx) }
    val running = remember(reload, state.tick) { SleepEngine.current(ctx) }
    val testPending = remember(reload, state.tick) { SleepStore.testUntil(ctx) > System.currentTimeMillis() }
    val editable = remember(reload, state.tick) { SleepEngine.editable(ctx) }
    // The list of installed apps is read off the main thread.
    val alarms by produceState<List<AlarmRow>?>(null, state.tick) {
        value = withContext(Dispatchers.IO) {
            val clocks = SleepAlarms.systemClocks(ctx)
            SleepAlarms.offered(ctx)
                .map { AlarmRow(it, SleepAlarms.label(ctx, it), it in clocks) }
                .sortedWith(compareByDescending<AlarmRow> { it.clock }.thenBy { it.name.lowercase() })
        }
    }
    val alarmsEditable = remember(reload, state.tick) { SleepEngine.alarmsEditable(ctx) }
    val storedApps = remember(reload, state.tick) { SleepStore.alarmApps(ctx) }
    val tickedNow = remember(reload, state.tick) { SleepAlarms.ticked(ctx) }
    val nextAlarm = remember(reload, state.tick) { SleepAlarms.nextAlarmApp(ctx) }
    // Ticks made while Sleep is on, not saved yet.
    var pickedApps by remember { mutableStateOf<Set<String>?>(null) }
    val emergencyOk = remember(state.tick) { SleepEngine.emergencyIntent(ctx) != null }

    var nights by rememberSaveable { mutableIntStateOf(saved?.nights ?: ScheduleRule.ALL_DAYS) }
    var startMin by rememberSaveable { mutableIntStateOf(saved?.startMin ?: (23 * 60)) }
    var endMin by rememberSaveable { mutableIntStateOf(saved?.endMin ?: (6 * 60)) }
    var tries by rememberSaveable { mutableIntStateOf(saved?.tries ?: SleepRules.MIN_TRIES) }
    var changeDay by rememberSaveable { mutableIntStateOf(saved?.changeDay ?: 7) }
    var confirm by remember { mutableStateOf(false) }

    val draft = SleepRule(ZoneId.systemDefault().id, nights, startMin, endMin, tries, changeDay)
    val problem = SleepRules.problem(draft)
    val ticked = pickedApps ?: tickedNow
    // Before Sleep is on, every choice is kept as soon as it is made.
    LaunchedEffect(draft, enabled) { SleepStore.saveDraft(ctx, draft) }

    fun act(work: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            work()
            reload += 1
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FCard(modifier = Modifier.fillMaxWidth()) {
            Text("Sleep mode", color = c.muted, fontSize = 12.sp)
            val line = when {
                running.test -> "Test is running"
                testPending -> "Test starts in a few seconds. Go to your home screen."
                !enabled -> "Off"
                running.id != 0L -> "Night is running"
                saved != null -> "On. Next lock: " + nextText(saved, now)
                else -> "Off"
            }
            Text(line, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            if (enabled && saved != null && !editable) {
                Text(
                    "You can change or turn it off on " + ScheduleRule.dayName(saved.changeDay) +
                        ", outside sleep hours.",
                    color = c.muted, fontSize = 13.sp,
                )
            }
        }

        FCard(modifier = Modifier.fillMaxWidth()) {
            Head("Sleep and wake time", "sleep.times")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryButton(
                    "Sleep " + ScheduleRule.clock(startMin),
                    onClick = { pick(dialogCtx, startMin) { startMin = it } },
                    modifier = Modifier.weight(1f), enabled = editable,
                )
                SecondaryButton(
                    "Wake " + ScheduleRule.clock(endMin),
                    onClick = { pick(dialogCtx, endMin) { endMin = it } },
                    modifier = Modifier.weight(1f), enabled = editable,
                )
            }
            Head("Nights", "sleep.nights")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DAYS.forEachIndexed { i, n ->
                    FChip(n, ((nights shr i) and 1) == 1, { nights = nights xor (1 shl i) }, enabled = editable, color = c.schedule)
                }
            }
            Head("Tries each night", "sleep.tries")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in SleepRules.MIN_TRIES..SleepRules.MAX_TRIES) {
                    FChip(n.toString(), tries == n, { tries = n }, enabled = editable, color = c.schedule)
                }
            }
            Head("Change day", "sleep.changeday")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DAYS.forEachIndexed { i, n ->
                    FChip(n, changeDay == i + 1, { changeDay = i + 1 }, enabled = editable, color = c.schedule)
                }
            }
            if (problem != null) Text(problem, color = c.permanent, fontSize = 13.sp)
        }

        FCard(modifier = Modifier.fillMaxWidth()) {
            Head("Alarm apps", "sleep.alarms")
            val rows = alarms
            if (rows == null) {
                Text("Looking for alarm apps...", color = c.muted, fontSize = 13.sp)
            } else {
                Text("Tick the apps you use as alarms.", color = c.muted, fontSize = 13.sp)
                for (row in rows) {
                    val on = row.clock || row.pkg in ticked
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(
                            checked = on,
                            enabled = !row.clock && alarmsEditable,
                            onCheckedChange = { add ->
                                val next = if (add) ticked + row.pkg else ticked - row.pkg
                                if (enabled) {
                                    pickedApps = next
                                } else {
                                    act { SleepEngine.saveAlarmApps(ctx, next) }
                                }
                            },
                        )
                        Text(row.name + if (row.clock) " (always allowed)" else "", color = c.text, fontSize = 14.sp)
                    }
                }
                if (rows.none { it.clock || it.pkg in ticked }) {
                    Text("No alarm app is ticked. Do not rely on an alarm.", color = c.permanent, fontSize = 13.sp)
                }
                val next = nextAlarm
                if (next != null && rows.none { it.pkg == next && (it.clock || next in ticked) }) {
                    Text(
                        "Your next alarm is from " + (rows.firstOrNull { it.pkg == next }?.name ?: next) +
                            ", which is not ticked.",
                        color = c.permanent, fontSize = 13.sp,
                    )
                }
                if (enabled && storedApps == null && alarmsEditable && !editable) {
                    Text(
                        "You can save this list once now. After that only on your change day.",
                        color = c.muted, fontSize = 13.sp,
                    )
                }
                if (enabled && alarmsEditable && (pickedApps != null || storedApps == null)) {
                    SecondaryButton("Save alarm apps", onClick = {
                        val next2 = ticked
                        pickedApps = null
                        act { SleepEngine.saveAlarmApps(ctx, next2) }
                    })
                }
            }
        }

        FCard(modifier = Modifier.fillMaxWidth()) {
            Head("Test", "sleep.test")
            Text(
                if (testDone) "Done once." else "Needed before the first night.",
                color = c.muted, fontSize = 13.sp,
            )
            if (running.test) {
                SecondaryButton("End test", onClick = { act { SleepEngine.endTest(ctx) } })
            } else {
                SecondaryButton(
                    "Test (10 minutes)",
                    onClick = { act { SleepEngine.startTest(ctx) } },
                    enabled = state.deviceOwner && running.id == 0L && !testPending && emergencyOk,
                )
            }
        }

        if (!emergencyOk) {
            Text("This phone has no emergency dialer Focaryn can open, so Sleep cannot be used.", color = c.permanent, fontSize = 13.sp)
        }
        if (!state.deviceOwner) {
            Text("Set up device owner first (Settings, Setup).", color = c.permanent, fontSize = 13.sp)
        }

        if (!enabled) {
            WithHelp("sleep.on") {
                PrimaryButton(
                    "Turn on",
                    onClick = { confirm = true },
                    enabled = state.deviceOwner && testDone && emergencyOk && problem == null && !testPending,
                )
            }
        } else {
            WithHelp("sleep.save") {
                PrimaryButton("Save changes", onClick = { act { SleepEngine.change(ctx, draft) } }, enabled = editable && problem == null)
            }
            WithHelp("sleep.off") {
                DangerButton("Turn off", onClick = { act { SleepEngine.turnOff(ctx) } }, enabled = editable)
            }
        }
    }

    if (confirm) {
        val rightNow = SleepRules.activeNight(draft, System.currentTimeMillis()) != null
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = c.surface,
            title = { Text("Turn on Sleep mode?", color = c.text) },
            text = {
                Text(
                    "The phone locks from " + ScheduleRule.clock(startMin) + " to " + ScheduleRule.clock(endMin) +
                        " with no skip button. You get $tries tries of 5 minutes. You can change it only on " +
                        ScheduleRule.dayName(changeDay) + "." +
                        (if (rightNow) "\n\nIt is sleep time now, so the phone will lock right away." else ""),
                    color = c.text,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    val apps = ticked
                    act {
                        SleepEngine.saveAlarmApps(ctx, apps)
                        SleepEngine.turnOn(ctx, draft)
                    }
                }) { Text("Turn on", color = c.permanent) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = c.muted) } },
        )
    }
}
