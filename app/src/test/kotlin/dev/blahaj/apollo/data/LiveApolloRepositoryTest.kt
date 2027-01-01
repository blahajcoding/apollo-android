package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.RoomHistoryResponse
import dev.blahaj.apollo.client.UserProfile
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveApolloRepositoryTest {
    private val me = UserProfile("user-me", "Avery Quinn", "averyq")
    private val baseState = AppState(rooms = listOf(Room(id = "room-1", canSend = true, members = listOf(PersonRef("user-mina")))))

    private fun message(seq: Long, text: String) = Message(
        seq = seq,
        sender = "user-mina",
        text = text,
        created = ApolloTime(1_800_000_000L + seq),
    )

    private suspend fun TestScope.awaitCondition(timeoutMs: Long = 4_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (!condition()) {
            runCurrent()
            if (System.nanoTime() > deadline) error("Timed out waiting for condition")
            Thread.sleep(2)
        }
    }

    private suspend fun TestScope.pump() {
        runCurrent()
        Thread.sleep(30)
        runCurrent()
        Thread.sleep(5)
        runCurrent()
    }

    private fun stateHandler(server: FakeServer, state: AppState): (FakeServer.Recorded) -> okhttp3.Response = { rec ->
        when {
            rec.method == "GET" && rec.path == "/me" -> server.ok(rec, profileJson(me))
            rec.method == "GET" && rec.path == "/state" -> server.ok(rec, stateJson(state))
            else -> error("unexpected ${rec.method} ${rec.path}")
        }
    }

    @Test
    fun mergesHistoryAndDedupesSorted() = runTest {
        val server = FakeServer()
        val state1 = AppState(
            rooms = listOf(
                Room(
                    id = "room-1",
                    canSend = true,
                    members = listOf(PersonRef("user-mina")),
                    messages = listOf(message(2, "two"), message(3, "three")),
                ),
            ),
        )
        val state2 = AppState(
            rooms = listOf(
                Room(
                    id = "room-1",
                    canSend = true,
                    members = listOf(PersonRef("user-mina")),
                    messages = listOf(message(2, "TWO updated"), message(4, "four")),
                ),
            ),
        )
        val stateCalls = AtomicInteger(0)
        server.handler = { rec ->
            when {
                rec.method == "GET" && rec.path == "/me" -> server.ok(rec, profileJson(me))
                rec.method == "GET" && rec.path == "/state" -> {
                    val call = stateCalls.incrementAndGet()
                    server.ok(rec, stateJson(if (call == 1) state1 else state2))
                }
                rec.method == "POST" && rec.path == "/rooms/room-1/history" -> server.ok(
                    rec,
                    historyJson(RoomHistoryResponse(messages = listOf(message(1, "one")), hasEarlier = false)),
                )
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)
        repo.refresh()
        assertEquals(listOf(2L, 3L), repo.state.value!!.rooms[0].messages.map { it.seq })

        repo.getRoomHistory("room-1", before = 2).getOrThrow()
        assertEquals(listOf(1L, 2L, 3L), repo.state.value!!.rooms[0].messages.map { it.seq })

        repo.refresh()
        val messages = repo.state.value!!.rooms[0].messages
        assertEquals(listOf(1L, 2L, 3L, 4L), messages.map { it.seq })
        assertEquals("one", messages[0].text)
        assertEquals("TWO updated", messages[1].text)
        assertEquals("three", messages[2].text)
        assertEquals("four", messages[3].text)
        assertEquals(1, server.count { it.path == "/rooms/room-1/history" })
    }

    @Test
    fun openingAViewOncePhotoMarksItOpened() = runTest {
        val server = FakeServer()
        val snap = message(7, "").copy(text = null, snap = true)
        val state = baseState.copy(rooms = baseState.rooms.map { it.copy(messages = listOf(snap)) })
        val normal = stateHandler(server, state)
        server.handler = { rec ->
            if (rec.path == "/messages/7/open") {
                server.ok(rec, "").newBuilder().body(byteArrayOf(1, 2).toResponseBody("image/jpeg".toMediaType())).build()
            } else {
                normal(rec)
            }
        }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)
        repo.refresh()
        assertEquals(2, repo.openViewOncePhoto(7).getOrThrow().data.size)
        assertEquals(true, repo.state.value!!.rooms.single().messages.single().opened)
    }

    @Test
    fun newMessagesAreConfirmedAsArrivedWithTheSync() = runTest {
        val server = FakeServer()
        val messages = listOf(
            message(1, "new").copy(needsDelivery = true),
            message(2, "known"),
            message(3, "mine").copy(sender = me.id, needsDelivery = true),
        )
        var state = baseState.copy(receiptRoutes = true, rooms = baseState.rooms.map { it.copy(messages = messages) })
        var status = 503
        server.handler = { rec ->
            if (rec.path == "/chat/delivery") server.ok(rec, """{"ok":true}""", code = status) else stateHandler(server, state)(rec)
        }
        fun sent() = server.records.filter { it.path == "/chat/delivery" }.map { it.body }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)

        state = state.copy(chatActivity = ChatActivity(receipts = false))
        repo.refresh()
        pump()
        assertEquals(emptyList<String>(), sent())

        state = state.copy(chatActivity = ChatActivity(receipts = true))
        repo.refresh()
        awaitCondition { sent().size == 1 }
        pump()
        status = 200
        repo.refresh()
        awaitCondition { sent().size == 2 }
        pump()
        repo.refresh()
        pump()
        assertEquals(List(2) { """{"messages":[1]}""" }, sent())
    }

    @Test
    fun aReceiptIsSentAgainOnlyIfItFailed() = runTest {
        val server = FakeServer()
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)
        server.handler = { rec -> server.ok(rec, "{}", code = 503) }
        assertTrue(repo.sendReadReceipts("room-1", listOf(1, 2)).isFailure)
        server.handler = { rec -> server.ok(rec, """{"ok":true}""") }
        assertTrue(repo.sendReadReceipts("room-1", listOf(1, 2)).isSuccess)
        assertTrue(repo.sendReadReceipts("room-1", listOf(1, 2)).isSuccess)
        assertTrue(repo.sendReadReceipts("room-1", listOf(1, 2, 3)).isSuccess)
        // Arriving and being read are told apart.
        assertTrue(repo.sendDeliveryReceipts(listOf(1)).isSuccess)
        assertEquals(
            listOf("""{"messages":[1,2]}""", """{"messages":[1,2]}""", """{"messages":[3]}""", """{"messages":[1]}"""),
            server.records.map { it.body },
        )
    }

    @Test
    fun marksEveryNotificationPastAFailureAndSyncsOnce() = runTest {
        val server = FakeServer()
        server.handler = { rec ->
            when {
                rec.path == "/me" -> server.ok(rec, profileJson(me))
                rec.path == "/state" -> server.ok(rec, stateJson(baseState))
                rec.path == "/notifications/status" -> server.ok(rec, if ("\"id\":2" in rec.body.toString()) "[]" else "{}")
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)
        repo.refresh()
        val syncs = server.count { it.path == "/state" }

        assertTrue(repo.markNotificationsRead(emptyList()).isSuccess)
        assertEquals(syncs, server.count { it.path == "/state" })

        assertTrue(repo.markNotificationsRead(listOf(1L, 2L, 3L)).isFailure)
        assertEquals(3, server.count { it.path == "/notifications/status" })
        assertEquals(syncs + 1, server.count { it.path == "/state" })
    }

    @Test
    fun newAccountIsAskedForAProfileAndThenLoads() = runTest {
        val server = FakeServer()
        val made = AtomicBoolean(false)
        server.handler = { rec ->
            when {
                rec.method == "GET" && rec.path == "/me" -> server.ok(rec, if (made.get()) profileJson(me) else "{\"profile\":null}")
                rec.method == "PUT" && rec.path == "/me" -> {
                    made.set(true)
                    server.ok(rec, "{\"profile\":${profileJson(me)}}")
                }
                rec.path == "/state" && !made.get() -> server.ok(rec, "{\"error\":\"Complete your profile.\"}", code = 403)
                rec.path == "/state" -> server.ok(rec, stateJson(baseState))
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)
        repo.refresh()
        assertTrue(repo.needsProfile.value)
        assertEquals(SyncStatus.Idle, repo.sync.value)
        assertEquals(0, server.count { it.path == "/state" })

        repo.setProfile("Avery Quinn", "averyq", "1999-04-12", null).getOrThrow()
        assertFalse(repo.needsProfile.value)
        assertEquals("averyq", repo.me.value?.username)
        repo.refresh()
        assertEquals(1, repo.state.value?.rooms?.size)
    }

    @Test
    fun unreachableServerIsNotMistakenForAMissingProfile() = runTest {
        val server = FakeServer()
        server.handler = { throw IOException("no route") }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)
        repo.refresh()
        assertFalse(repo.needsProfile.value)
        assertTrue(repo.sync.value is SyncStatus.Offline)
    }

    @Test
    fun maps401ToSessionExpiredAndCallsCallback() = runTest {
        val server = FakeServer()
        val unauthorized = AtomicInteger(0)
        server.handler = { rec ->
            when {
                rec.method == "GET" && rec.path == "/me" -> server.ok(rec, profileJson(me))
                rec.method == "GET" && rec.path == "/state" -> server.ok(rec, "{\"error\":\"Session expired\"}", code = 401)
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val repo = LiveApolloRepository(
            testClient(server),
            backgroundScope,
            autoStart = false,
            onUnauthorized = { unauthorized.incrementAndGet() },
        )
        repo.refresh()
        assertEquals(SyncStatus.Error("Session expired"), repo.sync.value)
        assertEquals(1, unauthorized.get())
        assertTrue(repo.state.value == null)
    }

    @Test
    fun optimisticSendFailureRetryAndDiscard() = runTest {
        val server = FakeServer()
        val failSends = AtomicBoolean(true)
        server.handler = { rec ->
            when {
                rec.method == "GET" && rec.path == "/me" -> server.ok(rec, profileJson(me))
                rec.method == "GET" && rec.path == "/state" -> server.ok(rec, stateJson(baseState))
                rec.method == "POST" && rec.path == "/rooms/room-1" -> {
                    if (failSends.get()) {
                        server.ok(rec, "{\"error\":\"Server busy\"}", code = 500)
                    } else {
                        server.ok(rec, "{\"ok\":true,\"seq\":42}")
                    }
                }
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)
        repo.refresh()

        val first = repo.sendMessage("room-1", text = "hello", clientId = "client-abc")
        assertTrue(first.isFailure)
        val pending = repo.pendingMessages.value["room-1"]!!.single()
        assertEquals("client-abc", pending.clientId)
        assertEquals("hello", pending.text)
        assertEquals(PendingStatus.Failed("Server busy"), pending.state)
        assertTrue(repo.state.value!!.rooms[0].messages.isEmpty())

        failSends.set(false)
        val retried = repo.retryPending("room-1", "client-abc")
        assertEquals(42L, retried.getOrThrow())
        assertTrue(repo.pendingMessages.value["room-1"].orEmpty().isEmpty())
        val messages = repo.state.value!!.rooms[0].messages
        assertEquals(1, messages.size)
        assertEquals(42L, messages[0].seq)
        assertEquals("hello", messages[0].text)
        assertEquals("client-abc", messages[0].clientID)

        val posts = server.records.filter { it.method == "POST" && it.path == "/rooms/room-1" }
        assertEquals(2, posts.size)
        val firstId = posts[0].body.substringAfter("\"clientID\":\"").substringBefore("\"")
        val secondId = posts[1].body.substringAfter("\"clientID\":\"").substringBefore("\"")
        assertEquals("client-abc", firstId)
        assertEquals(firstId, secondId)

        failSends.set(true)
        assertTrue(repo.sendMessage("room-1", text = "discard me", clientId = "client-discard").isFailure)
        assertEquals(1, repo.pendingMessages.value["room-1"]!!.size)
        repo.discardPending("room-1", "client-discard")
        assertTrue(repo.pendingMessages.value.isEmpty())
        assertEquals(1, repo.state.value!!.rooms[0].messages.size)
    }

    @Test
    fun pollingSwitchesIntervalOnRoomAndStopsInBackground() = runTest {
        val server = FakeServer()
        server.handler = stateHandler(server, baseState)
        val foreground = MutableStateFlow(true)
        val repo = LiveApolloRepository(
            testClient(server),
            backgroundScope,
            foreground = foreground,
            autoStart = true,
        )
        awaitCondition { repo.state.value != null }
        awaitCondition { server.count { it.path == "/state" } == 1 }
        assertEquals(me, repo.me.value)

        advanceTimeBy(9_000)
        pump()
        assertEquals(1, server.count { it.path == "/state" })

        advanceTimeBy(1_100)
        awaitCondition { server.count { it.path == "/state" } == 2 }
        pump()

        repo.setActiveRoom("room-1")
        awaitCondition { server.count { it.path == "/state" } == 3 }
        pump()
        assertEquals("room-1", server.records.last { it.path == "/state" }.header("X-Huddle-Room"))

        advanceTimeBy(2_000)
        pump()
        assertEquals(3, server.count { it.path == "/state" })

        advanceTimeBy(1_100)
        awaitCondition { server.count { it.path == "/state" } == 4 }
        pump()

        foreground.value = false
        pump()
        val pausedCount = server.count { it.path == "/state" }
        advanceTimeBy(35_000)
        pump()
        assertEquals(pausedCount, server.count { it.path == "/state" })

        foreground.value = true
        awaitCondition { server.count { it.path == "/state" } == pausedCount + 1 }
        pump()
        repo.close()
        advanceTimeBy(60_000)
        pump()
        assertEquals(pausedCount + 1, server.count { it.path == "/state" })
    }

    @Test
    fun failuresBackOffUpToSixtySeconds() = runTest {
        val server = FakeServer()
        val stateCalls = AtomicInteger(0)
        server.handler = { rec ->
            when {
                rec.method == "GET" && rec.path == "/me" -> server.ok(rec, profileJson(me))
                rec.method == "GET" && rec.path == "/state" -> {
                    val call = stateCalls.incrementAndGet()
                    if (call <= 3) throw IOException("offline")
                    server.ok(rec, stateJson(baseState))
                }
                else -> error("unexpected ${rec.method} ${rec.path}")
            }
        }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = true)
        awaitCondition { stateCalls.get() == 1 }
        awaitCondition { repo.sync.value is SyncStatus.Offline }

        advanceTimeBy(15_000)
        pump()
        assertEquals(1, stateCalls.get())
        advanceTimeBy(6_000)
        awaitCondition { stateCalls.get() == 2 }
        pump()
        awaitCondition { repo.sync.value is SyncStatus.Offline }

        advanceTimeBy(30_000)
        pump()
        assertEquals(2, stateCalls.get())
        advanceTimeBy(11_000)
        awaitCondition { stateCalls.get() == 3 }
        pump()
        awaitCondition { repo.sync.value is SyncStatus.Offline }

        advanceTimeBy(50_000)
        pump()
        assertEquals(3, stateCalls.get())
        advanceTimeBy(11_000)
        awaitCondition { stateCalls.get() == 4 }
        pump()
        awaitCondition { repo.sync.value == SyncStatus.Idle }
        assertFalse(repo.state.value == null)
        repo.close()
    }
}
