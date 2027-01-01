package dev.focaryn

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import dev.focaryn.data.AppSettings
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.data.ThemeMode
import dev.focaryn.engine.AppLogos
import dev.focaryn.engine.Mirror
import dev.focaryn.net.TrustedClock
import dev.focaryn.ui.AgreementReadOnly
import dev.focaryn.ui.AgreementScreen
import dev.focaryn.ui.AgreementText
import dev.focaryn.ui.AppState
import dev.focaryn.ui.FocarynTheme
import dev.focaryn.ui.HealthScreen
import dev.focaryn.ui.HomeScreen
import dev.focaryn.ui.SettingsScreen
import dev.focaryn.ui.SetupScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The one activity: Compose, Material 3, three tabs and a gear. */
class MainActivity : ComponentActivity() {
    private lateinit var state: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false

        val settings = AppSettings.get(this)
        EventLog.trustedNow = { TrustedClock.nowMs(applicationContext, allowBackup = true) }
        state = AppState(applicationContext)
        state.refresh()

        if (savedInstanceState == null) {
            lifecycleScope.launch(Dispatchers.IO) {
                EventLog.add(
                    applicationContext,
                    Cat.SYSTEM,
                    "Focaryn opened (version " + BuildConfig.VERSION_NAME + ")",
                )
            }
        }

        setContent {
            var theme by rememberSaveable { mutableStateOf(settings.theme) }
            var amoled by rememberSaveable { mutableStateOf(settings.amoled) }
            var style by rememberSaveable { mutableStateOf(settings.style) }
            var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
            var agreed by rememberSaveable { mutableStateOf(settings.agreementVersion >= AgreementText.VERSION) }

            BackHandler(enabled = agreed && screen != Screen.HOME) {
                screen = if (screen == Screen.SETUP || screen == Screen.HEALTH || screen == Screen.AGREEMENT_VIEW) Screen.SETTINGS else Screen.HOME
            }

            val holder = rememberSaveableStateHolder()

            FocarynTheme(theme, amoled, style) {
                if (!agreed) {
                    // Nothing else is reachable until the agreement is accepted. Locks that exist keep working.
                    AgreementScreen(settings = settings, onAccepted = {
                        agreed = true
                        fillLogos()
                    })
                    return@FocarynTheme
                }
                Crossfade(targetState = screen, label = "screen") { shownScreen ->
                    holder.SaveableStateProvider(shownScreen.name) {
                        when (shownScreen) {
                            Screen.HOME -> HomeScreen(state = state, onSettings = { screen = Screen.SETTINGS })
                            Screen.SETTINGS -> SettingsScreen(
                                state = state,
                                settings = settings,
                                theme = theme,
                                onTheme = {
                                    theme = it
                                    settings.theme = it
                                },
                                amoled = amoled,
                                onAmoled = {
                                    amoled = it
                                    settings.amoled = it
                                },
                                style = style,
                                onStyle = {
                                    style = it
                                    settings.style = it
                                },
                                onBack = { screen = Screen.HOME },
                                onSetup = { screen = Screen.SETUP },
                                onHealth = { screen = Screen.HEALTH },
                                onAgreement = { screen = Screen.AGREEMENT_VIEW },
                            )
                            Screen.SETUP -> SetupScreen(state = state, onBack = { screen = Screen.SETTINGS })
                            Screen.HEALTH -> HealthScreen(state = state, onBack = { screen = Screen.SETTINGS })
                            Screen.AGREEMENT_VIEW -> AgreementReadOnly(settings = settings, onBack = { screen = Screen.SETTINGS })
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        state.refresh()
        // One engine pass whenever the app is opened (also restores items if the data was cleared).
        lifecycleScope.launch(Dispatchers.IO) {
            Mirror.restoreIfNeeded(applicationContext)
            Guardian.tick(applicationContext, "open")
            runOnUiThread { state.refresh() }
            fillLogos()
        }
    }

    /** Older items that still show a letter instead of a logo. Only after the agreement is accepted. */
    private fun fillLogos() {
        lifecycleScope.launch(Dispatchers.IO) {
            if (AppSettings.get(applicationContext).agreementVersion >= AgreementText.VERSION) {
                AppLogos.backfill(applicationContext)
            }
        }
    }
}

enum class Screen { HOME, SETTINGS, SETUP, HEALTH, AGREEMENT_VIEW }
