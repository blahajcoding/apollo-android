package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloApiException
import java.io.IOException
import kotlinx.coroutines.CancellationException

internal fun Throwable.userMessage(): String = when (this) {
    is ApolloApiException -> apiMessage?.takeIf { it.isNotBlank() } ?: message?.takeIf { it.isNotBlank() } ?: "Request failed ($status)"
    else -> message?.takeIf { it.isNotBlank() } ?: "Something went wrong"
}

/** Trying again won't help: neither the connection nor a busy server was the problem. */
internal fun Throwable.refused(): Boolean = when (this) {
    is ApolloApiException -> status != 429 && status < 500
    else -> this !is IOException
}

internal fun <T> resultOf(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

internal suspend fun <T> suspendResultOf(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
