package dev.blahaj.apollo.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.MUTED_FOREVER
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.roomTitle
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.RoomAvatar
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [seconds] is null for until turned back on. */
internal enum class MuteFor(val label: String, val seconds: Long?) {
    Hour("For 1 hour", 3_600),
    EightHours("For 8 hours", 8 * 3_600),
    Day("For 24 hours", 24 * 3_600),
    Week("For 1 week", 7 * 24 * 3_600),
    Forever("Until I turn them back on", null),
    ;

    fun until(now: Long): Long = seconds?.let { now + it } ?: MUTED_FOREVER
}

fun Room.isMuted(now: Long): Boolean = mutedUntil?.let { it == MUTED_FOREVER || it > now } == true

/** "Notifications on", "Muted", or until when. */
fun muteStatus(room: Room, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val until = room.mutedUntil
    if (until == null || !room.isMuted(now)) return "Notifications on"
    if (until == MUTED_FOREVER) return "Muted"
    val end = Instant.ofEpochSecond(until).atZone(zone)
    val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
    val pattern = if (end.toLocalDate() == today) "HH:mm" else "EEE d MMM, HH:mm"
    return "Muted until " + end.format(DateTimeFormatter.ofPattern(pattern, Locale.UK))
}

/** Mutes one chat for a while, as on iPhone. A choice is saved at once and closes the sheet. */
@Composable
fun NotificationsSheet(room: Room, me: UserProfile?, friends: List<UserProfile>, now: Long, onDismiss: () -> Unit) {
    val repo = LocalRepo.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    ApolloSheet(title = "Notifications", onDismiss = onDismiss, fullHeight = true) {
        NotificationsSheetContent(room, me, friends, now, enabled = !saving) { until ->
            saving = true
            scope.launch {
                repo.setChatMuted(room.id, until).fold(
                    onSuccess = {
                        val done = muteStatus(room.copy(mutedUntil = until), System.currentTimeMillis() / 1000)
                        snackbar.show(if (repo.isDemo) "$done (demo)" else done)
                        onDismiss()
                    },
                    onFailure = {
                        saving = false
                        snackbar.show(it.userMessage())
                    },
                )
            }
        }
    }
}

@Composable
internal fun NotificationsSheetContent(
    room: Room,
    me: UserProfile?,
    friends: List<UserProfile>,
    now: Long,
    enabled: Boolean = true,
    onChoose: (Long) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val check: @Composable () -> Unit = { Icon(painterResource(R.drawable.ic_check), contentDescription = "Selected") }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoomAvatar(room, me, friends, size = 56.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(roomTitle(room, me, friends), style = MaterialTheme.typography.titleMediumEmphasized)
                Text(muteStatus(room, now), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(20.dp))
        SegItem(
            index = 0,
            count = 1,
            title = "Notifications on",
            leading = { SegIcon(R.drawable.ic_notifications) },
            trailing = if (!room.isMuted(now)) check else null,
            onClick = if (enabled) ({ onChoose(0) }) else null,
            inSheet = true,
        )
        SectionHeader(title = "Mute notifications", modifier = Modifier.fillMaxWidth())
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MuteFor.entries.forEachIndexed { index, choice ->
                SegItem(
                    index = index,
                    count = MuteFor.entries.size,
                    title = choice.label,
                    leading = { SegIcon(if (choice.seconds == null) R.drawable.ic_notifications_off else R.drawable.ic_schedule) },
                    trailing = if (choice.seconds == null && room.mutedUntil == MUTED_FOREVER) check else null,
                    onClick = if (enabled) ({ onChoose(choice.until(System.currentTimeMillis() / 1000)) }) else null,
                    inSheet = true,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Messages will still arrive and show as unread. This only changes your alerts for this conversation on your " +
                "other devices: Apollo for Android doesn't show alerts yet.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ClearChatDialog(room: Room, title: String, onDismiss: () -> Unit) {
    val repo = LocalRepo.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    ConfirmDialog(
        title = "Clear this chat?",
        body = "Past messages with $title disappear for you only. You can't get them back.",
        confirm = "Clear",
        onConfirm = {
            if (!busy) {
                busy = true
                scope.launchToTheEnd {
                    repo.clearChat(room.id).fold(
                        onSuccess = { snackbar.show(if (repo.isDemo) "Chat cleared (demo)" else "Chat cleared") },
                        onFailure = { snackbar.show(it.userMessage()) },
                    )
                    onDismiss()
                }
            }
        },
        onDismiss = onDismiss,
        destructive = true,
    )
}

/** For a change that can make the page, and so the dialog that asked for it, go away before the answer is dealt with. */
internal fun CoroutineScope.launchToTheEnd(block: suspend () -> Unit) {
    launch { withContext(NonCancellable) { block() } }
}

/** Asks before blocking. [onBusy] is told while it happens: shared chats may vanish before the page does. */
@Composable
fun BlockDialog(userId: String, name: String, onDismiss: () -> Unit, onBusy: (Boolean) -> Unit = {}, onBlocked: () -> Unit = {}) {
    val repo = LocalRepo.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    ConfirmDialog(
        title = "Block $name?",
        body = "This removes the friendship and hides shared chats and stories. You can unblock in Settings, under Profile privacy.",
        confirm = "Block",
        onConfirm = {
            if (!busy) {
                busy = true
                onBusy(true)
                scope.launchToTheEnd {
                    repo.setBlocked(userId, true).fold(
                        onSuccess = {
                            snackbar.show(if (repo.isDemo) "Blocked $name (demo)" else "Blocked $name")
                            onBlocked()
                        },
                        onFailure = {
                            onBusy(false)
                            snackbar.show(it.userMessage())
                        },
                    )
                    onDismiss()
                }
            }
        },
        onDismiss = onDismiss,
        destructive = true,
    )
}

/** Picks who in a group to block. */
@Composable
fun BlockMemberSheet(room: Room, me: UserProfile, friends: List<UserProfile>, onDismiss: () -> Unit, onPick: (GroupMember) -> Unit) {
    val members = remember(room, me, friends) { groupMembers(room, me, friends).filter { it.id != me.id } }
    ApolloSheet(title = "Block member", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            members.forEachIndexed { index, member ->
                SegItem(
                    index = index,
                    count = members.size,
                    title = member.name,
                    supporting = member.detail.takeIf { it.isNotEmpty() },
                    leading = { Avatar(member.id, member.name, 40.dp, revision = member.profile?.revision) },
                    onClick = { onPick(member) },
                    inSheet = true,
                    verified = member.profile?.verified == true,
                )
            }
        }
    }
}
