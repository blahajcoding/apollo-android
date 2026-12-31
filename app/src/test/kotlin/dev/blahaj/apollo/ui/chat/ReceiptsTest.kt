package dev.blahaj.apollo.ui.chat

import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.home.demoRepo
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptsTest {
    private class Repo(private val readFailures: MutableList<Throwable> = mutableListOf()) : ApolloRepository by demoRepo() {
        val calls = mutableListOf<String>()

        override suspend fun sendDeliveryReceipts(messageSeqs: List<Long>): Result<Unit> {
            calls += "arrived $messageSeqs"
            return Result.success(Unit)
        }

        override suspend fun sendReadReceipts(roomId: String, messageSeqs: List<Long>): Result<Unit> {
            calls += "read $messageSeqs"
            return readFailures.removeFirstOrNull()?.let { Result.failure(it) } ?: Result.success(Unit)
        }
    }

    private fun message(seq: Long, needsDelivery: Boolean? = null, needsRead: Boolean? = null) =
        Message(seq = seq, sender = "u", created = ApolloTime(1), needsDelivery = needsDelivery, needsRead = needsRead)

    @Test
    fun onlyWhatFailedIsRetried() = runTest {
        val repo = Repo(mutableListOf(IOException("offline"), ApolloApiException(503, "/viewed", null, null)))
        sendReceipts(repo, "r", listOf(message(1)))
        assertEquals(listOf("arrived [1]", "read [1]", "read [1]", "read [1]"), repo.calls)
    }

    @Test
    fun aRefusalIsNotRepeated() = runTest {
        val repo = Repo(mutableListOf(ApolloApiException(400, "/viewed", "Check the message list.", null)))
        sendReceipts(repo, "r", listOf(message(1)))
        assertEquals(listOf("arrived [1]", "read [1]"), repo.calls)
    }

    @Test
    fun messagesTheServerIsDoneWithAreLeftOut() = runTest {
        val repo = Repo()
        sendReceipts(repo, "r", listOf(message(1, needsDelivery = false, needsRead = false), message(2, needsDelivery = false, needsRead = true), message(3)))
        assertEquals(listOf("arrived [3]", "read [2, 3]"), repo.calls)
    }
}
