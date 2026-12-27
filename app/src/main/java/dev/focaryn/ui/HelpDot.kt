package dev.focaryn.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The (?) dot. Opens a bottom sheet with a title and a few plain sentences from [Help]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpDot(id: String, modifier: Modifier = Modifier) {
    val c = Focary.colors
    var open by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = "Help") { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .border(1.dp, c.muted.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.muted)
        }
    }
    if (open) {
        ModalBottomSheet(onDismissRequest = { open = false }, containerColor = c.surface) {
            Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
                Text(Help.title(id), style = MaterialTheme.typography.titleMedium, color = c.text)
                Spacer(Modifier.height(8.dp))
                Text(Help.text(id), style = MaterialTheme.typography.bodyMedium, color = c.text)
            }
        }
    }
}
