package dev.blahaj.apollo.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import dev.blahaj.apollo.ui.theme.reducedMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.BlastStatus
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.ConfirmDialog

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlastSheet(
    friends: List<UserProfile>,
    blastStatus: BlastStatus?,
    nowSeconds: Long,
    sending: Boolean,
    onSend: (text: String, recipientIds: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var selectedIds by remember(friends) { mutableStateOf(friends.map { it.id }.toSet()) }
    var askConfirm by remember { mutableStateOf(false) }

    val nextAvailable = blastStatus?.nextAvailable?.epochSeconds
    val locked = nextAvailable != null && nextAvailable > nowSeconds

    if (askConfirm) {
        ConfirmDialog(
            title = "Send weekly Blast?",
            body = "This sends your message to ${selectedIds.size} ${if (selectedIds.size == 1) "friend" else "friends"}. You get one Blast per week.",
            confirm = "Send Blast",
            onConfirm = {
                askConfirm = false
                onSend(text.trim(), selectedIds.toList())
            },
            onDismiss = { askConfirm = false },
        )
    }

    ApolloSheet(title = "Send a Blast", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (locked) {
                Text(
                    text = "You've already used your weekly Blast. Check back later when it's available again.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = "Send one message to multiple friends at once.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Blast message") },
                enabled = !sending && !locked,
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recipients (${selectedIds.size}/${friends.size})",
                    style = MaterialTheme.typography.labelLarge,
                )
                if (friends.isNotEmpty()) {
                    TextButton(
                        enabled = !sending && !locked,
                        onClick = {
                            selectedIds = if (selectedIds.size == friends.size) emptySet()
                            else friends.map { it.id }.toSet()
                        },
                    ) {
                        Text(if (selectedIds.size == friends.size) "Clear all" else "Select all")
                    }
                }
            }
            if (friends.isEmpty()) {
                Text(
                    text = "Add some friends first to send a Blast.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                ) {
                    items(friends, key = { it.id }) { friend ->
                        val checked = friend.id in selectedIds
                        val reduced = reducedMotion()
                        val rowBg by animateColorAsState(
                            targetValue = if (checked) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else Color.Transparent,
                            animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "blastRecipientBg",
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(rowBg)
                                .clickable(enabled = !sending && !locked) {
                                    selectedIds = if (checked) selectedIds - friend.id else selectedIds + friend.id
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                enabled = !sending && !locked,
                                onCheckedChange = {
                                    selectedIds = if (checked) selectedIds - friend.id else selectedIds + friend.id
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(friend.name, style = MaterialTheme.typography.bodyLarge)
                                friend.username?.let { handle ->
                                    Text(
                                        text = "@$handle",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Button(
                shapes = ButtonDefaults.shapes(),
                enabled = !sending && !locked && text.isNotBlank() && selectedIds.isNotEmpty(),
                onClick = { askConfirm = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (sending) "Sending..." else "Review & send Blast")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
