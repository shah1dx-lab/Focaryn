package dev.focaryn.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import dev.focaryn.engine.Cover
import dev.focaryn.engine.Sites
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun coverLine(b: Sites.BrowserInfo, watching: Boolean, leftAlone: Set<String>): String = when {
    b.tested == Cover.COVERED -> "Covered: its requests reach Focaryn"
    watching && b.pkg in leftAlone -> "Blocks your sites by itself"
    watching -> "Browser watch blocks your sites here"
    b.tested == Cover.NOT_COVERED -> "Not covered: it ignores the system rules"
    b.effective == Cover.NOT_COVERED -> "Not covered (assumed, Firefox family). Test to be sure"
    else -> "Not tested yet"
}

/** The card at the top of the Sites tab: one line of coverage, tap for the list. */
@Composable
fun CoverageCard(state: AppState, onOpen: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    var browsers by remember { mutableStateOf<List<Sites.BrowserInfo>?>(null) }
    LaunchedEffect(state.tick) {
        browsers = withContext(Dispatchers.IO) { Sites.browsers(ctx) }
    }
    val list = browsers
    val summary = when {
        list == null -> "Checking..."
        list.isEmpty() -> "No browsers found"
        state.watchRunning -> "Browser watch covers them. Browsers found: ${list.size}"
        else -> {
            val cov = list.count { it.tested == Cover.COVERED }
            val no = list.count { it.effective == Cover.NOT_COVERED }
            val un = list.size - cov - no
            "$cov covered, $no not covered, $un not tested"
        }
    }
    FCard(modifier = Modifier.fillMaxWidth().clickable { onOpen() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Browser coverage", color = c.text, fontWeight = FontWeight.SemiBold)
                Text(summary, color = c.muted, fontSize = 13.sp)
            }
            HelpDot("sites.coverage")
        }
    }
}

/** Every browser on the phone, with a Test button for each. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoverageSheet(state: AppState, onDismiss: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    var browsers by remember { mutableStateOf<List<Sites.BrowserInfo>>(emptyList()) }
    var testing by remember { mutableStateOf<String?>(null) }
    val results = remember { mutableStateMapOf<String, String>() }
    var leftAlone by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(bump) {
        browsers = withContext(Dispatchers.IO) { Sites.browsers(ctx) }
        leftAlone = withContext(Dispatchers.IO) { Sites.leftAlone(ctx) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Browser coverage", color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                HelpDot("sites.coverage")
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (state.watchRunning) {
                    "Browser watch is on, so no browser is stopped. A test only shows whether the system rules reach a browser as well."
                } else {
                    "A test turns the system rules on for about a minute, opens a test page in that browser, and waits 10 seconds to see if the request reaches Focaryn."
                },
                color = c.muted, fontSize = 13.sp,
            )
            if (!state.deviceOwner) {
                Text("Focaryn is not device owner yet, so tests cannot run.", color = c.permanent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(12.dp))
            if (browsers.isEmpty()) Text("No browsers found.", color = c.muted)
            for (b in browsers) {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(b.label, color = c.text, fontWeight = FontWeight.SemiBold)
                            Text(
                                coverLine(b, state.watchRunning, leftAlone),
                                color = if (b.tested == Cover.COVERED || state.watchRunning) c.ok else c.muted,
                                fontSize = 12.sp,
                            )
                            if (b.suspended) Text("Stopped by the browser guard", color = c.muted, fontSize = 12.sp)
                        }
                        WithHelp("sites.test") {
                            SecondaryButton(
                                if (testing == b.pkg) "Testing..." else "Test",
                                enabled = testing == null && state.deviceOwner,
                                onClick = {
                                    testing = b.pkg
                                    results.remove(b.pkg)
                                    scope.launch {
                                        val r = withContext(Dispatchers.IO) { Sites.testBrowser(ctx, b.pkg) }
                                        results[b.pkg] = r
                                        testing = null
                                        bump += 1
                                        state.refresh()
                                    }
                                },
                            )
                        }
                    }
                    val r = results[b.pkg]
                    if (r != null) Text(r, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}
