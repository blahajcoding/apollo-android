package dev.blahaj.apollo.ui.events

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ui.components.UnsupportedIcon

data class ApolloMenuItem(
    val label: String,
    val onClick: () -> Unit,
    @DrawableRes val icon: Int? = null,
    val destructive: Boolean = false,
    val unsupported: Boolean = false,
)

/** Grouped M3 dropdown menu (section 3.13): groups separated by GroupSpacing. */
@Composable
fun ApolloMenuPopup(
    expanded: Boolean,
    onDismiss: () -> Unit,
    groups: List<List<ApolloMenuItem>>,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(MenuDefaults.GroupSpacing)) {
            groups.forEachIndexed { groupIndex, items ->
                if (items.isEmpty()) return@forEachIndexed
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupIndex, groups.size)) {
                    items.forEachIndexed { itemIndex, item ->
                        val color = if (item.destructive) scheme.error else scheme.onSurface
                        DropdownMenuItem(
                            onClick = {
                                onDismiss()
                                item.onClick()
                            },
                            text = { Text(item.label, color = color) },
                            shape = MenuDefaults.itemShape(itemIndex, items.size).shape,
                            leadingIcon = item.icon?.let { icon ->
                                {
                                    Icon(
                                        painter = painterResource(icon),
                                        contentDescription = null,
                                        tint = color,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                            trailingContent = if (item.unsupported) {
                                { UnsupportedIcon() }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
        if (groups.size > 1) Spacer(Modifier.height(2.dp))
    }
}
