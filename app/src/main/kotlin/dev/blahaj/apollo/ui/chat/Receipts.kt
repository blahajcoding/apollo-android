package dev.blahaj.apollo.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.RECEIPT_DELIVERED
import dev.blahaj.apollo.client.RECEIPT_READ
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.refused
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val FIRST_WAIT_MS = 5_000L
private const val LONGEST_WAIT_MS = 60_000L
private const val MESSAGE_KEY = "m-"

internal fun messageKey(seq: Long): String = "$MESSAGE_KEY$seq"

/** How far my message got with the other people in the chat: everyone is in exactly one of the lists. */
internal data class ReceiptSummary(val read: List<String>, val delivered: List<String>, val waiting: List<String>) {
    private val total = read.size + delivered.size + waiting.size

    /** The line under the message. */
    fun label(group: Boolean): String = when {
        read.isNotEmpty() && !group -> "Read"
        read.isNotEmpty() && read.size == total -> "Read by everyone"
        read.isNotEmpty() -> "Read by ${read.size} of $total"
        total > 0 && waiting.isEmpty() -> "Delivered"
        else -> "Sent"
    }
}

/** Goes by the chat's members: who hasn't received the message yet is missing from its receipts, and who left still is in them. */
internal fun receiptSummary(message: Message, members: List<String>, meId: String): ReceiptSummary {
    val steps = message.receipts.mapKeys { it.key.lowercase() }
    val others = members.filter { !it.equals(meId, ignoreCase = true) }.distinctBy { it.lowercase() }
    fun at(step: Int) = others.filter { steps[it.lowercase()] == step }
    val read = at(RECEIPT_READ)
    val delivered = at(RECEIPT_DELIVERED)
    return ReceiptSummary(read, delivered, others - read.toSet() - delivered.toSet())
}

private const val MOST_READERS = 6

/** The faces of who read a group message. [count] also has those whose profile isn't known. */
@Composable
internal fun ReaderFaces(readers: List<UserProfile>, count: Int, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val shown = readers.take(MOST_READERS)
    Row(
        modifier = modifier.clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy((-5).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        shown.forEach { person ->
            Box(Modifier.size(26.dp).clip(CircleShape).background(scheme.surface), contentAlignment = Alignment.Center) {
                Avatar(person.id, person.name, 22.dp, revision = person.revision)
            }
        }
        if (count > shown.size) {
            Box(Modifier.clip(CircleShape).background(scheme.surface).padding(2.dp)) {
                Text(
                    text = "+${count - shown.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurface,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHighest)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

/** Who read a group message, who only got it, and who didn't yet. */
@Composable
internal fun ReceiptDetailsSheet(message: Message, room: Room, me: UserProfile, friends: List<UserProfile>, onDismiss: () -> Unit) {
    ApolloSheet(title = "Message info", onDismiss = onDismiss) { ReceiptDetails(message, room, me, friends) }
}

@Composable
internal fun ReceiptDetails(message: Message, room: Room, me: UserProfile, friends: List<UserProfile>) {
    val people = remember(room, me, friends) { groupMembers(room, me, friends).filter { it.id != me.id } }
    val summary = receiptSummary(message, people.map { it.id }, me.id)
    Column {
        for ((title, ids) in listOf("Read" to summary.read, "Delivered" to summary.delivered, "Sent" to summary.waiting)) {
            if (ids.isEmpty()) continue
            Text(
                text = "$title · ${ids.size}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp).semantics { heading() },
            )
            val inStep = people.filter { it.id in ids }
            inStep.forEachIndexed { index, person ->
                SegItem(
                    index = index,
                    count = inStep.size,
                    title = person.name,
                    supporting = person.profile?.let { "@${it.username}" },
                    leading = { Avatar(person.id, person.name, 40.dp, revision = person.profile?.revision) },
                    inSheet = true,
                )
                if (index < inStep.lastIndex) Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
            }
        }
        Text(
            text = "Read appears when someone views the message with read receipts on. Older app versions may only show Sent.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 16.dp),
        )
    }
}

/**
 * Sends read receipts for [unread] messages once they have been on screen: with the app in use and no other page on top. That they
 * arrived is reported by the repository.
 */
@Composable
internal fun ReadReceipts(repo: ApolloRepository, roomId: String, listState: LazyListState, unread: Set<Long>, enabled: Boolean) {
    val current by rememberUpdatedState(unread)
    val onTop = LocalPageOnTop.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val seen = remember(repo, roomId) { MutableStateFlow(emptySet<Long>()) }
    val done = remember(repo, roomId) { mutableSetOf<Long>() }
    LaunchedEffect(repo, roomId, listState, lifecycle, enabled, onTop) {
        if (!enabled || !onTop) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch {
                snapshotFlow {
                    listState.layoutInfo.visibleItemsInfo.mapNotNull { (it.key as? String)?.removePrefix(MESSAGE_KEY)?.toLongOrNull() }.filter { it in current }
                }.collect { visible -> seen.update { it + visible } }
            }
            seen.collect { all ->
                val new = (all - done).sorted()
                if (new.isNotEmpty()) {
                    sendReadReceipts(repo, roomId, new)
                    done.addAll(new)
                }
            }
        }
    }
}

/** Keeps trying for as long as the caller runs, unless the server refuses: then it would only do so again. */
internal suspend fun sendReadReceipts(repo: ApolloRepository, roomId: String, seqs: List<Long>) {
    var wait = FIRST_WAIT_MS
    while (true) {
        val error = repo.sendReadReceipts(roomId, seqs).exceptionOrNull() ?: return
        if (error.refused()) return
        delay(wait)
        wait = (wait * 2).coerceAtMost(LONGEST_WAIT_MS)
    }
}
