package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.UserProfile
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationsTest {
    private val me = UserProfile("user-me", "Me", "me")
    private val mina = UserProfile("user-mina", "Mina", "mina")

    private fun message(seq: Long, text: String = "m$seq", sender: String = mina.id) =
        Message(seq = seq, sender = sender, text = text, created = ApolloTime(seq))

    private var state = AppState(
        friends = listOf(mina),
        rooms = listOf(Room("r1", listOf(PersonRef(mina.id, mina)), canSend = true, messages = listOf(message(1), message(2, sender = me.id)))),
        stories = listOf(Story("s1", mina.id)),
    )
    private var refuse = false
    private var seq: Long? = null

    private val server = FakeServer().also { server ->
        server.handler = { rec ->
            when {
                rec.path == "/me" -> server.ok(rec, profileJson(me))
                rec.path == "/state" -> server.ok(rec, stateJson(state))
                refuse -> server.ok(rec, """{"error":"Not now."}""", code = 400)
                rec.path.endsWith("/edit") -> server.ok(rec, """{"ok":true,"seq":2,"revision":1}""")
                else -> server.ok(rec, seq?.let { """{"ok":true,"seq":$it}""" } ?: """{"ok":true}""")
            }
        }
    }

    private suspend fun TestScope.repo() =
        LiveApolloRepository(testClient(server), backgroundScope, autoStart = false).also { it.refresh() }

    private fun bodies(path: String) = server.records.filter { it.path == path }.map { it.body }

    @Test
    fun aMarkIsClearedWithItsOwnReminder() = runTest {
        val repo = repo()
        state = state.copy(rooms = state.rooms.map { it.copy(unread = true, reminder = "MARK") })
        repo.setChatUnread("r1", true).getOrThrow()
        assertTrue(bodies("/rooms/r1/unread").single()!!.startsWith("""{"through":2,"marker":"""))
        state = state.copy(rooms = state.rooms.map { it.copy(unread = false, reminder = null) })
        repo.setChatUnread("r1", false).getOrThrow()
        assertTrue(bodies("/rooms/r1").single()!!.startsWith("""{"action":"read","through":2,"reminder":"""))
        assertFalse(repo.state.value!!.rooms.single().unread)
    }

    @Test
    fun aClearedChatStaysEmptyEvenIfTheServerIsBehind() = runTest {
        val repo = repo()
        repo.clearChat("r1").getOrThrow()
        assertEquals("""{"action":"clear","through":2}""", bodies("/rooms/r1").single())
        repo.refresh()
        assertEquals(emptyList<Message>(), repo.state.value!!.rooms.single().messages)
        state = state.copy(rooms = state.rooms.map { it.copy(messages = listOf(message(3))) })
        repo.refresh()
        assertEquals(listOf(3L), repo.state.value!!.rooms.single().messages.map { it.seq })
    }

    @Test
    fun aChatClearedElsewhereIsEmptyHereToo() {
        val room = state.rooms.single()
        assertEquals(emptyList<Message>(), mergeRoom(room, room.copy(messages = emptyList())).messages)
        assertEquals(2, mergeRoom(room, room.copy(messages = listOf(message(2)))).messages.size)
    }

    @Test
    fun anEditNamesTheVersionItReplaces() = runTest {
        val repo = repo()
        repo.editMessage(2, "Better", "c1").getOrThrow()
        assertEquals("""{"clientID":"c1","revision":0,"text":"Better"}""", bodies("/messages/2/edit").single())
        state = state.copy(rooms = state.rooms.map { it.copy(messages = listOf(message(1), message(2, "Better", me.id).copy(editCount = 1))) })
        repo.refresh()
        repo.editMessage(2, "Best", "c2").getOrThrow()
        assertEquals("""{"clientID":"c2","revision":1,"text":"Best"}""", bodies("/messages/2/edit").last())
        refuse = true
        assertTrue(repo.editMessage(2, "No", "c3").isFailure)
        assertEquals("Better", repo.state.value!!.rooms.single().messages.last().text)
    }

    @Test
    fun typingIsOnlyToldWhenAllowedAndStopsWithTheSameNonce() = runTest {
        val repo = repo()
        repo.setTyping("r1", false)
        repo.setTyping("r1", true)
        repo.setTyping("r1", false)
        while (bodies("/rooms/r1/typing").size < 2) kotlinx.coroutines.yield()
        val (start, stop) = bodies("/rooms/r1/typing").map { it!! }
        val nonce = start.substringAfter("nonce\":\"").substringBefore('"')
        assertEquals("""{"active":true,"nonce":"$nonce","after":2}""", start)
        assertEquals("""{"active":false,"nonce":"$nonce"}""", stop)
        state = state.copy(chatActivity = ChatActivity(typing = false, receipts = true))
        repo.refresh()
        repo.setTyping("r1", true)
        repo.setChatPinned("r1", true).getOrThrow()
        assertEquals(2, bodies("/rooms/r1/typing").size)
    }

    @Test
    fun aVoiceMessageWaitsIsRetriedAndArrives() = runTest {
        val repo = repo()
        val audio = byteArrayOf(0, 0, 0, 16) + "ftypM4A ".toByteArray() + ByteArray(4)
        refuse = true
        assertTrue(repo.sendVoice("r1", audio, 2.5, "c9").isFailure)
        val waiting = repo.pendingMessages.value.getValue("r1").single()
        assertTrue(waiting.state is PendingStatus.Failed)
        assertEquals(2.5, waiting.voiceSeconds!!, 0.0)
        refuse = false
        seq = 7
        assertEquals(7L, repo.retryPending("r1", "c9").getOrThrow())
        assertTrue(repo.pendingMessages.value.isEmpty())
        assertEquals(1, bodies("/rooms/r1").distinct().size)
        assertEquals(2, bodies("/rooms/r1").size)
        val message = repo.state.value!!.rooms.single().messages.last()
        assertEquals(listOf(7L, 2.5, me.id), listOf(message.seq, message.voiceDuration, message.sender))
    }

    @Test
    fun blockingAndRefusalsShowInTheState() = runTest {
        val repo = repo()
        refuse = true
        assertEquals("Not now.", repo.setBlocked(mina.id, true).exceptionOrNull()!!.userMessage())
        assertEquals(listOf(mina.id), repo.state.value!!.friends.map { it.id })
        refuse = false
        state = state.copy(friends = emptyList(), blocked = listOf(mina), rooms = emptyList())
        repo.setBlocked(mina.id, true).getOrThrow()
        assertEquals("""{"user":"${mina.id}","blocked":true}""", bodies("/blocks").last())
        assertEquals(listOf(mina.id), repo.state.value!!.blocked.map { it.id })
        assertNull(repo.state.value!!.friends.firstOrNull())
    }

    @Test
    fun severalThingsArriveInOrderEvenAfterAFailure() = runTest {
        val repo = repo()
        val picture = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1)
        val mp4 = byteArrayOf(0, 0, 0, 16) + "ftypisom".toByteArray() + ByteArray(4)
        var made = 0
        val items = listOf(
            Outgoing(photoJpeg = picture, clientId = "a"),
            Outgoing(video = VideoToSend(4.0, picture) { made++; PreparedVideo(mp4, picture) }, clientId = "b"),
            Outgoing(text = "The caption", clientId = "c"),
        )
        // The video is refused, so the caption must not overtake it.
        val normal = server.handler
        var next = 10L
        var refuseVideo = true
        server.handler = { rec ->
            when {
                rec.path == "/rooms/r1/video" && refuseVideo -> server.ok(rec, """{"error":"Not now."}""", code = 400)
                rec.path.startsWith("/rooms/r1") -> server.ok(rec, """{"ok":true,"seq":${next++}}""")
                else -> normal(rec)
            }
        }
        assertTrue(repo.sendInOrder("r1", items).isFailure)
        assertEquals(listOf("b", "c"), repo.pendingMessages.value.getValue("r1").map { it.clientId })
        assertTrue(repo.pendingMessages.value.getValue("r1").all { it.state is PendingStatus.Failed })
        assertEquals(1, bodies("/rooms/r1").size)
        refuseVideo = false
        // Retrying the caption sends the video first.
        repo.retryPending("r1", "c").getOrThrow()
        assertTrue(repo.pendingMessages.value.isEmpty())
        assertEquals(1, made)
        assertEquals(2, bodies("/rooms/r1/video").distinct().size + bodies("/rooms/r1").size - 1)
        assertTrue(bodies("/rooms/r1").last()!!.contains("The caption"))
        val arrived = repo.state.value!!.rooms.single().messages.takeLast(3)
        assertEquals(listOf(10L, 11L, 12L), arrived.map { it.seq })
        assertEquals(listOf(null, 4.0, null), arrived.map { it.videoDuration })
        assertEquals("The caption", arrived.last().text)
    }
}
