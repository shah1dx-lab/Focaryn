package dev.focaryn.ui

import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import dev.focaryn.lock.Fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The text itself, used by both screens. */
@Composable
private fun AgreementBody() {
    val c = Focary.colors
    for (s in AgreementText.sections) {
        Spacer(Modifier.height(16.dp))
        Text(s.title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        for (p in s.body) Text(p, color = c.text, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        for ((name, why) in s.rows) {
            Text(name, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
            Text(why, color = c.muted, fontSize = 14.sp)
        }
        for (b in s.bullets) Text("•  $b", color = c.text, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

/**
 * The first thing the app shows until the agreement of this version is accepted. Accept turns on only when
 * 60 seconds have passed, the text was scrolled to the end and the box is ticked. Decline closes the app.
 */
@Composable
fun AgreementScreen(settings: AppSettings, onAccepted: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val start = rememberSaveable { SystemClock.elapsedRealtime() }
    var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = SystemClock.elapsedRealtime()
        }
    }
    val secondsLeft = maxOf(0L, AgreementText.COUNTDOWN_SEC - (now - start) / 1000).toInt()
    val scroll = rememberScrollState()
    val atEnd by remember { derivedStateOf { scroll.maxValue == 0 || scroll.value >= scroll.maxValue - 24 } }
    var checked by rememberSaveable { mutableStateOf(false) }
    val canAccept = secondsLeft == 0 && atEnd && checked

    val decline: () -> Unit = { (ctx as? Activity)?.finishAffinity() }
    BackHandler(onBack = decline)

    val missing = when {
        secondsLeft > 0 -> "You can accept in $secondsLeft s"
        !atEnd -> "Scroll to the end"
        !checked -> "Tick the box"
        else -> "You can accept now"
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background).systemBarsPadding()) {
        Column(modifier = Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(16.dp))
            Text(AgreementText.TITLE, color = c.text, fontWeight = FontWeight.Bold, fontSize = 24.sp)
            Text(AgreementText.LEAD, color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            AgreementBody()
            Spacer(Modifier.height(16.dp))
        }
        Column(modifier = Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 24.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { checked = it },
                    colors = CheckboxDefaults.colors(checkedColor = c.accent, checkmarkColor = c.onAccent, uncheckedColor = c.muted),
                )
                Text(AgreementText.CHECK_TEXT, color = c.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            }
            Text(missing, color = if (canAccept) c.ok else c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryButton("Decline", onClick = decline, modifier = Modifier.weight(1f))
                PrimaryButton("Accept", enabled = canAccept, modifier = Modifier.weight(1f), onClick = {
                    settings.agreementVersion = AgreementText.VERSION
                    settings.agreementAt = System.currentTimeMillis()
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            EventLog.add(ctx.applicationContext, Cat.SYSTEM, "Agreement version " + AgreementText.VERSION + " accepted")
                        }
                    }
                    onAccepted()
                })
            }
            Text(AgreementText.DECLINE_NOTE, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** The same text, read again from Settings. No countdown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgreementReadOnly(settings: AppSettings, onBack: () -> Unit) {
    val c = Focary.colors
    Scaffold(
        containerColor = Focary.screen,
        topBar = {
            TopAppBar(
                title = { Text("User agreement", fontWeight = FontWeight.SemiBold) },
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
                .padding(horizontal = 24.dp),
        ) {
            val at = settings.agreementAt
            val line = if (settings.agreementVersion > 0 && at > 0L) {
                "Accepted on " + Fmt.dateTimeYear(at) + ", version " + settings.agreementVersion
            } else {
                "Not accepted yet"
            }
            Text(line, color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            Text(AgreementText.LEAD.substringBefore(" Accept turns on"), color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            AgreementBody()
            Spacer(Modifier.height(24.dp))
        }
    }
}
