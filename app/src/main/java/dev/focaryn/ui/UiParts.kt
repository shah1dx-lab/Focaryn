package dev.focaryn.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A flat card: surface colour, thin outline, no shadow (so AMOLED black stays flat). */
@Composable
fun FCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Focary.colors
    val glass = Focary.glass
    val fill = when {
        !glass -> c.surface
        c.dark -> Color.White.copy(alpha = 0.06f)
        else -> Color.White.copy(alpha = 0.55f)
    }
    val edge = when {
        !glass -> BorderStroke(1.dp, c.outline)
        c.dark -> BorderStroke(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f))))
        else -> BorderStroke(1.dp, Brush.linearGradient(listOf(Color.White, c.outline)))
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = fill,
        contentColor = c.text,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = edge,
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

/** A quiet chip: the colour at 14% as the background and the colour as the text. */
@Composable
fun TagChip(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(chipBackground(color))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** Filled with the accent: the main action. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Focary.colors
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = c.accent,
            contentColor = c.onAccent,
            disabledContainerColor = c.outline,
            disabledContentColor = c.muted,
        ),
    ) { Text(text) }
}

/** Outlined: a secondary action. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
) {
    val c = Focary.colors
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, c.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.text, disabledContentColor = c.muted),
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(8.dp))
        }
        Text(text)
    }
}

/** Crimson outline: an action that cannot be undone, such as Make permanent. */
@Composable
fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Focary.colors
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, c.permanent),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.permanent, disabledContentColor = c.muted),
    ) { Text(text) }
}

/** Every action button has a (?) dot beside it. */
@Composable
fun WithHelp(helpId: String, modifier: Modifier = Modifier, button: @Composable () -> Unit) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        button()
        Box(modifier = Modifier.width(2.dp))
        HelpDot(helpId)
    }
}

/** A choice chip (lock type, length). Quiet: the colour at 14% when selected. */
@Composable
fun FChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = Focary.colors.accent) {
    val c = Focary.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label) },
        modifier = modifier,
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            labelColor = c.muted,
            disabledContainerColor = Color.Transparent,
            disabledLabelColor = c.muted.copy(alpha = 0.5f),
            selectedContainerColor = chipBackground(color),
            selectedLabelColor = color,
        ),
        border = BorderStroke(1.dp, if (selected) color.copy(alpha = 0.5f) else c.outline),
    )
}
