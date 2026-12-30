package dev.blahaj.apollo.ui.notes

import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.AppSnackbar
import dev.blahaj.apollo.ui.home.demoRepo
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesLogicTest {
    private val oldNote = Note("note-old", "me", "old text", 10_000, 3, 0)
    private val newNote = Note("note-new", "me", "new text", 20_000, 0, 0)

    @Test
    fun replaceFlowDeletesThenSets() = runBlocking {
        val calls = mutableListOf<String>()
        val outcome = publishNote(
            existing = oldNote,
            text = "new text",
            deleteNote = { id ->
                calls.add("delete:$id")
                Result.success(Unit)
            },
            setNote = { text ->
                calls.add("set:$text")
                Result.success(newNote)
            },
        )
        assertEquals(NotePublishOutcome.Posted(newNote), outcome)
        assertEquals(listOf("delete:note-old", "set:new text"), calls)
    }

    @Test
    fun deleteFailureKeepsOldNoteAndDoesNotSet() = runBlocking {
        val calls = mutableListOf<String>()
        val outcome = publishNote(
            existing = oldNote,
            text = "new text",
            deleteNote = {
                calls.add("delete")
                Result.failure(IOException("Could not delete"))
            },
            setNote = {
                calls.add("set")
                Result.success(newNote)
            },
        )
        assertEquals(NotePublishOutcome.Failed("Could not delete"), outcome)
        assertEquals(listOf("delete"), calls)
    }

    @Test
    fun secondCallFailureReportsOldRemovedAndRetryOnlySets() = runBlocking {
        val calls = mutableListOf<String>()
        var attempts = 0
        val setNote: suspend (String) -> Result<Note> = { text ->
            calls.add("set:$text")
            attempts++
            if (attempts == 1) Result.failure(IOException("Server rejected the note"))
            else Result.success(newNote)
        }
        val outcome = publishNote(
            existing = oldNote,
            text = "new text",
            deleteNote = {
                calls.add("delete:$it")
                Result.success(Unit)
            },
            setNote = setNote,
        )
        assertEquals(NotePublishOutcome.ReplacedButFailed("Server rejected the note"), outcome)
        assertEquals(listOf("delete:note-old", "set:new text"), calls)
        val retry = retryPublishNote("new text", setNote)
        assertEquals(NotePublishOutcome.Posted(newNote), retry)
        assertEquals(listOf("delete:note-old", "set:new text", "set:new text"), calls)
    }

    @Test
    fun newNoteWithoutExistingDoesNotDelete() = runBlocking {
        var deletes = 0
        val outcome = publishNote(
            existing = null,
            text = "hello",
            deleteNote = {
                deletes++
                Result.success(Unit)
            },
            setNote = { Result.success(newNote) },
        )
        assertEquals(NotePublishOutcome.Posted(newNote), outcome)
        assertEquals(0, deletes)
    }

    @Test
    fun validationAndExpiryLabels() {
        assertTrue(noteCanShare("hi"))
        assertFalse(noteCanShare("   "))
        assertFalse(noteCanShare("x".repeat(61)))
        assertEquals(60, noteInput("x".repeat(80)).length)
        assertEquals("Expires in 23 h 49 min", noteExpiryLabel(10_000 + 23 * 3600 + 49 * 60, 10_000))
        assertEquals("Expires in 42 min", noteExpiryLabel(10_000 + 42 * 60, 10_000))
        assertEquals("Expires in 0 min", noteExpiryLabel(9_000, 10_000))
    }

    @Test
    fun noteReplyReusesClientIdAndCreatesRoomOnce() = runBlocking {
        var roomCalls = 0
        val sentClientIds = mutableListOf<String>()
        var attempt = 0
        val createRoom: suspend (String) -> Result<String> = {
            roomCalls++
            Result.success("room-reply")
        }
        val sendMessage: suspend (String, String, String) -> Result<Long?> = { _, _, clientId ->
            sentClientIds.add(clientId)
            attempt++
            if (attempt == 1) Result.failure(IOException("timeout")) else Result.success(42L)
        }

        val first = attemptNoteReply(
            ownerId = "owner",
            message = "Replying to your note: \"hi\"\nhello",
            clientId = "draft-1",
            roomId = null,
            newClientId = { "draft-2" },
            createRoom = createRoom,
            sendMessage = sendMessage,
        )
        assertFalse(first.sent)
        assertEquals("draft-1", first.clientId)
        assertEquals("room-reply", first.roomId)
        assertEquals(1, roomCalls)

        val second = attemptNoteReply(
            ownerId = "owner",
            message = "Replying to your note: \"hi\"\nhello",
            clientId = first.clientId,
            roomId = first.roomId,
            newClientId = { "draft-2" },
            createRoom = createRoom,
            sendMessage = sendMessage,
        )
        assertTrue(second.sent)
        assertEquals(1, roomCalls)
        assertEquals(listOf("draft-1", "draft-1"), sentClientIds)
        assertEquals("draft-2", second.clientId)
        assertEquals("room-reply", second.roomId)

        val changedText = attemptNoteReply(
            ownerId = "owner",
            message = "Replying to your note: \"hi\"\nedited",
            clientId = second.clientId,
            roomId = null,
            newClientId = { "draft-3" },
            createRoom = createRoom,
            sendMessage = sendMessage,
        )
        assertTrue(changedText.sent)
        assertEquals(2, roomCalls)
        assertEquals(listOf("draft-1", "draft-1", "draft-2"), sentClientIds)
        assertEquals("draft-3", changedText.clientId)
    }

    private class ComposerRepo(delegate: DemoApolloRepository) : ApolloRepository by delegate {
        var deletes = 0
        var sets = 0
        var failSet = true
        override suspend fun deleteNote(noteId: String): Result<Unit> {
            deletes++
            return Result.success(Unit)
        }

        override suspend fun setNote(text: String): Result<Note> {
            sets++
            return if (failSet) Result.failure(IOException("Server rejected the note"))
            else Result.success(Note("new", "me", text, 20_000, 0, 0))
        }
    }

    @Test
    fun composerKeepsDraftAndOldRemovedStateAndRetryDoesNotDeleteAgain() {
        val repo = ComposerRepo(demoRepo())
        val controller = NoteComposerController(CoroutineScope(Dispatchers.Unconfined))
        val snackbar = AppSnackbar()
        controller.open()
        controller.onTextChange("Fresh thought")
        controller.submit(repo, oldNote, snackbar)

        val failed = controller.state.value
        assertTrue(failed.oldRemoved)
        assertEquals("Fresh thought", failed.text)
        assertEquals(NoteComposerController.OLD_REMOVED_MESSAGE, failed.statusMessage)
        assertEquals(1, repo.deletes)
        assertEquals(1, repo.sets)
        assertNotNull(failed.statusMessage)

        repo.failSet = false
        controller.submit(repo, null, snackbar)
        val posted = controller.state.value
        assertFalse(posted.open)
        assertFalse(posted.oldRemoved)
        assertEquals("", posted.text)
        assertEquals(1, repo.deletes)
        assertEquals(2, repo.sets)
    }

    @Test
    fun aNoteDraftNeverReachesTheNextAccount() {
        val controller = NoteComposerController(CoroutineScope(Dispatchers.Unconfined))
        fun account() = dev.blahaj.apollo.data.DemoApolloRepository(CoroutineScope(Dispatchers.Unconfined))
        val first = account()
        controller.bind(first)
        controller.open()
        controller.onTextChange("private thought")
        controller.bind(first)
        assertEquals("private thought", controller.state.value.text)
        controller.bind(account())
        assertEquals("", controller.state.value.text)
        assertFalse(controller.state.value.open)
    }
}
