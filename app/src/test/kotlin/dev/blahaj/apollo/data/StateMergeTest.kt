package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryPoll
import dev.blahaj.apollo.client.UserProfile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StateMergeTest {
    private fun message(seq: Long) = Message(seq = seq, sender = "u-2", text = "m$seq", created = ApolloTime(seq))
    private fun room(vararg seqs: Long, hasEarlier: Boolean? = null, clearedThrough: Long? = null) =
        Room(id = "r", messages = seqs.map(::message), hasEarlier = hasEarlier, clearedThrough = clearedThrough)

    @Test
    fun clearedMessagesDisappear() {
        val merged = mergeRoom(room(1, 2, 3), room(3, 4, clearedThrough = 2))
        assertEquals(listOf(3L, 4L), merged.messages.map { it.seq })
    }

    @Test
    fun gapDropsOldPagesAndAllowsPagingAgain() {
        val merged = mergeRoom(room(1, 2, hasEarlier = false), room(50, 51, hasEarlier = true))
        assertEquals(listOf(50L, 51L), merged.messages.map { it.seq })
        assertEquals(true, merged.hasEarlier)
    }

    @Test
    fun overlappingWindowKeepsOldPages() {
        val merged = mergeRoom(room(1, 2, 3, hasEarlier = false), room(3, 4, hasEarlier = true))
        assertEquals(listOf(1L, 2L, 3L, 4L), merged.messages.map { it.seq })
        assertEquals(false, merged.hasEarlier)
    }

    @Test
    fun aMessageSentFromHereDoesNotHideAGap() {
        val merged = mergeRoom(room(1, 2, 121, hasEarlier = false), room(119, 120, 121, hasEarlier = true))
        assertEquals(listOf(119L, 120L, 121L), merged.messages.map { it.seq })
        assertEquals(true, merged.hasEarlier)
    }

    @Test
    fun aMessageSentDuringASyncStaysAcrossAGap() {
        val merged = mergeRoom(room(1, 2, 121), room(119, 120, hasEarlier = true))
        assertEquals(listOf(119L, 120L, 121L), merged.messages.map { it.seq })
    }

    @Test
    fun anEmptyRoomCanStillLoadItsHistory() {
        assertEquals(true, mergeRoom(room(hasEarlier = false), room(50, 51, hasEarlier = true)).hasEarlier)
    }

    private val rooms = AppState(rooms = listOf(Room(id = "room-1", canSend = true, members = listOf(PersonRef("u-2")))))

    @Test
    fun aSendWhoseReplyWasLostIsNotAlsoShownAsFailed() = runBlocking {
        val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val server = FakeServer()
        var state = rooms
        server.handler = { rec ->
            when (rec.path) {
                "/me" -> server.ok(rec, profileJson(UserProfile("me", "Me", "me")))
                "/state" -> server.ok(rec, stateJson(state))
                else -> throw java.io.IOException("timeout")
            }
        }
        val repo = LiveApolloRepository(testClient(server), repoScope, autoStart = false)
        repo.refresh()
        assertTrue(repo.sendMessage("room-1", text = "hi", clientId = "c-1").isFailure)
        assertEquals(1, repo.pendingMessages.value["room-1"]?.size)
        state = rooms.copy(rooms = listOf(rooms.rooms[0].copy(messages = listOf(message(9).copy(clientID = "C-1", sender = "me")))))
        repo.refresh()
        assertNull(repo.pendingMessages.value["room-1"])
        repoScope.cancel()
    }

    @Test
    fun signingOutStopsASendInProgress() = runBlocking {
        val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val sending = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = FakeServer()
        server.handler = { rec ->
            when (rec.path) {
                "/me" -> server.ok(rec, profileJson(UserProfile("me", "Me", "me")))
                "/state" -> server.ok(rec, stateJson(rooms))
                else -> {
                    sending.countDown()
                    release.await(5, TimeUnit.SECONDS)
                    server.ok(rec, """{"ok":true,"seq":9}""")
                }
            }
        }
        val repo = LiveApolloRepository(testClient(server), repoScope, autoStart = false)
        repo.refresh()
        val syncs = server.count { it.path == "/state" }
        val send = async(Dispatchers.Default) { repo.sendMessage("room-1", text = "hi") }
        assertTrue(sending.await(5, TimeUnit.SECONDS))
        repo.close()
        release.countDown()
        assertTrue(withTimeout(5_000) { send.await() }.isFailure)
        delay(100)
        assertEquals("no request may follow a sign-out", syncs, server.count { it.path == "/state" })
        repoScope.cancel()
    }

    @Test
    fun pollResultsSurviveTheNextSync() {
        val poll = StoryPoll(question = "q", options = listOf("a", "b"))
        val voted = Story(id = "s", author = "u", poll = poll.copy(choice = 1, counts = listOf(0, 1), closed = false))
        val merged = mergeStory(voted, Story(id = "s", author = "u", viewed = true, poll = poll)).poll!!
        assertEquals(1, merged.choice)
        assertEquals(listOf(0, 1), merged.counts)
    }

    @Test
    fun leavingTheScreenDoesNotCancelASend() = runBlocking {
        val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val sending = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = FakeServer()
        val state = AppState(rooms = listOf(Room(id = "room-1", canSend = true, members = listOf(PersonRef("u-2")))))
        server.handler = { rec ->
            when {
                rec.path == "/me" -> server.ok(rec, profileJson(UserProfile("me", "Me", "me")))
                rec.path == "/state" -> server.ok(rec, stateJson(state))
                rec.path == "/rooms/room-1" -> {
                    sending.countDown()
                    release.await(5, TimeUnit.SECONDS)
                    server.ok(rec, """{"ok":true,"seq":9}""")
                }
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val repo = LiveApolloRepository(testClient(server), repoScope, autoStart = false)
        repo.refresh()
        val screen = launch(Dispatchers.Default) { repo.sendMessage("room-1", text = "hi") }
        assertTrue(sending.await(5, TimeUnit.SECONDS))
        screen.cancelAndJoin()
        release.countDown()
        withTimeout(5_000) { while (repo.pendingMessages.value.isNotEmpty()) delay(5) }
        assertNull(repo.pendingMessages.value["room-1"])
        assertEquals(1, server.count { it.path == "/rooms/room-1" })
        assertEquals(listOf(9L), repo.state.value!!.rooms[0].messages.map { it.seq })
        repoScope.cancel()
    }

    @Test
    fun aRefusedActionDoesNotLookLikeAFailedSync() = runBlocking {
        val server = FakeServer()
        server.handler = { rec ->
            when (rec.path) {
                "/me" -> server.ok(rec, profileJson(UserProfile("me", "Me", "me")))
                "/state" -> server.ok(rec, stateJson(rooms))
                else -> server.ok(rec, """{"error":"Not found."}""", code = 404)
            }
        }
        val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val repo = LiveApolloRepository(testClient(server), repoScope, autoStart = false)
        repo.refresh()
        assertTrue(repo.findUser("nobody").isFailure)
        assertEquals(SyncStatus.Idle, repo.sync.value)
        repoScope.cancel()
    }
}
