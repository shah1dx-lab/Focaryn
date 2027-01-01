package dev.focaryn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import dev.focaryn.data.UiStyle
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import dev.focaryn.data.ThemeMode

/**
 * The colour tokens. The brand green is NOT here on purpose:
 * it is used only by the launcher icon and the About screen.
 */
@Immutable
class FocaryColors(
    val background: Color,
    val surface: Color,
    val outline: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val permanent: Color,
    val date: Color,
    val drand: Color,
    val schedule: Color,
    val tabApps: Color,
    val tabSites: Color,
    val tabLog: Color,
    val ok: Color,
    val dark: Boolean,
    val amoled: Boolean,
)

val LightTokens = FocaryColors(
    background = Color(0xFFF6F7F9),
    surface = Color(0xFFFFFFFF),
    outline = Color(0xFFD9DCE1),
    text = Color(0xFF14171C),
    muted = Color(0xFF5B6370),
    accent = Color(0xFF3E63DD),
    onAccent = Color(0xFFFFFFFF),
    permanent = Color(0xFFC93C44),
    date = Color(0xFFA8681A),
    drand = Color(0xFF6E4FD1),
    schedule = Color(0xFFB5367F),
    tabApps = Color(0xFF3E63DD),
    tabSites = Color(0xFF168A96),
    tabLog = Color(0xFF5F6F86),
    ok = Color(0xFF2F8F5E),
    dark = false,
    amoled = false,
)

val DarkTokens = FocaryColors(
    background = Color(0xFF101216),
    surface = Color(0xFF181B21),
    outline = Color(0xFF2A2F38),
    text = Color(0xFFE8EAEE),
    muted = Color(0xFF9AA3B0),
    accent = Color(0xFF7C9BFF),
    onAccent = Color(0xFF0B0F1A),
    permanent = Color(0xFFFF7A80),
    date = Color(0xFFF2B84B),
    drand = Color(0xFFA996FF),
    schedule = Color(0xFFF08AC4),
    tabApps = Color(0xFF7C9BFF),
    tabSites = Color(0xFF4CC9D6),
    tabLog = Color(0xFF9FB0C8),
    ok = Color(0xFF5DC28F),
    dark = true,
    amoled = false,
)

/** Pure black background, flat cards with a thin outline, no tonal elevation. */
val AmoledTokens = FocaryColors(
    background = Color(0xFF000000),
    surface = Color(0xFF0A0A0B),
    outline = Color(0xFF1E2026),
    text = Color(0xFFECEEF1),
    muted = Color(0xFF8E97A5),
    accent = DarkTokens.accent,
    onAccent = DarkTokens.onAccent,
    permanent = DarkTokens.permanent,
    date = DarkTokens.date,
    drand = DarkTokens.drand,
    schedule = DarkTokens.schedule,
    tabApps = DarkTokens.tabApps,
    tabSites = DarkTokens.tabSites,
    tabLog = DarkTokens.tabLog,
    ok = DarkTokens.ok,
    dark = true,
    amoled = true,
)

/** Quiet chips: the colour at 14% as the background, the colour itself as the text. */
fun chipBackground(c: Color): Color = c.copy(alpha = 0.14f)

val LocalFocary = staticCompositionLocalOf { LightTokens }

val LocalGlass = staticCompositionLocalOf { false }

object Focary {
    val colors: FocaryColors
        @Composable get() = LocalFocary.current

    val glass: Boolean
        @Composable get() = LocalGlass.current

    /** The colour behind a whole screen. Glass draws one soft backdrop, so screens stay see-through. */
    val screen: Color
        @Composable get() = if (LocalGlass.current) Color.Transparent else LocalFocary.current.background
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun FocarynTheme(
    mode: ThemeMode,
    amoled: Boolean,
    style: UiStyle = UiStyle.MATERIAL,
    content: @Composable () -> Unit,
) {
    val t = when (mode) {
        ThemeMode.LIGHT -> LightTokens
        ThemeMode.DARK -> if (amoled) AmoledTokens else DarkTokens
    }
    val scheme = if (t.dark) {
        darkColorScheme(
            primary = t.accent,
            onPrimary = t.onAccent,
            primaryContainer = t.surface,
            onPrimaryContainer = t.text,
            secondary = t.muted,
            onSecondary = t.background,
            secondaryContainer = t.surface,
            onSecondaryContainer = t.text,
            tertiary = t.drand,
            background = t.background,
            onBackground = t.text,
            surface = t.surface,
            onSurface = t.text,
            surfaceVariant = t.surface,
            onSurfaceVariant = t.muted,
            surfaceTint = Color.Transparent,
            outline = t.outline,
            outlineVariant = t.outline,
            error = t.permanent,
            onError = t.background,
            surfaceBright = t.surface,
            surfaceDim = t.background,
            surfaceContainer = t.surface,
            surfaceContainerHigh = t.surface,
            surfaceContainerHighest = t.surface,
            surfaceContainerLow = t.surface,
            surfaceContainerLowest = t.background,
        )
    } else {
        lightColorScheme(
            primary = t.accent,
            onPrimary = t.onAccent,
            primaryContainer = t.surface,
            onPrimaryContainer = t.text,
            secondary = t.muted,
            onSecondary = t.background,
            secondaryContainer = t.surface,
            onSecondaryContainer = t.text,
            tertiary = t.drand,
            background = t.background,
            onBackground = t.text,
            surface = t.surface,
            onSurface = t.text,
            surfaceVariant = t.surface,
            onSurfaceVariant = t.muted,
            surfaceTint = Color.Transparent,
            outline = t.outline,
            outlineVariant = t.outline,
            error = t.permanent,
            onError = t.onAccent,
            surfaceBright = t.surface,
            surfaceDim = t.background,
            surfaceContainer = t.surface,
            surfaceContainerHigh = t.surface,
            surfaceContainerHighest = t.surface,
            surfaceContainerLow = t.surface,
            surfaceContainerLowest = t.surface,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !t.dark
                controller.isAppearanceLightNavigationBars = !t.dark
            }
        }
    }

    val glass = style == UiStyle.GLASS
    CompositionLocalProvider(LocalFocary provides t, LocalGlass provides glass) {
        MaterialTheme(colorScheme = scheme) {
            if (glass) {
                // Soft colour glows for the cards to show through. No live blur, so it stays smooth.
                val glow = if (t.dark) 0.22f else 0.16f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(t.background)
                        .background(
                            Brush.linearGradient(
                                listOf(t.accent.copy(alpha = glow), Color.Transparent, t.drand.copy(alpha = glow)),
                            ),
                        ),
                ) { content() }
            } else {
                content()
            }
        }
    }
}
