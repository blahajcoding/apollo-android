package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloJson
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageNoteReply
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NoteReplySendingTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val now = 1_800_000_000L
    private val server = FakeServer()
    private val scopes = mutableListOf<CoroutineScope>()
    private val room = Room(id = "r1", canSend = true)
    private var state = AppState(rooms = listOf(room))

    @After
    fun stop() = scopes.forEach { it.cancel() }

    private fun dir() = File(folder.root, "outbox")
    private fun outbox() = Outbox(dir()) { error("no video") }
    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
    private fun repo(): LiveApolloRepository =
        LiveApolloRepository(testClient(server), scope(), autoStart = false, clock = { now }, outbox = outbox())

    private fun serve(send: (FakeServer.Recorded) -> okhttp3.Response) {
        server.handler = { rec ->
            when (rec.path) {
                "/me" -> server.ok(rec, profileJson(UserProfile("me", "Me", "me")))
                "/state" -> server.ok(rec, stateJson(state))
                else -> send(rec)
            }
        }
    }

    private suspend fun until(what: () -> Boolean) = withTimeout(8_000) { while (!what()) delay(5) }
    private fun posts() = server.records.filter { it.method == "POST" && it.path == "/rooms/r1" }

    @Test
    fun noteReplyKeepsItsReferenceWhileSendingAndAfterRestartingToRetry() = runBlocking {
        val release = CountDownLatch(1)
        serve {
            release.await(5, TimeUnit.SECONDS)
            throw IOException("no route")
        }
        val first = repo()
        first.refresh()
        val sending = async(Dispatchers.Default) { first.replyToNote("r1", "n1", "Nice one", clientId = "c1") }
        until { first.pendingMessages.value["r1"]?.isNotEmpty() == true && File(dir(), "c1.json").exists() }
        val pending = first.pendingMessages.value.getValue("r1").single()
        assertEquals(PendingStatus.Sending, pending.state)
        assertEquals(MessageNoteReply("n1"), pending.noteReply)
        release.countDown()
        assertTrue(sending.await().isFailure)
        assertTrue(first.pendingMessages.value.getValue("r1").single().state is PendingStatus.Failed)
        until { File(dir(), "c1.json").let { it.exists() && it.readText().contains("failed") } }

        // A manual retry in the same session sends the same reply again.
        first.retryPending("r1", "c1")
        assertEquals(2, posts().size)
        until { File(dir(), "c1.json").exists() }
        scopes.first().cancel()
        first.close()

        serve { rec -> server.ok(rec, """{"ok":true,"seq":9}""") }
        val second = repo()
        until { second.pendingMessages.value["r1"]?.size == 1 }
        assertEquals(MessageNoteReply("n1"), second.pendingMessages.value.getValue("r1").single().noteReply)
        second.refresh()
        val restored = second.pendingMessages.value.getValue("r1")
        if (restored.isNotEmpty() && restored.single().state is PendingStatus.Failed) {
            second.retryPending("r1", "c1").getOrThrow()
        }
        until { second.state.value?.rooms?.single()?.messages?.any { it.seq == 9L } == true }
        assertEquals(MessageNoteReply("n1"), second.state.value!!.rooms.single().messages.single().noteReply)
        for (post in posts()) {
            assertEquals(
                ApolloJson.parseToJsonElement("""{"clientID":"c1","autoRead":false,"requestReceipts":true,"text":"Nice one","noteReply":"n1"}"""),
                ApolloJson.parseToJsonElement(post.body),
            )
        }
    }

    @Test
    fun mediaAndOldOutboxEntriesAreSentAsPlainMessages() = runBlocking {
        dir().mkdirs()
        File(dir(), "old.json").writeText(
            """{"clientId":"old","roomId":"r1","order":1,"createdAt":$now,"text":"Old message","failed":"Not sent yet"}""",
        )
        val picture = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1)
        val stored = outbox()
        val old = stored.load().single()
        assertNull(old.noteReply)
        val photo = PendingMessage(
            clientId = "photo", roomId = "r1", text = "Photo", photoJpeg = picture, createdAt = now,
            state = PendingStatus.Failed("Not sent yet"), noteReply = MessageNoteReply("n1"),
        )
        assertNull(photo.textNoteReply)
        stored.sync(listOf(old, photo))

        var seq = 10
        serve { rec -> server.ok(rec, """{"ok":true,"seq":${seq++}}""") }
        val repo = repo()
        until { repo.pendingMessages.value["r1"]?.size == 2 }
        repo.refresh()
        repo.retryPending("r1", "old").getOrThrow()
        repo.retryPending("r1", "photo").getOrThrow()
        assertEquals(2, posts().size)
        for (post in posts()) {
            val body: JsonObject = ApolloJson.parseToJsonElement(post.body).jsonObject
            assertNull(body["noteReply"])
        }
        assertTrue(repo.state.value!!.rooms.single().messages.all { it.noteReply == null })
    }

    @Test
    fun receivedNoteRepliesComeFromStateAndHistory() = runBlocking {
        state = AppState(rooms = listOf(room.copy(messages = listOf(
            Message(seq = 5, sender = "friend", text = "Reply", created = ApolloTime(now), noteReply = MessageNoteReply("n1")),
        ))))
        serve { rec ->
            if (rec.path == "/rooms/r1/history") server.ok(rec,
                """{"messages":[{"seq":2,"sender":"friend","text":"Earlier","created":1,"noteReply":{"id":"n2"}}]}""",
            ) else error("unexpected")
        }
        val repo = repo()
        repo.refresh()
        repo.getRoomHistory("r1", before = 5).getOrThrow()
        assertEquals(
            listOf(MessageNoteReply("n2"), MessageNoteReply("n1")),
            repo.state.value!!.rooms.single().messages.map { it.noteReply },
        )
    }
}
