package dev.blahaj.apollo.client

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConversationsTest {
    private val server = MockWebServer()
    private var reply = """{"ok":true}"""
    private val sent = mutableListOf<Pair<String?, JsonElement>>()

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                sent += request.target to ApolloJson.parseToJsonElement(request.bodyText())
                return jsonResponse(reply)
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private val client by lazy { ApolloClient(token = "tok", baseUrl = server.url("/").toString()) }

    private fun assertLast(target: String, body: String) = assertEquals(target to ApolloJson.parseToJsonElement(body), sent.last())

    @Test
    fun chatsArePinnedMutedReadAndCleared() = runBlocking {
        reply = """{"pins":[{"room":"r1","priority":7}]}"""
        client.setChatPinned("R1", true)
        assertLast("/rooms/r1/pin", """{"pinned":true}""")
        reply = """{"ok":true,"mutedUntil":-1}"""
        client.setChatMuted("r1", MUTED_FOREVER)
        assertLast("/rooms/r1/notifications", """{"until":-1}""")
        assertTrue(runCatching { client.setChatMuted("r1", -2) }.isFailure)
        reply = """{"ok":true}"""
        val marker = client.markChatUnread("r1", 9)
        assertLast("/rooms/r1/unread", """{"through":9,"marker":"$marker"}""")
        assertTrue(Regex("[0-9A-F]{8}(-[0-9A-F]{4}){3}-[0-9A-F]{12}").matches(marker))
        client.markChatRead("r1", 9, marker)
        assertLast("/rooms/r1", """{"action":"read","through":9,"reminder":"$marker"}""")
        client.markChatRead("r1", 9)
        assertLast("/rooms/r1", """{"action":"read","through":9}""")
        client.clearChat("r1", 9)
        assertLast("/rooms/r1", """{"action":"clear","through":9}""")
        client.setBlocked("U1", true)
        assertLast("/blocks", """{"user":"u1","blocked":true}""")
        client.setTyping("r1", true, "N", after = 9)
        assertLast("/rooms/r1/typing", """{"active":true,"nonce":"N","after":9}""")
        client.setTyping("r1", false, "N", after = 9)
        assertLast("/rooms/r1/typing", """{"active":false,"nonce":"N"}""")
    }

    @Test
    fun messagesAreEditedAndStoriesAnswered() = runBlocking {
        reply = """{"ok":true,"seq":5,"revision":3,"replayed":false}"""
        assertEquals(3, client.editMessage(5, "New", revision = 2, clientId = "c"))
        assertLast("/messages/5/edit", """{"clientID":"c","revision":2,"text":"New"}""")
        assertTrue(runCatching { client.editMessage(5, " ", 0) }.isFailure)
        reply = """{"ok":true,"seq":6}"""
        assertEquals(6L, client.replyToStory("r1", "S1", "Nice", clientId = "c"))
        assertLast("/rooms/r1/story", """{"text":"Nice","clientID":"c","storyReply":"s1","requestReceipts":true,"autoRead":false}""")
        reply = """{"story":{"id":"s1","author":"a","text":"Hi","public":1,"created":5,"score":0,"vote":0,"viewed":1,"image":0,"video":0,"viewCount":2}}"""
        val story = client.getStoryDetail("s1", message = 6)
        assertLast("/stories/s1/detail", """{"message":6}""")
        assertEquals(listOf("a", "Hi", null), listOf(story.author, story.text, story.image))
        reply = """{"ok":true,"viewCount":30}"""
        assertEquals(30, client.markStoryViewed("s1"))
        assertLast("/stories/s1/view", "{}")
    }

    @Test
    fun voiceMessagesAreSentAsM4aOnly() = runBlocking {
        val audio = byteArrayOf(0, 0, 0, 16) + "ftypM4A ".toByteArray() + ByteArray(4)
        reply = """{"ok":true,"seq":20}"""
        assertEquals(20L, client.sendVoiceMessage("ROOM", audio, clientId = "c1"))
        assertLast(
            "/rooms/room",
            """{"autoRead":false,"voice":"${java.util.Base64.getEncoder().encodeToString(audio)}","text":"","clientID":"c1","requestReceipts":true}""",
        )
        assertTrue(runCatching { client.sendVoiceMessage("room", "RIFF0000WAVEfmt ".toByteArray()) }.isFailure)
        assertTrue(runCatching { client.sendVoiceMessage("room", audio + ByteArray(2 * 1024 * 1024)) }.isFailure)
        assertEquals(1, sent.size)
    }

    @Test
    fun voiceMessagesAreDownloaded() = runBlocking {
        val replies = ArrayDeque(
            listOf(
                MockResponse.Builder().code(200).addHeader("Content-Type", "audio/mp4").body("sound").build(),
                jsonResponse("{}", headers = mapOf("Content-Type" to "application/json")),
                jsonResponse("""{"error":"Message unavailable."}""", code = 404),
            ),
        )
        val paths = mutableListOf<String?>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                paths += request.target
                return replies.removeFirst()
            }
        }
        assertEquals("sound", String(client.getVoiceMessage(20)))
        assertTrue(runCatching { client.getVoiceMessage(20) }.isFailure)
        assertEquals(404, (runCatching { client.getVoiceMessage(99) }.exceptionOrNull() as ApolloApiException).status)
        assertEquals(listOf("/messages/20/voice", "/messages/20/voice", "/messages/99/voice"), paths)
    }

    @Test
    fun chatsSayHowTheyAreKept() {
        val state = """{"rooms":[{"id":"r1","members":["a"],"unread":true,"reminder":"M","pinPriority":7,"mutedUntil":-1,
            "messages":[{"seq":1,"sender":"a","text":"Hi","created":7,"editCount":2}]},{"id":"r2","members":["b"]}]}"""
        val rooms = ApolloJson.decodeFromString(AppState.serializer(), state).rooms
        assertEquals(listOf("M", 7L, MUTED_FOREVER, 2L), rooms[0].run { listOf(reminder, pinPriority, mutedUntil, messages.single().editCount) })
        assertEquals(listOf(null, null, null), rooms[1].run { listOf(reminder, pinPriority, mutedUntil) })
    }

    @Test
    fun videosGoOutWithTheirPicture() = runBlocking {
        val video = byteArrayOf(0, 0, 0, 16) + "ftypisom".toByteArray() + ByteArray(4)
        val still = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1)
        fun base64(bytes: ByteArray) = java.util.Base64.getEncoder().encodeToString(bytes)
        reply = """{"ok":true,"seq":21}"""
        assertEquals(21L, client.sendVideoMessage("ROOM", video, still, clientId = "c1"))
        assertLast(
            "/rooms/room/video",
            """{"video":"${base64(video)}","photo":"${base64(still)}","text":"","clientID":"c1","autoRead":false,"requestReceipts":true}""",
        )
        assertTrue(runCatching { client.sendVideoMessage("room", video, video) }.isFailure)
        assertTrue(runCatching { client.sendVideoMessage("room", still + ByteArray(20), still) }.isFailure)
        assertTrue(runCatching { client.sendVideoMessage("room", video + ByteArray(MAX_CHAT_VIDEO_BYTES), still) }.isFailure)
        assertTrue(runCatching { client.createStory(CreateStoryOptions(video = "AAAA", text = "Hi")) }.isFailure)
        assertEquals(1, sent.size)
        reply = """{"id":"s9"}"""
        client.createStory(CreateStoryOptions(photo = "AAAA", video = "BBBB", clientID = "c2"))
        assertLast("/stories", """{"public":false,"clientID":"c2","photo":"AAAA","video":"BBBB","text":""}""")
    }
}
