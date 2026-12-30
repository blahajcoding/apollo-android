package dev.blahaj.apollo.client

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest

class NoteRepliesTest {
    private val server = MockWebServer()
    private var reply = """{"ok":true,"seq":42}"""
    private val sent = mutableListOf<Triple<String, String, String>>()
    private val client by lazy { ApolloClient(token = "tok", baseUrl = server.url("/").toString()) }
    private val picture = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1)

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                sent += Triple(request.method, request.target, request.bodyText())
                return jsonResponse(reply)
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun lastBody(): JsonElement = ApolloJson.parseToJsonElement(sent.last().third)

    @Test
    fun textReplyUsesTheNormalMessageRoute() = runBlocking {
        assertEquals(42L, client.replyToNote("R1", "N1", "Nice one", clientId = "c1"))
        assertEquals("POST", sent.last().first)
        assertEquals("/rooms/r1", sent.last().second)
        assertEquals(
            ApolloJson.parseToJsonElement("""{"clientID":"c1","autoRead":false,"requestReceipts":true,"text":"Nice one","noteReply":"n1"}"""),
            lastBody(),
        )
        for (call in listOf<suspend () -> Unit>(
            { client.replyToNote("r1", "", "Nice") },
            { client.replyToNote("", "n1", "Nice") },
            { client.replyToNote("r1", "n1", " ") },
        )) {
            assertTrue(runCatching { call() }.isFailure)
        }
        assertEquals(1, sent.size)
    }

    @Test
    fun mediaNeverCarriesANoteReply() = runBlocking<Unit> {
        client.sendMessage("r1", text = "Photo", photoJpeg = picture, clientId = "p", noteReply = "n1")
        client.sendMessage("r1", text = "Snap", snapJpeg = picture, clientId = "s", noteReply = "n1")
        client.sendMessage("r1", text = "Gif", gifId = "g1", clientId = "g", noteReply = "n1")
        client.sendMessage("r1", text = "Plain", clientId = "t")
        assertEquals(4, sent.size)
        for ((_, _, body) in sent) {
            val obj = ApolloJson.parseToJsonElement(body) as kotlinx.serialization.json.JsonObject
            assertNull(obj["noteReply"])
            assertEquals(kotlinx.serialization.json.JsonPrimitive(true), obj["autoRead"])
        }
    }

    @Test
    fun stateAndHistoryReadNoteRepliesTolerantly() = runBlocking<Unit> {
        val messages = """[
            {"seq":1,"sender":"u1","created":1,"text":"Reply","noteReply":{"id":"n1","extra":true}},
            {"seq":2,"sender":"u1","created":2,"text":"String","noteReply":"n2"},
            {"seq":3,"sender":"u1","created":3,"text":"Gone","noteReply":{}},
            {"seq":4,"sender":"u1","created":4,"text":"Odd","noteReply":{"id":["x"]}},
            {"seq":5,"sender":"u1","created":5,"text":"Array","noteReply":[1,2]},
            {"seq":6,"sender":"u1","created":6,"text":"Null","noteReply":null},
            {"seq":7,"sender":"u1","created":7,"text":"Replying to your note: old"},
            {"seq":8,"sender":"u1","created":8,"text":"False","noteReply":false}
        ]"""
        val expected = listOf(
            MessageNoteReply("n1"), MessageNoteReply("n2"), MessageNoteReply(), MessageNoteReply(),
            null, null, null, null,
        )
        reply = """{"notes":[{"id":"n1","owner":"me","text":"My note","expires":100,"score":0,"vote":0}],"rooms":[{"id":"r1","messages":$messages}]}"""
        val state = (client.pollState() as PollStateResult.Updated).state
        assertEquals(expected, state.rooms.single().messages.map { it.noteReply })
        assertEquals("My note", state.notes.single().text)

        reply = """{"messages":$messages}"""
        assertEquals(expected, client.getRoomHistory("r1").messages.map { it.noteReply })

        val encoded = ApolloJson.encodeToString(Message.serializer(), state.rooms.single().messages.first())
        assertEquals(MessageNoteReply("n1"), ApolloJson.decodeFromString(Message.serializer(), encoded).noteReply)
    }
}
