package dev.blahaj.apollo.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.MessageNoteReply
import dev.blahaj.apollo.client.Note

data class NoteReplyUi(val title: String, val subtitle: String, val available: Boolean)

fun noteReplyUi(reply: MessageNoteReply, notes: List<Note>, mine: Boolean): NoteReplyUi {
    val id = reply.id?.takeIf { it.isNotBlank() }
    val note = id?.let { wanted -> notes.firstOrNull { it.id.equals(wanted, ignoreCase = true) } }
    val text = note?.text?.trim()?.takeIf { it.isNotEmpty() }
    val title = if (mine) "You replied to their note" else "Replied to your note"
    return if (text != null) NoteReplyUi(title, text, available = true)
    else NoteReplyUi("Note unavailable", title, available = false)
}

@Composable
fun NoteReplyContent(ui: NoteReplyUi, contentColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(contentColor.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (ui.available) R.drawable.ic_speaker_notes else R.drawable.ic_visibility_off),
                contentDescription = null,
                tint = contentColor.copy(alpha = 0.78f),
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(ui.title, style = MaterialTheme.typography.titleMediumEmphasized, color = contentColor)
            Text(
                ui.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor.copy(alpha = 0.78f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
