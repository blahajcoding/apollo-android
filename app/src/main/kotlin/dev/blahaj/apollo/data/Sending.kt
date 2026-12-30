package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloApiException
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** What is being sent. [large] things take long enough that people leave the app meanwhile. */
class SendingItem(val title: String, val large: Boolean = false)

/** Something that wasn't sent while nobody was looking, and where to find it. */
sealed interface NotSent {
    data class ToChat(val roomId: String) : NotSent
    data class Story(val draftId: String) : NotSent
}

/**
 * Everything on its way to Apollo. While there is something, [SendingService] keeps the app running, so leaving it, locking the phone or
 * swiping it away doesn't stop a send.
 */
class Sending(
    private val foreground: StateFlow<Boolean> = MutableStateFlow(true),
    private val onStart: () -> Unit = {},
    private val onNotSent: (NotSent) -> Unit = {},
) {
    private val _now = MutableStateFlow<List<SendingItem>>(emptyList())
    val now: StateFlow<List<SendingItem>> = _now

    suspend fun <T> during(item: SendingItem, block: suspend () -> T): T {
        _now.update { it + item }
        onStart()
        try {
            return block()
        } finally {
            _now.update { it - item }
        }
    }

    /**
     * Out of sight nobody can tap Retry, so a lost connection gets a few more chances. Waits, then says whether to try again. With the
     * app open the answer is no: the person sees the failure at once and decides.
     */
    suspend fun waitToTryAgain(error: Throwable?, tries: Int): Boolean {
        if (foreground.value || error !is IOException || error is ApolloApiException) return false
        val wait = WAITS_MS.getOrNull(tries) ?: return false
        withTimeoutOrNull(wait) { foreground.first { it } }
        return true
    }

    fun notSent(what: NotSent) {
        if (!foreground.value) onNotSent(what)
    }

    private companion object {
        val WAITS_MS = listOf(5_000L, 20_000L, 60_000L)
    }
}
