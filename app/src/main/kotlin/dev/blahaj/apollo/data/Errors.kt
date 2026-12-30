package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloApiException
import kotlinx.coroutines.CancellationException

internal fun Throwable.userMessage(): String = when (this) {
    is ApolloApiException -> apiMessage?.takeIf { it.isNotBlank() } ?: message?.takeIf { it.isNotBlank() } ?: "Request failed ($status)"
    else -> message?.takeIf { it.isNotBlank() } ?: "Something went wrong"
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
