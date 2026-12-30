package dev.blahaj.apollo.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import dev.blahaj.apollo.ui.components.SearchField
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.stories.SEARCH_FROM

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
    maxSelected: Int = Int.MAX_VALUE,
    note: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    var selected by remember { mutableStateOf(initialSelected.toSet()) }
    var search by remember { mutableStateOf("") }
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
        if (note != null) {
            Text(text = note, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
        }
        if (friends.size > SEARCH_FROM) {
            SearchField(value = search, onValueChange = { search = it }, placeholder = "Search friends")
            Spacer(Modifier.height(16.dp))
        }
        if (maxSelected != Int.MAX_VALUE && friends.isNotEmpty()) {
            Text(text = "${selected.size} of $maxSelected selected", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(12.dp))
        }
        val wanted = search.trim().removePrefix("@")
        val shown = friends.filter { it.name.contains(wanted, ignoreCase = true) || it.username.contains(wanted, ignoreCase = true) }
        if (friends.isNotEmpty() && shown.isEmpty()) {
            Text(text = "No friends match.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        if (friends.isEmpty()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                shown.forEachIndexed { index, friend ->
                    val checked = friend.id in selected
                    SegItem(
                        index = index,
                        count = shown.size,
                        title = friend.name,
                        supporting = "@${friend.username}",
                        leading = { Avatar(friend.id, friend.name, 40.dp, revision = friend.revision) },
                        trailing = { Checkbox(checked = checked, onCheckedChange = null, enabled = checked || selected.size < maxSelected) },
                        onClick = {
                            selected = when {
                                checked -> selected - friend.id
                                selected.size < maxSelected -> selected + friend.id
                                else -> selected
                            }
                        },
                        inSheet = true,
                        verified = friend.verified == true,
                    )
                }
            }
        }
    }
}
