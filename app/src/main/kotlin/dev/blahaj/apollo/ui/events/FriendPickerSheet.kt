package dev.blahaj.apollo.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.SegItem

/** Multi-select friend picker used by event invites and new-chat. */
@Composable
fun FriendPickerSheet(
    title: String,
    friends: List<UserProfile>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
    confirmLabel: String = "Invite",
    initialSelected: List<String> = emptyList(),
    emptyText: String = "No friends to invite yet.",
    allowEmpty: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    var selected by remember { mutableStateOf(initialSelected.toSet()) }
    ApolloSheet(
        title = title,
        onDismiss = onDismiss,
        action = {
            TextButton(
                onClick = { onConfirm(selected.toList()) },
                enabled = allowEmpty || selected.isNotEmpty(),
                shapes = ButtonDefaults.shapes(),
            ) { Text(confirmLabel) }
        },
    ) {
        if (friends.isEmpty()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                friends.forEachIndexed { index, friend ->
                    val checked = friend.id in selected
                    SegItem(
                        index = index,
                        count = friends.size,
                        title = friend.name,
                        supporting = "@${friend.username}",
                        leading = { Avatar(friend.id, friend.name, 40.dp, revision = friend.revision) },
                        trailing = { Checkbox(checked = checked, onCheckedChange = null) },
                        onClick = {
                            selected = if (checked) selected - friend.id else selected + friend.id
                        },
                        inSheet = true,
                    )
                }
            }
        }
    }
}
