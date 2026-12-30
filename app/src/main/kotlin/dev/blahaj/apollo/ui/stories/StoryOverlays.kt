package dev.blahaj.apollo.ui.stories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.relativeTime
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.UnsupportedIcon
import dev.blahaj.apollo.ui.theme.Space

sealed interface ViewersUi {
    data object Loading : ViewersUi
    data class Loaded(val viewers: List<Pair<UserProfile, Long>>) : ViewersUi
    data class Error(val message: String) : ViewersUi
}

@Composable
fun OwnStoryMenu(
    pinned: Boolean,
    isPublic: Boolean,
    onTogglePin: () -> Unit,
    onToggleAudience: () -> Unit,
    onShare: () -> Unit,
    onCollaborators: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** Left out where the story isn't open. */
    onViewers: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val items = listOfNotNull(
        onViewers?.let { Triple("Viewers", R.drawable.ic_visibility, it) },
        Triple(if (pinned) "Unpin" else "Pin to profile", if (pinned) R.drawable.ic_keep_filled else R.drawable.ic_keep, onTogglePin),
        Triple(if (isPublic) "Make private" else "Make public", if (isPublic) R.drawable.ic_lock else R.drawable.ic_public, onToggleAudience),
        Triple("Share story", R.drawable.ic_send, onShare),
        Triple("Collaborators", R.drawable.ic_group_add, onCollaborators),
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MenuDefaults.GroupSpacing),
    ) {
        androidx.compose.material3.DropdownMenuGroup(
            shapes = MenuDefaults.groupShape(0, 2),
            modifier = Modifier.width(248.dp),
        ) {
            items.forEachIndexed { index, (label, icon, onClick) ->
                DropdownMenuItem(
                    onClick = onClick,
                    text = { Text(label) },
                    shape = MenuDefaults.itemShape(index, items.size).shape,
                    leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
                )
            }
        }
        androidx.compose.material3.DropdownMenuGroup(
            shapes = MenuDefaults.groupShape(1, 2),
            modifier = Modifier.width(248.dp),
        ) {
            DropdownMenuItem(
                onClick = onDelete,
                text = { Text("Delete story") },
                shape = MenuDefaults.itemShape(0, 1).shape,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = null,
                        tint = scheme.error,
                    )
                },
                colors = MenuDefaults.itemColors(textColor = scheme.error, leadingIconColor = scheme.error),
            )
        }
    }
}

@Composable
fun OthersStoryMenu(
    authorName: String,
    onViewProfile: () -> Unit,
    onShare: () -> Unit,
    onReport: () -> Unit,
    modifier: Modifier = Modifier,
    /** Set when the story is on my profile too. */
    onRemoveFromProfile: (() -> Unit)? = null,
) {
    val count = if (onRemoveFromProfile != null) 4 else 3
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(MenuDefaults.GroupSpacing)) {
        androidx.compose.material3.DropdownMenuGroup(
            shapes = MenuDefaults.groupShape(0, 1),
            modifier = Modifier.width(236.dp),
        ) {
            DropdownMenuItem(
                onClick = onViewProfile,
                text = { Text("View $authorName's profile") },
                shape = MenuDefaults.itemShape(0, count).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_person), contentDescription = null) },
            )
            DropdownMenuItem(
                onClick = onShare,
                text = { Text("Share story") },
                shape = MenuDefaults.itemShape(1, count).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_send), contentDescription = null) },
            )
            if (onRemoveFromProfile != null) {
                DropdownMenuItem(
                    onClick = onRemoveFromProfile,
                    text = { Text("Remove from my profile") },
                    shape = MenuDefaults.itemShape(2, count).shape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_group_off), contentDescription = null) },
                )
            }
            DropdownMenuItem(
                onClick = onReport,
                text = { Text("Report profile") },
                shape = MenuDefaults.itemShape(count - 1, count).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_flag), contentDescription = null) },
                trailingContent = { UnsupportedIcon() },
            )
        }
    }
}

@Composable
fun ViewersSheetContent(
    state: ViewersUi,
    nowSeconds: Long,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close viewers")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Viewers",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
                val count = (state as? ViewersUi.Loaded)?.viewers?.size
                if (count != null) {
                    Text(
                        text = if (count == 1) "1 viewer" else "$count viewers",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(Space.m))
        when (state) {
            ViewersUi.Loading -> CenterLoading(modifier = Modifier.fillMaxWidth().height(140.dp))
            is ViewersUi.Error -> Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onRetry) { Text("Try again") }
            }
            is ViewersUi.Loaded -> if (state.viewers.isEmpty()) {
                Text(
                    text = "No views yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    state.viewers.forEachIndexed { index, (person, viewedAt) ->
                        SegItem(
                            index = index,
                            count = state.viewers.size,
                            title = person.name,
                            supporting = "@${person.username}",
                            leading = { Avatar(person.id, person.name, 40.dp, revision = person.revision) },
                            trailing = {
                                Text(
                                    text = relativeTime(viewedAt, nowSeconds),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            },
                            inSheet = true,
                        )
                    }
                }
            }
        }
    }
}
