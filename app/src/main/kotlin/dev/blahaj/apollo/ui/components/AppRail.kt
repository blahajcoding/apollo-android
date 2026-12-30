package dev.blahaj.apollo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.nav.Tab

/** The tabs of [AppToolbar] at the side of a wide window, where thumbs are. */
@Composable
fun AppRail(
    selected: Tab,
    me: UserProfile?,
    chatsUnread: Int,
    requests: Int,
    onTab: (Tab) -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    NavigationRail(
        modifier = modifier.fillMaxHeight(),
        containerColor = scheme.surfaceContainer,
        header = {
            FloatingActionButton(
                onClick = onCreate,
                modifier = Modifier.padding(top = 12.dp),
                shape = CircleShape,
                containerColor = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = "New story", modifier = Modifier.size(28.dp))
            }
        },
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            RailTab(Tab.Chats, selected, "Chats", if (chatsUnread > 0) "Chats, $chatsUnread unread" else "Chats", chatsUnread > 0, onTab) {
                RailIcon(if (it) R.drawable.ic_chat_bubble_filled else R.drawable.ic_chat_bubble)
            }
            RailTab(Tab.Events, selected, "Events", "Events", false, onTab) {
                RailIcon(if (it) R.drawable.ic_calendar_month_filled else R.drawable.ic_calendar_month)
            }
            RailTab(Tab.Search, selected, "Search", if (requests > 0) "Search, $requests friend requests" else "Search", requests > 0, onTab) {
                RailIcon(if (it) R.drawable.ic_search_filled else R.drawable.ic_search)
            }
            RailTab(Tab.You, selected, "You", "You", false, onTab) {
                if (me != null) Avatar(me.id, me.name, 24.dp, revision = me.revision) else RailIcon(R.drawable.ic_person)
            }
        }
    }
}

@Composable
private fun RailIcon(icon: Int) = Icon(painterResource(icon), contentDescription = null)

@Composable
private fun RailTab(
    tab: Tab,
    selected: Tab,
    label: String,
    description: String,
    badge: Boolean,
    onTab: (Tab) -> Unit,
    icon: @Composable (Boolean) -> Unit,
) {
    NavigationRailItem(
        selected = tab == selected,
        onClick = { onTab(tab) },
        icon = { BadgedBox(badge = { if (badge) Badge() }) { icon(tab == selected) } },
        // Said once, with the number, by the item itself.
        label = { Text(label, modifier = Modifier.clearAndSetSemantics { }) },
        modifier = Modifier.semantics { contentDescription = description },
    )
}
