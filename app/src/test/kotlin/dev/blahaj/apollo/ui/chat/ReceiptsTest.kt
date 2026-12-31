package dev.blahaj.apollo.ui.chat

import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithText
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

class ReceiptsTest : ScreenshotTest() {
    private class Repo(
        private val delegate: DemoApolloRepository = demoRepo(),
        private val failures: MutableList<Throwable> = mutableListOf(),
        messages: List<Message> = emptyList(),
        receipts: Boolean = true,
    ) : ApolloRepository by delegate {
        val read = mutableListOf<List<Long>>()
        override val state: StateFlow<AppState?> = MutableStateFlow(
            delegate.state.value!!.let { state ->
                state.copy(
                    chatActivity = ChatActivity(typing = true, receipts = receipts),
                    rooms = state.rooms.map { if (it.id == "room-mina") it.copy(messages = messages) else it },
                )
            },
        )

        override suspend fun sendReadReceipts(roomId: String, messageSeqs: List<Long>): Result<Unit> {
            read += messageSeqs
            return failures.removeFirstOrNull()?.let { Result.failure(it) } ?: Result.success(Unit)
        }
    }

    private fun incoming(count: Int) = (1L..count).map {
        Message(seq = it, sender = "user-mina", text = "Message $it", created = ApolloTime(it), needsDelivery = true, needsRead = true)
    }

    private fun mine(vararg receipts: Pair<String, Int>) = Message(seq = 1, sender = "me", created = ApolloTime(1), receipts = mapOf(*receipts))

    @Test
    fun labelsFollowTheFurthestStep() {
        assertEquals("Sent", receiptLabel(mine(), "me", group = false))
        assertEquals("Sent", receiptLabel(mine("a" to 0), "me", group = false))
        assertEquals("Delivered", receiptLabel(mine("a" to 1), "me", group = false))
        assertEquals("Read", receiptLabel(mine("a" to 2), "me", group = false))
        assertEquals("Sent", receiptLabel(mine("ME" to 2), "me", group = false))
        assertEquals("Delivered to 2", receiptLabel(mine("a" to 1, "b" to 1, "c" to 0), "me", group = true))
        assertEquals("Read by 1", receiptLabel(mine("a" to 1, "b" to 2), "me", group = true))
    }

    @Test
    fun aLostConnectionIsRetriedAndARefusalIsNot() = runTest {
        val flaky = Repo(failures = mutableListOf(IOException("offline"), ApolloApiException(503, "/viewed", null, null)))
        sendReadReceipts(flaky, "r", listOf(1))
        assertEquals(3, flaky.read.size)
        val refusing = Repo(failures = mutableListOf(ApolloApiException(400, "/viewed", "Check the message list.", null)))
        sendReadReceipts(refusing, "r", listOf(1))
        assertEquals(1, refusing.read.size)
    }

    @Test
    fun onlyMessagesOnScreenAreReadAndOnlyWhileTheChatIsOnTop() {
        val repo = Repo(messages = incoming(60))
        val onTop = mutableStateOf(false)
        compose.setContent {
            UiEnv(repo = repo) { CompositionLocalProvider(LocalPageOnTop provides onTop.value) { ChatScreen("room-mina") } }
        }
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
        assertTrue(repo.read.isEmpty())
        compose.runOnIdle { onTop.value = true }
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            repo.read.isNotEmpty()
        }
        compose.waitForIdle()
        val read = repo.read.flatten()
        assertTrue("$read", 60L in read)
        assertFalse("$read", 1L in read)
        assertEquals(read.distinct(), read)
    }

    @Test
    fun nothingIsSentWithReceiptsTurnedOff() {
        val repo = Repo(messages = incoming(3), receipts = false)
        compose.setContent { UiEnv(repo = repo) { ChatScreen("room-mina") } }
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
        assertTrue(repo.read.isEmpty())
    }

    @Test
    fun myNewestMessageSaysItWasRead() {
        val delegate = demoRepo()
        val mine = Message(seq = 9, sender = delegate.me.value!!.id, text = "See you there", created = ApolloTime(9), receipts = mapOf("user-mina" to 2))
        compose.setContent { UiEnv(repo = Repo(delegate, messages = listOf(mine))) { ChatScreen("room-mina") } }
        compose.waitForIdle()
        compose.onNodeWithText("Read").assertExists()
    }
}
