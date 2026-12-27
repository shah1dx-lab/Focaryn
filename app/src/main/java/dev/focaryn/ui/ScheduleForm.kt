package dev.focaryn.ui

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.lock.Schedule
import dev.focaryn.lock.ScheduleRule

/** The values of the schedule form (Compose state inside). Defaults: every day, 9:00 AM to 5:00 PM, change day Sunday. */
class ScheduleDraft(initial: Schedule?) {
    var days by mutableStateOf(initial?.days ?: ScheduleRule.ALL_DAYS)
    var startMin by mutableStateOf(initial?.startMin ?: 540)
    var endMin by mutableStateOf(initial?.endMin ?: 1020)
    var changeDay by mutableStateOf(initial?.changeDay ?: 7)

    fun toSchedule(zoneId: String, changedAt: Long): Schedule = Schedule(zoneId, days, startMin, endMin, changeDay, changedAt)
}

private val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

private fun pickTime(ctx: android.content.Context, minute: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(ctx, { _, h, m -> onPicked(h * 60 + m) }, minute / 60, minute % 60, DateFormat.is24HourFormat(ctx)).show()
}

/**
 * One form for creating and for changing a schedule. [nowMs] is the drand time (null = not verified).
 * [title] is the item's name for the summary; [zoneNote] is the end of the time zone line.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleForm(d: ScheduleDraft, nowMs: Long?, zoneId: String, isSite: Boolean, title: String, zoneNote: String) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val s = d.toSchedule(zoneId, 0L)
    val problem = ScheduleRule.problem(s)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Days it starts", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        HelpDot("sched.days")
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FChip("Every day", d.days == ScheduleRule.ALL_DAYS, { d.days = ScheduleRule.ALL_DAYS }, color = c.schedule)
        FChip("Weekdays", d.days == ScheduleRule.WEEKDAYS, { d.days = ScheduleRule.WEEKDAYS }, color = c.schedule)
        FChip("Weekends", d.days == ScheduleRule.WEEKEND, { d.days = ScheduleRule.WEEKEND }, color = c.schedule)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DAY_NAMES.forEachIndexed { i, n ->
            FChip(n, ((d.days shr i) and 1) == 1, { d.days = d.days xor (1 shl i) }, color = c.schedule)
        }
    }

    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Locked from and until", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        HelpDot("sched.times")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        SecondaryButton("From " + ScheduleRule.clock(d.startMin), onClick = { pickTime(ctx, d.startMin) { d.startMin = it } }, modifier = Modifier.weight(1f))
        SecondaryButton("Until " + ScheduleRule.clock(d.endMin), onClick = { pickTime(ctx, d.endMin) { d.endMin = it } }, modifier = Modifier.weight(1f))
    }
    if (problem != null) {
        Text(problem, color = c.permanent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    } else {
        val block = ScheduleRule.blockMinutes(s)
        val next = if (s.endMin <= s.startMin) " Ends the next day." else ""
        Text(
            "Locked " + ScheduleRule.hoursText(block) + ", free " + ScheduleRule.hoursText(1440 - block) + "." + next,
            color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
        )
    }

    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Change day", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        HelpDot("sched.changeday")
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DAY_NAMES.forEachIndexed { i, n -> FChip(n, d.changeDay == i + 1, { d.changeDay = i + 1 }, color = c.schedule) }
    }
    Text(
        "On this day you can change or end the schedule. On the other six days you cannot.",
        color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
    )

    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Time zone: $zoneId. $zoneNote", color = c.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        HelpDot("sched.zone")
    }

    if (problem == null) {
        if (nowMs != null) {
            val until = ScheduleRule.whenText(s, ScheduleRule.nextChange(s, nowMs), nowMs)
            val line = if (ScheduleRule.isLocked(s, nowMs)) "Right now it would be locked, until $until." else "Right now it would be free, until $until."
            Text(line, color = c.text, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Text(ScheduleRule.summary(title, s, isSite), color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
    }
}
