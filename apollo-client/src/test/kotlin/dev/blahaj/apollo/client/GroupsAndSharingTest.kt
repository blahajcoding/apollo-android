package dev.blahaj.apollo.client

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GroupsAndSharingTest {
    private val server = MockWebServer()
    private var reply = "{}"
    private var code = 200
    private val sent = mutableListOf<Triple<String?, String?, JsonElement?>>()

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = if (request.method == "POST") ApolloJson.parseToJsonElement(request.bodyText()) else null
                sent += Triple(request.method, request.target, body)
                return jsonResponse(reply, code = code)
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun client() = ApolloClient(token = "tok", baseUrl = server.url("/").toString())

    private fun assertLast(method: String, target: String, body: String?) =
        assertEquals(Triple(method, target, body?.let(ApolloJson::parseToJsonElement)), sent.last())

    @Test
    fun storiesAreOfferedAndSentToPeople() = runBlocking {
        val client = client()
        reply = """{"recipients":["a","b"],"sent":["b"],"remaining":9,"isPublic":false}"""
        val listed = client.getStoryRecipients("S1", StorySend.Invite)
        assertEquals(StoryRecipients(listOf("a", "b"), listOf("b"), isPublic = false, remaining = 9), listed)
        assertLast("POST", "/stories/s1/recipients", """{"mode":"invite"}""")

        reply = """{"recipients":["a"],"sent":["a","b"],"isPublic":1}"""
        val shared = client.sendStory("s1", StorySend.Share, listOf("A", "a"))
        assertEquals(StoryRecipients(listOf("a"), listOf("a", "b"), isPublic = true), shared)
        assertLast("POST", "/stories/s1/share", """{"mode":"share","recipients":["a"]}""")

        val requests = sent.size
        assertTrue(runCatching { client.sendStory("s1", StorySend.Share, emptyList()) }.isFailure)
        assertTrue(runCatching { client.sendStory("s1", StorySend.Invite, List(11) { "p$it" }) }.isFailure)
        assertEquals(requests, sent.size)
        reply = "{}"
        assertTrue(runCatching { client.getStoryRecipients("s1", StorySend.Share) }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun someoneElsesStoryIsAddedToMine() = runBlocking {
        reply = """{"id":"new","created":5,"isPublic":true,"mentions":[]}"""
        val made = client().reshareStory("ORIG", isPublic = true, text = "Look", clientID = "C1")
        assertEquals("new", made.id)
        assertEquals(true, made.isPublic)
        assertLast("POST", "/story-reshares", """{"original":"orig","text":"Look","public":true,"clientID":"c1"}""")

        client().reshareStory("orig", isPublic = false, clientID = "c2")
        assertLast("POST", "/story-reshares", """{"original":"orig","text":"","public":false,"clientID":"c2"}""")

        code = 409
        reply = """{"error":"This story is unavailable or already on your story."}"""
        val error = runCatching { client().reshareStory("orig", isPublic = false) }.exceptionOrNull() as ApolloApiException
        assertEquals("This story is unavailable or already on your story.", error.apiMessage)
    }

    @Test
    fun invitationsAreTakenBackAndAnswered() = runBlocking {
        val client = client()
        reply = """{"status":"revoked"}"""
        client.revokeStoryInvite("s1", "P1")
        assertLast("POST", "/stories/s1/response", """{"action":"revoke","person":"p1"}""")
        client.showStoryOnProfile("s1", true)
        assertLast("POST", "/stories/s1/response", """{"action":"join"}""")
        client.showStoryOnProfile("s1", false)
        assertLast("POST", "/stories/s1/response", """{"action":"hide"}""")
    }

    @Test
    fun groupsAreFoundJoinedAndLeft() = runBlocking {
        val client = client()
        reply = """{"name":null,"count":4,"member":0}"""
        assertEquals(GroupPreview(null, 4, false), client.previewGroup("friends://group/$CODE"))
        assertLast("POST", "/groups/preview", """{"code":"$CODE"}""")
        reply = """{"id":"r1"}"""
        assertEquals("r1", client.joinGroup(CODE))
        assertLast("POST", "/groups/join", """{"code":"$CODE"}""")
        reply = """{"ok":true}"""
        assertNull(client.joinGroup(CODE))
        client.leaveGroup("R1")
        assertLast("POST", "/rooms/r1/leave", "{}")
        val requests = sent.size
        assertEquals(GROUP_LINK_HELP, runCatching { client.joinGroup("https://example.com/g") }.exceptionOrNull()?.message)
        assertEquals(requests, sent.size)
    }

    @Test
    fun creatorsChangeTheirGroup() = runBlocking {
        val client = client()
        client.setGroupDetails("R1", revision = 0, name = "")
        assertLast("POST", "/rooms/r1/details", """{"revision":0,"name":""}""")
        client.setGroupDetails("r1", revision = 2, photoJpeg = byteArrayOf(1, 2, 3))
        assertLast("POST", "/rooms/r1/details", """{"revision":2,"photo":"AQID"}""")
        client.setGroupDetails("r1", revision = 3, removePhoto = true)
        assertLast("POST", "/rooms/r1/details", """{"revision":3,"removePhoto":true}""")
        client.setGroupAccess("r1", GroupAccess.Open, 4)
        assertLast("POST", "/rooms/r1/access", """{"mode":"open","revision":4}""")
        client.setGroupAccess("r1", GroupAccess.ReplaceLink, 5)
        assertLast("POST", "/rooms/r1/access", """{"mode":"replace","revision":5}""")
        client.addToGroup("r1", "F1")
        assertLast("POST", "/rooms/r1/add", """{"friend":"f1"}""")
        reply = """{"code":"$CODE"}"""
        assertEquals(GroupInvite(CODE), client.getGroupInvite("r1"))
        assertLast("GET", "/rooms/r1/invite", null)
        assertTrue(runCatching { client.setGroupDetails("r1", 1, name = "x".repeat(51)) }.isFailure)
        code = 409
        reply = """{"error":"Only the creator can change an available group. Reopen it and try again."}"""
        val refused = runCatching { client.setGroupAccess("r1", GroupAccess.Close, 6) }.exceptionOrNull() as ApolloApiException
        assertEquals(409, refused.status)
    }

    @Test
    fun aSuccessWithoutAnAnswerIsStillASuccess() = runBlocking {
        val client = client()
        reply = ""
        client.leaveGroup("r1")
        reply = "[]"
        client.addToGroup("r1", "f1")
    }

    @Test
    fun groupLinksAreRead() {
        assertEquals(CODE, groupInviteCode(" ${CODE.uppercase()} "))
        assertEquals(CODE, groupInviteCode("https://apollo.example/group#$CODE"))
        assertEquals(CODE, groupInviteCode("friends://group/$CODE"))
        for (bad in listOf(
            null, "", "hello", "https://apollo.example/$CODE", "http://apollo.example/#$CODE", "friends://profile/$CODE",
            "https://a.example/?x=1#$CODE", "https://me@a.example/#$CODE", "friends://group/$CODE#x", "https://a b/#$CODE",
        )) {
            assertNull(bad, groupInviteCode(bad))
        }
    }

    @Test
    fun cardsAndGroupsArriveInMessages() = runBlocking {
        reply = """{"rooms":[{"id":"r1","members":["a","b"],"unread":0,"canSend":true,
            "group":{"creator":"a","name":null,"revision":0,"picture":0,"isPublic":false},
            "messages":[
              {"seq":1,"sender":"a","text":"Shared a story","created":5,"storyCard":{"kind":"share","id":"s1","status":"sent","audience":"public","expires":99}},
              {"seq":2,"sender":"a","text":"Invited you to collaborate on a story","created":6,"storyCard":{"kind":"tag"}},
              {"seq":3,"sender":"a","text":"Hi","created":7}]},
            {"id":"r2","members":["c","d"],"canSend":true,"group":{"creator":"c","name":"Hikers","revision":3,"picture":7,"isPublic":1}}]}"""
        val rooms = client().listRooms()
        assertEquals(GroupDetails(creator = "a", revision = 0, isPublic = false), rooms[0].group)
        assertEquals(GroupDetails("c", "Hikers", 3, "7", true), rooms[1].group)
        assertEquals(
            listOf(StoryCard("share", "s1", "sent", "public", 99), StoryCard("tag"), null),
            rooms[0].messages.map { it.storyCard },
        )
    }

    private companion object {
        const val CODE = "0b9f3c1e-1111-4222-8333-444455556666"
    }
}
