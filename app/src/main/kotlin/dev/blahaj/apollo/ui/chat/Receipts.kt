package dev.blahaj.apollo.ui.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.RECEIPT_DELIVERED
import dev.blahaj.apollo.client.RECEIPT_READ
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.refused
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val FIRST_WAIT_MS = 5_000L
private const val LONGEST_WAIT_MS = 60_000L
private const val MESSAGE_KEY = "m-"

internal fun messageKey(seq: Long): String = "$MESSAGE_KEY$seq"

/** The line under my newest message. In a group it counts people, since they get there one by one. */
internal fun receiptLabel(message: Message, meId: String, group: Boolean): String {
    val others = message.receipts.filterKeys { !it.equals(meId, ignoreCase = true) }.values
    val read = others.count { it == RECEIPT_READ }
    // Who read it also got it.
    val delivered = read + others.count { it == RECEIPT_DELIVERED }
    return when {
        read > 0 -> if (group) "Read by $read" else "Read"
        delivered > 0 -> if (group) "Delivered to $delivered" else "Delivered"
        else -> "Sent"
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
