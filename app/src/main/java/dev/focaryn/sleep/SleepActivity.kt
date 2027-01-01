package dev.focaryn.sleep

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.guard
import dev.focaryn.lock.ScheduleRule
import dev.focaryn.ui.FocarynTheme
import dev.focaryn.data.ThemeMode
import dev.focaryn.ui.Focary
import dev.focaryn.ui.PrimaryButton
import dev.focaryn.ui.SecondaryButton
import java.util.Calendar

/** What the lock screen shows, read again every second. */
private data class View(
    val clock: String = "",
    val opens: String = "",
    val triesLeft: Int = 0,
    val canExtra: Boolean = false,
    val test: Boolean = false,
    val testLeftSec: Long = 0L,
    val ringing: Boolean = false,
    val inCall: Boolean = false,
    /** True after a restart, until the PIN is typed once. */
    val needsPin: Boolean = false,
)

/**
 * The lock screen. It is the home screen while the night is locked, so it comes back after a restart.
 * It only shows things and passes taps to SleepEngine, which decides.
 */
class SleepActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var view by mutableStateOf(View())
    private var wasRinging = false
    private var resumed = false

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!SleepEngine.screenStarting(applicationContext)) {
            finish()
            return
        }
        handler.postDelayed({ SleepEngine.screenSurvived(applicationContext) }, 5000L)
        setShowWhenLocked(true)
        refresh()
        setContent {
            FocarynTheme(ThemeMode.DARK, true) {
                BackHandler {}
                LockScreen(
                    view,
                    onExtra = { SleepEngine.useExtra(applicationContext) },
                    onTry = { SleepEngine.useTry(applicationContext) },
                    onEmergency = { emergency() },
                    onAnswer = { answer() },
                    onDecline = { decline() },
                    onBackToCall = { showCall() },
                    onEndTest = { Thread { SleepEngine.endTest(applicationContext) }.start() },
                    onPin = { askPin() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        enterLock()
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        // A crash never gets here, so a normal close does not count against the crash limit.
        if (isFinishing) SleepEngine.screenSurvived(applicationContext)
        super.onDestroy()
    }

    private fun userUnlocked(): Boolean = try {
        (getSystemService(Context.USER_SERVICE) as UserManager).isUserUnlocked
    } catch (_: Throwable) {
        true
    }

    /** This screen covers Android's lock screen, so it must be able to bring up the PIN pad. */
    private fun askPin() {
        guard { (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).requestDismissKeyguard(this, null) }
    }

    /** After a restart Android opens us as the home screen, not yet in lock task mode. */
    private fun enterLock() {
        // Lock mode waits for the first PIN, so it can never get in the way of typing it.
        if (!userUnlocked()) return
        guard {
            val d = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            if (SleepEngine.current(applicationContext).locked && d.isLockTaskPermitted(packageName) &&
                !SleepEngine.inLockTask(this)
            ) {
                startLockTask()
                EventLog.add(applicationContext, Cat.SYSTEM, "Sleep: lock screen back in lock mode")
            }
            val cur = SleepEngine.current(applicationContext)
            if (cur.test && SleepEngine.inLockTask(this)) SleepStore.setTestDone(applicationContext)
        }
    }

    @Suppress("DEPRECATION")
    private fun callState(): Int = try {
        (getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).callState
    } catch (_: Throwable) {
        TelephonyManager.CALL_STATE_IDLE
    }

    private fun telecom() = getSystemService(Context.TELECOM_SERVICE) as TelecomManager

    private fun refresh() {
        val c = applicationContext
        val now = System.currentTimeMillis()
        val cur = SleepEngine.current(c, now)
        if (!cur.locked) {
            // Morning, a try, or the end of a test. The engine lifts the lock and we close.
            SleepEngine.sync(c, "screen")
            guard { if (SleepEngine.inLockTask(this)) stopLockTask() }
            finish()
            return
        }
        if (resumed) enterLock()
        val state = callState()
        val ringing = state == TelephonyManager.CALL_STATE_RINGING
        if (ringing && !wasRinging) showCall()
        wasRinging = ringing
        var inCall = false
        guard { inCall = telecom().isInCall }
        val s = SleepRules.forNight(SleepStore.night(c), cur.id)
        val rule = SleepStore.rule(c)
        val night = if (rule != null && !cur.test) SleepRules.activeNight(rule, now) else null
        val cal = Calendar.getInstance()
        val end = Calendar.getInstance().apply { timeInMillis = cur.end }
        view = View(
            clock = ScheduleRule.clock(cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)),
            opens = ScheduleRule.clock(end.get(Calendar.HOUR_OF_DAY) * 60 + end.get(Calendar.MINUTE)),
            triesLeft = SleepRules.triesLeft(rule?.tries ?: SleepRules.MIN_TRIES, s),
            canExtra = night != null && SleepRules.canExtra(night, s, now, SleepEngine.bootedAt()),
            test = cur.test,
            testLeftSec = if (cur.test) (cur.end - now) / 1000L else 0L,
            ringing = ringing,
            inCall = inCall && !ringing,
            needsPin = !userUnlocked(),
        )
    }

    private fun emergency() {
        guard { SleepEngine.emergencyIntent(this)?.let { startActivity(it) } }
    }

    /** These two need the phone permissions, which Focaryn gives itself as Device Owner. */
    @Suppress("DEPRECATION")
    private fun answer() {
        try {
            telecom().acceptRingingCall()
            showCall()
        } catch (e: SecurityException) {
            EventLog.add(applicationContext, Cat.SYSTEM, "Sleep: could not answer the call")
        }
    }

    @Suppress("DEPRECATION")
    private fun decline() {
        try {
            telecom().endCall()
        } catch (e: SecurityException) {
            EventLog.add(applicationContext, Cat.SYSTEM, "Sleep: could not decline the call")
        }
    }

    private fun showCall() {
        try {
            telecom().showInCallScreen(false)
        } catch (e: SecurityException) {
            EventLog.add(applicationContext, Cat.SYSTEM, "Sleep: could not open the call screen")
        }
    }
}

@Composable
private fun LockScreen(
    v: View,
    onExtra: () -> Unit,
    onTry: () -> Unit,
    onEmergency: () -> Unit,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onBackToCall: () -> Unit,
    onEndTest: () -> Unit,
    onPin: () -> Unit,
) {
    val c = Focary.colors
    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(if (v.test) "Sleep test" else "Sleep time", color = c.muted, fontSize = 16.sp)
        Text(v.clock, color = c.text, fontSize = 52.sp, fontWeight = FontWeight.Light)
        Text("Opens at ${v.opens}", color = c.muted, fontSize = 16.sp)
        if (v.test) {
            Text(
                "Test ends by itself in ${v.testLeftSec / 60}:${(v.testLeftSec % 60).toString().padStart(2, '0')}",
                color = c.muted, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(40.dp))
        val wide = Modifier.fillMaxWidth()
        if (v.ringing) {
            Text("Incoming call", color = c.text, fontSize = 20.sp)
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Answer", onClick = onAnswer, modifier = wide)
            SecondaryButton("Decline", onClick = onDecline, modifier = wide)
        } else if (v.inCall) {
            PrimaryButton("Back to call", onClick = onBackToCall, modifier = wide)
            SecondaryButton("End call", onClick = onDecline, modifier = wide)
        }
        Spacer(Modifier.height(16.dp))
        if (v.needsPin) PrimaryButton("Enter PIN", onClick = onPin, modifier = wide)
        if (v.canExtra) PrimaryButton("5 more minutes", onClick = onExtra, modifier = wide)
        SecondaryButton(
            if (v.triesLeft > 0) "Use a try (${v.triesLeft} left)" else "No tries left",
            onClick = onTry,
            modifier = wide,
            enabled = v.triesLeft > 0,
        )
        SecondaryButton("Emergency call", onClick = onEmergency, modifier = wide)
        if (v.test) {
            Spacer(Modifier.height(24.dp))
            SecondaryButton("End test", onClick = onEndTest, modifier = wide)
        }
    }
}
