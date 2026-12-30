package dev.blahaj.apollo.ui.chat

import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.client.RoomHistoryResponse
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.data.PendingMessage
import dev.blahaj.apollo.data.PendingStatus
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FailingSendRepo(
    private val delegate: DemoApolloRepository,
    private val clock: Long,
) : ApolloRepository by delegate {
    private val _pending = MutableStateFlow<Map<String, List<PendingMessage>>>(emptyMap())
    override val pendingMessages: StateFlow<Map<String, List<PendingMessage>>> = _pending
    var retries = 0

    override suspend fun sendMessage(
        roomId: String,
        text: String?,
        photoJpeg: ByteArray?,
        snap: Boolean?,
        gifId: String?,
        reply: MessageQuote?,
        mentions: List<UserMention>?,
        clientId: String,
    ): Result<Long?> {
        _pending.value = mapOf(
            roomId to listOf(
                PendingMessage(
                    clientId = clientId,
                    roomId = roomId,
                    text = text,
                    photoJpeg = photoJpeg,
                    snap = snap,
                    gifId = gifId,
                    reply = reply,
                    mentions = mentions,
                    createdAt = clock,
                    state = PendingStatus.Failed("No connection"),
                ),
            ),
        )
        return Result.failure(IOException("No connection"))
    }

    override suspend fun retryPending(roomId: String, clientId: String): Result<Long?> {
        retries++
        val pending = _pending.value[roomId]?.firstOrNull { it.clientId == clientId }
            ?: return Result.failure(NoSuchElementException("Message not found."))
        val result = delegate.sendMessage(
            roomId = pending.roomId,
            text = pending.text,
            photoJpeg = pending.photoJpeg,
            snap = pending.snap,
            gifId = pending.gifId,
            reply = pending.reply,
            mentions = pending.mentions,
            clientId = pending.clientId,
        )
        if (result.isSuccess) _pending.value = emptyMap()
        return result
    }
}

class ChatBehaviorTest : ScreenshotTest() {
    @Test
    fun sendFailureShowsRetryAndRetrySucceeds() {
        val delegate = demoRepo()
        val repo = FailingSendRepo(delegate, FIXED_NOW)
        compose.setContent {
            UiEnv(repo = repo) { ChatScreen("room-mina") }
        }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("Hello there")
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Send").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Not sent")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Retry").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Hello there")).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, repo.retries)
        assertEquals(emptyMap<String, List<PendingMessage>>(), repo.pendingMessages.value)
    }

    @Test
    fun unsendAsksForConfirmationThenMarksUnsent() {
        val repo = demoRepo()
        compose.setContent {
            UiEnv(repo = repo) { ChatScreen("room-mina") }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Not yet. Going on Saturday.", substring = true)
            .performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("Unsend").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Unsend this message?").assertExists()
        compose.onNodeWithText("Unsend").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("You unsent a message")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun reactionChipStartsBelowMessageText() {
        val repo = demoRepo()
        compose.setContent {
            UiEnv(repo = repo) { ChatScreen("room-mina") }
        }
        compose.waitForIdle()
        val textBottom = compose
            .onNodeWithText("Also, bring the tote bag if you can.", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
            .bottom
        val chipTop = compose
            .onNodeWithText("👍")
            .fetchSemanticsNode()
            .boundsInRoot
            .top
        assertTrue(
            "reaction chip top ($chipTop) must be >= message text bottom ($textBottom)",
            chipTop >= textBottom,
        )
    }

    @Test
    fun everyFailedPendingShowsRetryAndDeleteAndDeleteDiscards() {
        val delegate = demoRepo()
        val repo = PendingMessagesRepo(delegate)
        compose.setContent {
            UiEnv(repo = repo) { ChatScreen("room-mina") }
        }
        compose.waitForIdle()
        assertEquals(2, compose.onAllNodes(hasText("Not sent")).fetchSemanticsNodes().size)
        assertEquals(2, compose.onAllNodes(hasText("Retry")).fetchSemanticsNodes().size)
        assertEquals(2, compose.onAllNodes(hasText("Delete")).fetchSemanticsNodes().size)
        compose.onAllNodes(hasText("Delete"))[0].performClick()
        compose.waitForIdle()
        assertEquals(1, repo.discarded.size)
        assertTrue(repo.discarded.single() in listOf("failed-1", "failed-2"))
        assertEquals(1, compose.onAllNodes(hasText("Delete")).fetchSemanticsNodes().size)
    }

    @Test
    fun earlierHistoryPageDoesNotComeFromAScreenLocalList() {
        val delegate = demoRepo()
        val repo = HistorySourceRepo(delegate)
        compose.setContent {
            UiEnv(repo = repo) { ChatScreen("room-history") }
        }
        compose.waitUntil(5_000) { repo.historyCalls > 0 }
        compose.waitForIdle()
        assertEquals(1, repo.historyCalls)
        assertTrue(compose.onAllNodes(hasText(repo.keptText)).fetchSemanticsNodes().isNotEmpty())
        assertTrue(
            "repository room is the only source; older returned page must not be appended locally",
            compose.onAllNodes(hasText(repo.olderText)).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun leavingOldChatDoesNotClearNewActiveRoom() {
        val repo = ActiveRoomRepo(demoRepo())
        val showA = mutableStateOf(true)
        val showB = mutableStateOf(false)
        compose.setContent {
            UiEnv(repo = repo) {
                if (showA.value) key("a") { ChatScreen("room-mina") }
                if (showB.value) key("b") { ChatScreen("room-theo") }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { showB.value = true }
        compose.waitForIdle()
        assertEquals("room-theo", repo.calls.lastOrNull())
        compose.runOnIdle { showA.value = false }
        compose.waitForIdle()
        assertEquals("room-theo", repo.calls.lastOrNull())
        assertEquals(listOf("room-mina", "room-theo"), repo.calls)
    }

    @Test
    fun reactionOverrideClearsWhenRequestEnds() {
        val repo = NoStateUpdateReactionRepo(demoRepo())
        compose.setContent {
            UiEnv(repo = repo) { ChatScreen("room-mina") }
        }
        compose.waitForIdle()
        compose.onNodeWithText("👍").performClick()
        compose.waitForIdle()
        assertTrue(
            "after the request ends the server state (still 👍) must show, not the stale optimistic override",
            compose.onAllNodes(hasText("👍")).fetchSemanticsNodes().isNotEmpty(),
        )
    }
}

private class PendingMessagesRepo(private val delegate: DemoApolloRepository) : ApolloRepository by delegate {
    val discarded = mutableListOf<String>()
    private val _pending = MutableStateFlow(
        mapOf(
            "room-mina" to listOf(
                PendingMessage(
                    clientId = "failed-1",
                    roomId = "room-mina",
                    text = "First failed",
                    createdAt = FIXED_NOW - 20,
                    state = PendingStatus.Failed("No connection"),
                ),
                PendingMessage(
                    clientId = "failed-2",
                    roomId = "room-mina",
                    text = "Second failed",
                    createdAt = FIXED_NOW - 10,
                    state = PendingStatus.Failed("No connection"),
                ),
            ),
        ),
    )
    override val pendingMessages: StateFlow<Map<String, List<PendingMessage>>> = _pending

    override fun discardPending(roomId: String, clientId: String) {
        discarded.add(clientId)
        _pending.value = _pending.value[roomId]?.filterNot { it.clientId == clientId }?.let { remaining ->
            if (remaining.isEmpty()) _pending.value - roomId else _pending.value + (roomId to remaining)
        } ?: _pending.value
    }
}

private class HistorySourceRepo(private val delegate: DemoApolloRepository) : ApolloRepository by delegate {
    private val baseState = delegate.state.value!!
    private val baseRoom = baseState.rooms.first { it.id == "room-mina" }
    private val keptMessage = baseRoom.messages.last()
    private val olderMessage = baseRoom.messages.first()
    val keptText = keptMessage.text.orEmpty()
    val olderText = olderMessage.text.orEmpty()
    var historyCalls = 0

    private val _state = MutableStateFlow<AppState?>(
        baseState.copy(
            rooms = listOf(
                baseRoom.copy(
                    id = "room-history",
                    messages = listOf(keptMessage),
                    hasEarlier = true,
                ),
            ),
        ),
    )
    override val state: StateFlow<AppState?> = _state

    override suspend fun getRoomHistory(roomId: String, before: Long?): Result<RoomHistoryResponse> {
        historyCalls++
        return Result.success(RoomHistoryResponse(messages = listOf(olderMessage), hasEarlier = false))
    }

    override fun discardPending(roomId: String, clientId: String) = Unit
}

private class ActiveRoomRepo(private val delegate: DemoApolloRepository) : ApolloRepository by delegate {
    val calls = mutableListOf<String?>()
    override fun setActiveRoom(roomId: String?) {
        calls.add(roomId)
        delegate.setActiveRoom(roomId)
    }
}

private class NoStateUpdateReactionRepo(private val delegate: DemoApolloRepository) : ApolloRepository by delegate {
    override suspend fun reactMessage(seq: Long, reaction: String): Result<List<MessageReaction>> {
        // Returns a server list without changing the room state, as if the follow-up sync was slow.
        return Result.success(emptyList())
    }
}
