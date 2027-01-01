package dev.focaryn.ui

import android.content.Intent
import android.net.Uri
import dev.focaryn.data.UiStyle
import dev.focaryn.guard
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.BuildConfig
import dev.focaryn.R
import dev.focaryn.data.AppSettings
import dev.focaryn.data.ThemeMode
import dev.focaryn.lock.Fmt
import dev.focaryn.net.TrustedClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings (the gear). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: AppState,
    settings: AppSettings,
    theme: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    amoled: Boolean,
    onAmoled: (Boolean) -> Unit,
    style: UiStyle,
    onStyle: (UiStyle) -> Unit,
    onBack: () -> Unit,
    onSetup: () -> Unit,
    onHealth: () -> Unit,
    onAgreement: () -> Unit,
) {
    val c = Focary.colors
    Scaffold(
        containerColor = Focary.screen,
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.SemiBold) },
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
            ThemeCard(theme, onTheme, amoled, onAmoled, style, onStyle)
            DebugCard(state, settings)
            SetupRow(state, onSetup)
            HealthRow(onHealth)
            TimeCard(state)
            AgreementRow(onAgreement)
            AboutCard()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String, helpId: String?) {
    val c = Focary.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (helpId != null) HelpDot(helpId)
    }
}

@Composable
private fun ThemeCard(
    theme: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    amoled: Boolean,
    onAmoled: (Boolean) -> Unit,
    style: UiStyle,
    onStyle: (UiStyle) -> Unit,
) {
    val c = Focary.colors
    FCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Theme", color = c.text, fontWeight = FontWeight.SemiBold)
            HelpDot("set.theme")
            Spacer(Modifier.weight(1f))
            for (mode in ThemeMode.values()) {
                FChip(mode.label, theme == mode, { onTheme(mode) }, modifier = Modifier.padding(start = 8.dp))
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Style", color = c.text)
            HelpDot("set.style")
            Spacer(Modifier.weight(1f))
            for (s in UiStyle.values()) {
                FChip(s.label, style == s, { onStyle(s) }, modifier = Modifier.padding(start = 8.dp))
            }
        }
        val dark = theme == ThemeMode.DARK
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("AMOLED black", color = if (dark) c.text else c.muted, modifier = Modifier.weight(1f))
            Switch(
                checked = dark && amoled,
                onCheckedChange = onAmoled,
                enabled = dark,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = c.onAccent,
                    checkedTrackColor = c.accent,
                    checkedBorderColor = c.accent,
                    uncheckedThumbColor = c.muted,
                    uncheckedTrackColor = c.background,
                    uncheckedBorderColor = c.outline,
                ),
            )
        }
    }
}

@Composable
private fun SetupRow(state: AppState, onSetup: () -> Unit) {
    val c = Focary.colors
    FCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSetup() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Permissions and setup", color = c.text, fontWeight = FontWeight.SemiBold)
                Text(
                    if (state.deviceOwner) "Device owner is set" else "Device owner is not set yet",
                    color = if (state.deviceOwner) c.ok else c.muted,
                    fontSize = 13.sp,
                )
            }
            HelpDot("setup.owner")
        }
    }
}

@Composable
private fun HealthRow(onHealth: () -> Unit) {
    val c = Focary.colors
    FCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onHealth() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Health", color = c.text, fontWeight = FontWeight.SemiBold)
                Text("Permissions, Shizuku and debugging", color = c.muted, fontSize = 13.sp)
            }
            HelpDot("health.close")
        }
    }
}

@Composable
private fun AgreementRow(onAgreement: () -> Unit) {
    val c = Focary.colors
    FCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onAgreement() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("User agreement", color = c.text, fontWeight = FontWeight.SemiBold)
                Text("What you accepted, permissions, data, license", color = c.muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun TimeCard(state: AppState) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val st = remember(state.tick, busy) { TrustedClock.status(ctx) }
    FCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("Time and drand", "time.status")
        Spacer(Modifier.height(4.dp))
        if (st.verified) {
            Text("Clock verified by " + (st.source?.label ?: "drand") + ".", color = c.ok, fontSize = 13.sp)
            val now = st.nowMs
            if (now != null) Text("Trusted time: " + Fmt.dateTimeYear(now), color = c.muted, fontSize = 13.sp)
        } else {
            Text("Clock not verified yet. Locks stay locked until it is.", color = c.muted, fontSize = 13.sp)
        }
        val ago = st.lastOkAgoMs
        if (ago != null) Text("Last check: " + Fmt.span(ago) + " ago", color = c.muted, fontSize = 13.sp)
        if (message.isNotEmpty()) Text(message, color = c.muted, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        WithHelp("clock.check") {
            SecondaryButton(if (busy) "Checking..." else "Check now", enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { TrustedClock.sync(ctx) }
                    busy = false
                    message = if (ok) "" else "Could not reach the clock. Check the internet and try again."
                    state.refresh()
                }
            })
        }
    }
}

@Composable
private fun AboutCard() {
    val c = Focary.colors
    FCard(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("About", "about")
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The brand green appears here and in the launcher icon only.
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0B181E)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.mipmap.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.requiredSize(120.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text("Focaryn", color = c.text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Version " + BuildConfig.VERSION_NAME, color = c.muted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Focaryn: the will to confront what intimidates you.", color = c.text, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "\"If you are forced to work all day, others still call it discipline.\"",
            color = c.muted, fontSize = 14.sp, fontStyle = FontStyle.Italic,
        )
        Spacer(Modifier.height(12.dp))
        val ctx = LocalContext.current
        fun open(url: String) {
            // No browser, or a blocked one: nothing happens.
            guard { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryButton(
                "GitHub", onClick = { open(AgreementText.REPO_URL) }, modifier = Modifier.weight(1f),
                icon = { LinkLogo(R.drawable.ic_github) },
            )
            SecondaryButton(
                "Website", onClick = { open(Links.SITE) }, modifier = Modifier.weight(1f),
                icon = { FocarynLogo() },
            )
        }
        if (Links.KOFI.isNotEmpty()) {
            SecondaryButton(
                "Buy me a coffee", onClick = { open(Links.KOFI) }, modifier = Modifier.fillMaxWidth(),
                icon = { LinkLogo(R.drawable.ic_kofi) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text("Support me with a \u2B50 on GitHub. That matters most.", color = c.text, fontSize = 14.sp)
        Text("Free software under GPL-3.0.", color = c.muted, fontSize = 12.sp)
    }
}

/** A one-colour logo in the text colour, so it shows on light and dark. */
@Composable
private fun LinkLogo(res: Int) {
    Icon(painterResource(res), contentDescription = null, modifier = Modifier.size(18.dp), tint = Focary.colors.text)
}

/** The Focaryn mark on its own dark disc. */
@Composable
private fun FocarynLogo() {
    Box(
        modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF0B181E)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(40.dp),
        )
    }
}
