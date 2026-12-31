package dev.blahaj.apollo.ui.chat

import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.data.ApolloRepository
import java.io.IOException
import kotlinx.coroutines.delay

private const val FIRST_WAIT_MS = 5_000L
private const val LONGEST_WAIT_MS = 60_000L

/**
 * Tells the senders of [incoming] that their messages arrived and were read, except where the server says it already knows.
 * Keeps trying for as long as the caller runs while the connection or the server is the problem.
 */
internal suspend fun sendReceipts(repo: ApolloRepository, roomId: String, incoming: List<Message>) {
    var arrived = incoming.filter { it.needsDelivery != false }.map { it.seq }
    var read = incoming.filter { it.needsRead != false }.map { it.seq }
    var wait = FIRST_WAIT_MS
    while (true) {
        if (arrived.isNotEmpty() && !repo.sendDeliveryReceipts(arrived).worthRetrying()) arrived = emptyList()
        if (read.isNotEmpty() && !repo.sendReadReceipts(roomId, read).worthRetrying()) read = emptyList()
        if (arrived.isEmpty() && read.isEmpty()) return
        delay(wait)
        wait = (wait * 2).coerceAtMost(LONGEST_WAIT_MS)
    }
}

/** A refusal would only be repeated. */
private fun Result<Unit>.worthRetrying(): Boolean = when (val error = exceptionOrNull()) {
    is ApolloApiException -> error.status == 429 || error.status >= 500
    else -> error is IOException
}
