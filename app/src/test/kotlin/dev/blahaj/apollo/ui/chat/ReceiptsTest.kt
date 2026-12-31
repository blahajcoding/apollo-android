package dev.blahaj.apollo.ui.chat

import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.SheetShotFrame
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

    private fun label(group: Boolean, members: List<String>, vararg receipts: Pair<String, Int>) =
        receiptSummary(mine(*receipts), members, "me").label(group)

    @Test
    fun aDirectChatFollowsTheFurthestStep() {
        val a = listOf("a")
        assertEquals("Sent", label(false, a))
        assertEquals("Sent", label(false, a, "a" to 0))
        assertEquals("Delivered", label(false, a, "A" to 1))
        assertEquals("Read", label(false, a, "a" to 2))
        assertEquals("Sent", label(false, a, "ME" to 2))
    }

    @Test
    fun aGroupIsComparedWithItsMembers() {
        val people = listOf("me", "a", "b", "c", "d")
        assertEquals("Sent", label(true, people, "a" to 1, "b" to 1, "c" to 1))
        assertEquals("Delivered", label(true, people, "a" to 1, "b" to 1, "c" to 1, "d" to 1))
        assertEquals("Read by 2 of 4", label(true, people, "a" to 2, "b" to 2, "c" to 1))
        assertEquals("Read by 1 of 4", label(true, people, "a" to 2, "left the group" to 2))
        assertEquals("Read by everyone", label(true, people, "a" to 2, "b" to 2, "c" to 2, "d" to 2))
        assertEquals("Sent", label(true, listOf("me")))
    }

    private fun group(): Pair<DemoApolloRepository, Room> {
        val repo = demoRepo()
        val room = repo.state.value!!.rooms.first { it.id == "room-group-weekend" }
        val steps = room.members.map { it.id }.zip(listOf(2, 2, 1)).toMap()
        val sent = Message(seq = 900, sender = repo.me.value!!.id, text = "Seven at the station?", created = ApolloTime(FIXED_NOW), receipts = steps)
        return repo to room.copy(messages = listOf(sent))
    }

    @Test
    fun tappingAGroupMessageOrItsReadersAsksWhoReadIt() {
        val (repo, room) = group()
        val asked = mutableListOf<Long>()
        compose.setContent {
            UiEnv(repo = repo) {
                ChatContent(room, repo.me.value!!, repo.state.value!!.friends, room.messages, emptyList(), now = FIXED_NOW, onShowReceipts = { asked += it.seq })
            }
        }
        compose.onNodeWithText("Read by 2 of 4").performClick()
        compose.onNodeWithContentDescription("Seven at the station?", substring = true).performClick()
        assertEquals(listOf(900L, 900L), asked)
    }

    @Test
    fun detailsPutEveryoneUnderTheirStep() {
        val (repo, room) = group()
        compose.setContent {
            UiEnv(repo = repo) { SheetShotFrame("Message info") { ReceiptDetails(room.messages.single(), room, repo.me.value!!, repo.state.value!!.friends) } }
        }
        for (title in listOf("Read · 2", "Delivered · 1", "Sent · 1")) compose.onNodeWithText(title).assertExists()
        compose.onRoot().captureRoboImage("../.crew/shots/receipt_details.png")
    }

    @Test
    fun groupReaders() = shot("chat_group_readers") {
        val (repo, room) = group()
        val friends = repo.state.value!!.friends
        val many = room.copy(members = friends.map { PersonRef(it.id, it) } + PersonRef("unknown"))
        val sent = many.messages.single().copy(receipts = many.members.associate { it.id to 2 })
        UiEnv(repo = repo) { ChatContent(many, repo.me.value!!, friends, listOf(sent), emptyList(), now = FIXED_NOW) }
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
