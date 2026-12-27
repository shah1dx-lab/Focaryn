package dev.focaryn.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.Guardian
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.data.Item
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.engine.Mirror
import dev.focaryn.engine.Releaser
import dev.focaryn.lock.Fmt
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.Lock
import dev.focaryn.lock.LockFile
import dev.focaryn.lock.LockType
import dev.focaryn.lock.PasswordFlow
import dev.focaryn.lock.PasswordLock
import dev.focaryn.net.Drand
import dev.focaryn.net.TrustedClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Save the time-locked file": writes the armored ciphertext to a file the person picks. */
@Composable
fun SaveFileButton(title: String, lock: Lock) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openOutputStream(uri)?.use { it.write(lock.ciphertext.toByteArray(Charsets.UTF_8)) } != null
                    } catch (e: Exception) {
                        false
                    }
                }
                Toast.makeText(ctx, if (ok) "Saved." else "Could not save the file.", Toast.LENGTH_SHORT).show()
            }
        }
    }
    WithHelp("reveal.file") {
        SecondaryButton("Save time-locked file", onClick = { pick.launch(LockFile.name(title, lock.round)) })
    }
}

private class Outcome(val ok: Boolean, val text: String)

/**
 * The release page of a password lock: wait for the drand date, reveal the code, type it.
 * Release only happens inside [tryRelease], after the clock says the round has come and the
 * typed code matches the saved verifier.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevealSheet(item: Item, lock: Lock, state: AppState, onDismiss: () -> Unit, onReleased: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current

    var clockTick by remember { mutableStateOf(0) }
    var pauseTick by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf<String?>(null) }
    var secondsLeft by remember { mutableStateOf(0) }
    var code by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }

    val nowMs = remember(clockTick, state.tick) { TrustedClock.nowMs(ctx, allowBackup = false) }
    val nowRound = remember(clockTick, state.tick) { TrustedClock.nowRound(ctx, allowBackup = false) }
    val opensMs = Drand.timeOf(lock.round)
    val due = nowRound != null && nowRound >= lock.round
    val paused = remember(pauseTick, clockTick) { PasswordFlow.pausedMs(ctx, item.id) }

    LaunchedEffect(revealed) {
        if (revealed != null) {
            secondsLeft = 60
            while (secondsLeft > 0) {
                delay(1000)
                secondsLeft -= 1
            }
            revealed = null
        }
    }
    LaunchedEffect(pauseTick, paused) {
        if (paused > 0) {
            delay(1000)
            pauseTick += 1
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Text("Release " + item.title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))

            if (!due) {
                if (nowMs == null) {
                    Text("The clock is not verified yet. Tap Check the clock (needs internet).", color = c.text, fontSize = 14.sp)
                } else {
                    Text("Too early. Wait " + Fmt.span(opensMs - nowMs) + ".", color = c.text, fontWeight = FontWeight.SemiBold)
                    Text("It opens " + Fmt.dateTimeYear(opensMs) + " (round " + lock.round + ").", color = c.muted, fontSize = 13.sp)
                }
                Spacer(Modifier.height(12.dp))
                WithHelp("clock.check") {
                    SecondaryButton(if (busy) "Checking..." else "Check the clock", enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { TrustedClock.sync(ctx) }
                            busy = false
                            clockTick += 1
                            message = if (ok) "" else "Could not reach the clock. Check the internet and try again."
                            state.refresh()
                        }
                    })
                }
            } else {
                if (lock.ciphertext.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("The secret code", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        HelpDot("reveal.code")
                    }
                    val shown = revealed
                    if (shown != null) {
                        Text(
                            shown,
                            color = c.drand,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 22.sp,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        Text("Hides in $secondsLeft seconds.", color = c.muted, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        Row {
                            WithHelp("reveal.code") {
                                SecondaryButton("Copy", onClick = {
                                    clip.setText(AnnotatedString(shown))
                                    Toast.makeText(ctx, "Copied.", Toast.LENGTH_SHORT).show()
                                })
                            }
                            Spacer(Modifier.padding(start = 12.dp))
                            SecondaryButton("Hide", onClick = { revealed = null })
                        }
                    } else {
                        WithHelp("lock.reveal") {
                            PrimaryButton(if (busy) "Opening..." else "Reveal the code", enabled = !busy, onClick = {
                                busy = true
                                message = ""
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { PasswordFlow.reveal(ctx, lock) }
                                    busy = false
                                    val got = r.code
                                    if (got != null) revealed = got else message = r.error
                                }
                            })
                        }
                    }
                } else {
                    Text(
                        "This lock came from a hash, so the code is not inside the app. Open your time-locked file in Termux with tle -d, then type the code here.",
                        color = c.muted, fontSize = 13.sp,
                    )
                }

                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Type the code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = lockFieldColors(),
                )
                if (lock.passphrase) {
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Your passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        colors = lockFieldColors(),
                    )
                }
                if (paused > 0) {
                    Text("Paused after wrong codes. Try again in " + Fmt.span(paused) + ".", color = c.permanent, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(12.dp))
                val canGo = code.isNotBlank() && (!lock.passphrase || pass.isNotEmpty()) && paused == 0L && !busy
                WithHelp("lock.release") {
                    PrimaryButton("Release", enabled = canGo, onClick = {
                        busy = true
                        message = ""
                        scope.launch {
                            val out = withContext(Dispatchers.IO) { tryRelease(ctx, item, code, pass) }
                            busy = false
                            pauseTick += 1
                            if (out.ok) {
                                state.refresh()
                                onReleased()
                            } else {
                                message = out.text
                                code = ""
                            }
                        }
                    })
                }
            }
            if (message.isNotEmpty()) Text(message, color = c.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** The only path that ends a password lock. Re-reads the item so a stale screen cannot overwrite it. */
private fun tryRelease(ctx: android.content.Context, shown: Item, code: String, pass: String): Outcome {
    val item = Items.list(ctx).firstOrNull { it.id == shown.id } ?: return Outcome(false, "This item is gone.")
    if (item.status != ItemStatus.LOCKED) return Outcome(true, "")
    val lock = ItemData.fromJson(item.json).lock
    if (lock == null || lock.type != LockType.DRAND) return Outcome(false, "This is not a password lock.")
    val round = TrustedClock.nowRound(ctx, allowBackup = false)
    if (round == null || round < lock.round) return Outcome(false, "Too early, or the clock is not verified. Tap Check the clock.")
    val waitMs = PasswordFlow.pausedMs(ctx, item.id)
    if (waitMs > 0) return Outcome(false, "Paused after wrong codes. Try again in " + Fmt.span(waitMs) + ".")
    if (!PasswordLock.verify(lock, code, pass)) {
        PasswordFlow.noteWrong(ctx, item.id)
        EventLog.add(ctx, Cat.LOCKS, "A wrong code was typed for ${item.title}", item.id)
        val p = PasswordFlow.pausedMs(ctx, item.id)
        return if (p > 0) Outcome(false, "Wrong code. Paused for " + Fmt.span(p) + ".")
        else Outcome(false, "Wrong code. " + PasswordFlow.triesLeft(ctx, item.id) + " tries left before a pause.")
    }
    Releaser.release(ctx, item, "the code was correct")
    PasswordFlow.clearLockout(ctx, item.id)
    Mirror.write(ctx)
    Guardian.tick(ctx, "release")
    return Outcome(true, "")
}
