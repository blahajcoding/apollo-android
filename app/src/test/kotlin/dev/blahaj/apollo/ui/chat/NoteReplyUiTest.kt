package dev.blahaj.apollo.ui.chat

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageNoteReply
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.RoomHistoryResponse
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.PendingMessage
import dev.blahaj.apollo.data.PendingStatus
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import dev.blahaj.apollo.ui.notes.NoteViewSheet
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteReplyUiTest : ScreenshotTest() {
    private class NotesRepo(val base: dev.blahaj.apollo.data.DemoApolloRepository = demoRepo()) : ApolloRepository by base {
        val initial = base.state.value!!
        val mutableState = MutableStateFlow<AppState?>(initial)
        val mutablePending = MutableStateFlow<Map<String, List<PendingMessage>>>(emptyMap())
        override val state = mutableState
        override val pendingMessages = mutablePending
        val replies = mutableListOf<Triple<String, String, String>>()
        var fail = false

        override suspend fun replyToNote(roomId: String, noteId: String, text: String, clientId: String): Result<Long?> {
            replies += Triple(roomId, noteId, text)
            if (fail) return Result.failure(IOException("No connection"))
            return base.replyToNote(roomId, noteId, text, clientId)
        }

        override suspend fun getRoomHistory(roomId: String, before: Long?): Result<RoomHistoryResponse> =
            Result.success(RoomHistoryResponse(messages = emptyList()))

        override suspend fun refresh() = Unit

        override suspend fun retryPending(roomId: String, clientId: String): Result<Long?> {
            mutablePending.value = mutablePending.value.mapValues { (_, list) ->
                list.map { if (it.clientId == clientId) it.copy(state = PendingStatus.Sending) else it }
            }
            return Result.success(null)
        }
    }

    private fun count(text: String) =
        compose.onAllNodes(hasText(text) or androidx.compose.ui.test.hasContentDescription(text, substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes().size

    private fun assertShown(text: String) {
        assertTrue("Expected to see: " + text, count(text) > 0)
    }

    @Test
    fun chatShowsNoteRepliesIncludingPendingAndMissingNotes() {
        val repo = NotesRepo()
        val me = repo.me.value!!
        val room = repo.initial.rooms.first { it.id == "room-mina" }
        val friend = repo.initial.friends.first { it.id != me.id }
        val notes = listOf(
            Note(id = "mine", owner = me.id, text = "My original note", expires = FIXED_NOW + 3600, score = 0, vote = 0),
            Note(id = "theirs", owner = friend.id, text = "Their original note", expires = FIXED_NOW + 3600, score = 0, vote = 0),
        )
        fun message(seq: Long, sender: String, text: String, note: MessageNoteReply?) =
            Message(seq = seq, sender = sender, text = text, created = ApolloTime(FIXED_NOW + seq), noteReply = note)
        val messages = listOf(
            message(10001, friend.id, "Incoming reply", MessageNoteReply("mine")),
            message(10002, me.id, "Outgoing reply", MessageNoteReply("theirs")),
            message(10003, friend.id, "Old reply survives", MessageNoteReply("deleted")),
        )
        repo.mutableState.value = repo.initial.copy(
            notes = notes,
            rooms = repo.initial.rooms.map { if (it.id == room.id) it.copy(messages = messages, hasEarlier = false) else it },
        )
        repo.mutablePending.value = mapOf(room.id to listOf(
            PendingMessage(
                clientId = "pending-note", roomId = room.id, text = "Pending reply", createdAt = FIXED_NOW + 20000,
                state = PendingStatus.Failed("No connection"), noteReply = MessageNoteReply("theirs"),
            ),
        ))
        compose.setContent { UiEnv(repo = repo) { ChatScreen(room.id) } }
        compose.waitForIdle()

        assertShown("Replied to your note")
        assertShown("My original note")
        assertShown("You replied to their note")
        assertShown("Their original note")
        assertShown("Note unavailable")
        assertShown("Old reply survives")
        assertEquals(2, compose.onAllNodes(hasText("You replied to their note"), useUnmergedTree = true).fetchSemanticsNodes().size)

        compose.onNodeWithText("Retry").performClick()
        compose.waitForIdle()
        assertEquals(PendingStatus.Sending, repo.mutablePending.value.getValue(room.id).single().state)
        assertEquals(2, compose.onAllNodes(hasText("You replied to their note"), useUnmergedTree = true).fetchSemanticsNodes().size)

        compose.runOnIdle { repo.mutableState.value = repo.mutableState.value!!.copy(notes = emptyList()) }
        compose.waitForIdle()
        assertEquals(4, compose.onAllNodes(hasText("Note unavailable"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, count("Their original note"))
        assertShown("Incoming reply")
        assertShown("Pending reply")
    }

    @Test
    fun noteSheetSendsOnlyTheReplyTextWithTheNote() {
        val repo = NotesRepo()
        val note = repo.initial.notes.first { it.id == "note-mina" }
        var dismissed = false
        repo.fail = true
        compose.setContent { UiEnv(repo = repo) { NoteViewSheet(note.id, onDismiss = { dismissed = true }) } }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("  Sounds fun  ")
        compose.onNodeWithContentDescription("Send reply").performClick()
        compose.waitUntil(5_000) { repo.replies.size == 1 }
        compose.waitForIdle()
        assertEquals(false, dismissed)

        repo.fail = false
        compose.onNodeWithContentDescription("Send reply").performClick()
        compose.waitUntil(5_000) { dismissed }
        assertEquals(2, repo.replies.size)
        assertEquals(repo.replies[0], repo.replies[1])
        val (roomId, noteId, text) = repo.replies.last()
        assertEquals(note.id, noteId)
        assertEquals("Sounds fun", text)
        val sent = repo.base.state.value!!.rooms.first { it.id == roomId }.messages.last()
        assertEquals("Sounds fun", sent.text)
        assertEquals(MessageNoteReply(note.id), sent.noteReply)
    }

    @Test
    fun fallbackDoesNotHideWhoReplied() = runBlocking {
        val repo = demoRepo()
        val note = repo.state.value!!.notes.first { it.id == "note-mina" }
        assertEquals(
            NoteReplyUi("You replied to their note", note.text, true),
            noteReplyUi(MessageNoteReply(note.id.uppercase()), listOf(note), mine = true),
        )
        assertEquals(
            NoteReplyUi("Note unavailable", "Replied to your note", false),
            noteReplyUi(MessageNoteReply(), listOf(note), mine = false),
        )
    }
}
