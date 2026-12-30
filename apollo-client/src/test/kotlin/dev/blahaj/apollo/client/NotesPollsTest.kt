package dev.blahaj.apollo.client

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class NotesPollsTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun client(token: String? = "tok-123"): ApolloClient =
        ApolloClient(token = token, baseUrl = server.url("/").toString())

    private val ownJson =
        """{"id":"note-1","owner":"u-1","text":"listening to music","expires":1798662089,"score":0,"vote":0}"""
    private val friendJson =
        """{"id":"note-2","owner":"u-2","text":"coffee?","expires":1798662100,"score":2,"vote":0}"""

    @Test
    fun listNotesUsesStateEtagCacheAndForceRefresh() = runBlocking {
        val firstBody = """{"notes":[$ownJson,$friendJson]}"""
        server.enqueue(jsonResponse(firstBody, headers = mapOf("ETag" to "\"notes-v1\"")))
        server.enqueue(jsonResponse("", code = 304))
        server.enqueue(jsonResponse(firstBody, headers = mapOf("ETag" to "\"notes-v1\"")))
        server.enqueue(jsonResponse("{}"))
        server.enqueue(jsonResponse("""{"notes":{}}"""))
        val client = client()

        val first = client.listNotes()
        assertEquals(listOf("note-1", "note-2"), first.map { it.id })
        val second = client.listNotes()
        assertEquals(first, second)
        val refreshed = client.listNotes(forceRefresh = true)
        assertEquals(first, refreshed)

        val firstRequest = server.takeRequest()
        assertEquals("GET", firstRequest.method)
        assertEquals("/state", firstRequest.target)
        assertEquals("Bearer tok-123", firstRequest.headers["Authorization"])
        assertEquals("\"notes-v1\"", server.takeRequest().headers["If-None-Match"])
        assertNull(server.takeRequest().headers["If-None-Match"])

        assertTrue(client.listNotes().isEmpty())
        // One unreadable field must not take the rest of the state down with it.
        assertTrue(client.listNotes().isEmpty())
    }

    @Test
    fun setNotePostsTextAndValidatesInput() = runBlocking {
        server.enqueue(jsonResponse("""{"note":$ownJson}"""))
        val max = "a".repeat(60)
        val maxJson = """{"id":"note-3","owner":"u-1","text":"$max","expires":1798662090,"score":0,"vote":0}"""
        server.enqueue(jsonResponse("""{"note":$maxJson}"""))
        val client = client()

        val note = client.setNote("listening to music")
        assertEquals("note-1", note.id)
        assertEquals(1798662089L, note.expires)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/me/note", request.target)
        assertEquals("Bearer tok-123", request.headers["Authorization"])
        assertEquals("application/json", request.headers["Content-Type"])
        assertEquals("listening to music", request.jsonObject().stringField("text"))
        assertEquals(1, request.jsonObject().size)

        val maxNote = client.setNote(max)
        assertEquals(max, maxNote.text)
        assertEquals(2, server.requestCount)
        server.takeRequest()

        for (bad in listOf("", "   ", "a".repeat(61))) {
            try {
                client.setNote(bad)
                fail("expected validation for '$bad'")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("non-empty note of up to 60 characters"))
            }
        }
        assertEquals(2, server.requestCount)

        server.enqueue(jsonResponse("{}"))
        try {
            client.setNote("hello")
            fail("expected invalid payload")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("invalid payload"))
        }
    }

    @Test
    fun setNoteReportsExistingNoteConflictWithoutRetry() = runBlocking {
        server.enqueue(
            jsonResponse("""{"error":"Your note changed. Reopen it to try again."}""", code = 409),
        )
        server.enqueue(
            jsonResponse("""{"error":"Your note changed. Reopen it to try again."}""", code = 200),
        )
        server.enqueue(jsonResponse("""{"error":"Check your note."}""", code = 400))
        val client = client()

        for (status in listOf(409, 200)) {
            try {
                client.setNote("another note")
                fail("expected conflict for $status")
            } catch (e: ApolloApiException) {
                assertEquals(status, e.status)
                assertEquals("/me/note", e.path)
                val message = e.apiMessage.orEmpty()
                assertTrue(message.contains("A note already exists and cannot be changed"))
                assertTrue(message.contains("Delete the existing note first"))
                assertTrue(message.contains("until it expires"))
            }
            val request = server.takeRequest()
            assertEquals("/me/note", request.target)
            assertEquals("another note", request.jsonObject().stringField("text"))
        }

        try {
            client.setNote("hello")
            fail("expected 400")
        } catch (e: ApolloApiException) {
            assertEquals(400, e.status)
            assertEquals("Check your note.", e.apiMessage)
        }
        server.takeRequest()
        assertEquals(3, server.requestCount)
    }

    @Test
    fun deleteNotePostsRemoveAndValidatesResponse(): Unit = runBlocking {
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"error":"Check your note."}""", code = 400))
        server.enqueue(jsonResponse("""{"ok":false}"""))
        server.enqueue(jsonResponse("{}"))
        val client = client()

        client.deleteNote("note-1")
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/me/note", request.target)
        assertEquals("Bearer tok-123", request.headers["Authorization"])
        assertEquals("application/json", request.headers["Content-Type"])
        assertEquals("note-1", request.jsonObject().stringField("remove"))

        for (bad in listOf("", "   ")) {
            try {
                client.deleteNote(bad)
                fail("expected validation")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("non-empty noteId"))
            }
        }
        assertEquals(1, server.requestCount)

        try {
            client.deleteNote("note-1")
            fail("expected 400")
        } catch (e: ApolloApiException) {
            assertEquals(400, e.status)
            assertEquals("Check your note.", e.apiMessage)
        }
        server.takeRequest()

        try {
            client.deleteNote("note-1")
            fail("expected invalid payload")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("invalid payload"))
        }
        server.takeRequest()

        try {
            client.deleteNote("note-1")
            fail("expected invalid payload")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("invalid payload"))
        }
        server.takeRequest()
    }

    @Test
    fun voteNotePostsEncodedPathAndValidatesInput(): Unit = runBlocking {
        server.enqueue(jsonResponse("""{"score":1,"vote":1}"""))
        server.enqueue(jsonResponse("""{"score":-1,"vote":-1}"""))
        server.enqueue(jsonResponse("""{"score":0,"vote":0}"""))
        server.enqueue(jsonResponse("""{"error":"That note is no longer available"}""", code = 404))
        server.enqueue(jsonResponse("{}"))
        val client = client()

        val up = client.voteNote("note/2", 1)
        assertEquals(1, up.score)
        assertEquals(1, up.vote)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/notes/note%2F2/vote", request.url.encodedPath)
        assertEquals("Bearer tok-123", request.headers["Authorization"])
        assertEquals(1.0, request.jsonObject().numberField("vote"))

        for (vote in listOf(-1, 0)) {
            val result = client.voteNote("note-2", vote)
            assertEquals(vote, result.vote)
            assertEquals(vote.toDouble(), server.takeRequest().jsonObject().numberField("vote"))
        }

        for (vote in listOf(2, -2)) {
            try {
                client.voteNote("note-2", vote)
                fail("expected vote validation")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("vote to be 1"))
            }
        }
        for (id in listOf("", " ", ".", "..")) {
            try {
                client.voteNote(id, 1)
                fail("expected id validation")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("non-empty noteId"))
            }
        }
        assertEquals(3, server.requestCount)

        try {
            client.voteNote("note-1", 1)
            fail("expected 404")
        } catch (e: ApolloApiException) {
            assertTrue(e.message.orEmpty().contains("That note is no longer available"))
        }
        server.takeRequest()

        try {
            client.voteNote("note-2", 1)
            fail("expected invalid payload")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("invalid payload"))
        }
        server.takeRequest()
    }

    @Test
    fun votePollPostsChoiceAndValidates(): Unit = runBlocking {
        server.enqueue(jsonResponse("""{"closed":false,"choice":0,"counts":[1,0]}"""))
        server.enqueue(jsonResponse("""{"error":"You can’t vote in your own poll."}""", code = 403))
        server.enqueue(jsonResponse("""{"closed":false}"""))
        val client = client()

        val result = client.votePoll("story/1", 0)
        assertFalse(result.closed)
        assertEquals(0, result.choice)
        assertEquals(listOf(1, 0), result.counts)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/stories/story%2F1/poll", request.url.encodedPath)
        assertEquals("Bearer tok-123", request.headers["Authorization"])
        assertEquals(0.0, request.jsonObject().numberField("choice"))

        try {
            client.votePoll("story-1", -1)
            fail("expected choice validation")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("non-negative integer"))
        }
        for (id in listOf("", " ", ".", "..")) {
            try {
                client.votePoll(id, 0)
                fail("expected id validation")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains("non-empty storyId"))
            }
        }
        assertEquals(1, server.requestCount)

        try {
            client.votePoll("story-1", 0)
            fail("expected 403")
        } catch (e: ApolloApiException) {
            assertEquals(403, e.status)
            assertTrue(e.message.orEmpty().contains("own poll"))
        }
        server.takeRequest()

        try {
            client.votePoll("story-1", 0)
            fail("expected invalid payload")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("invalid payload"))
        }
        server.takeRequest()
    }

    @Test
    fun getPollResultsValidatesAndListStoriesPreservesPoll() = runBlocking {
        server.enqueue(jsonResponse("""{"closed":false,"counts":[2,1]}"""))
        server.enqueue(jsonResponse("""{"closed":false}"""))
        server.enqueue(jsonResponse("""{"closed":false,"counts":["bad"]}"""))
        server.enqueue(
            jsonResponse(
                """
                {
                  "stories": [
                    {
                      "id": "story-1",
                      "author": "u-1",
                      "public": false,
                      "created": 1,
                      "viewed": false,
                      "poll": {"question": "tea or coffee?", "options": ["tea", "coffee"]}
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        val client = client()

        val withCounts = client.getPollResults("story-1")
        assertFalse(withCounts.closed)
        assertNull(withCounts.choice)
        assertEquals(listOf(2, 1), withCounts.counts)
        val firstRequest = server.takeRequest()
        assertEquals("GET", firstRequest.method)
        assertEquals("/stories/story-1/poll", firstRequest.target)

        val closedOnly = client.getPollResults("story-1")
        assertFalse(closedOnly.closed)
        assertNull(closedOnly.counts)
        server.takeRequest()

        try {
            client.getPollResults("story-1")
            fail("expected invalid payload")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("invalid payload"))
        }
        server.takeRequest()

        try {
            client.getPollResults("")
            fail("expected id validation")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("non-empty storyId"))
        }

        val stories = client.listStories()
        assertEquals(1, stories.size)
        assertEquals("tea or coffee?", stories.single().poll?.question)
        assertEquals(listOf("tea", "coffee"), stories.single().poll?.options)
        val stateRequest = server.takeRequest()
        assertEquals("GET", stateRequest.method)
        assertEquals("/state", stateRequest.target)
    }

    @Test
    fun photoStoryWithoutWordsStillSendsText() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"story-photo"}"""))
        client().createStory(CreateStoryOptions(photo = "AAAA"))
        assertEquals("", server.takeRequest().jsonObject().stringField("text"))
    }

    @Test
    fun createStoryAttachesPollDefaultsNormalizesSongLinkAndValidates() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"story-p4"}"""))
        server.enqueue(jsonResponse("""{"id":"story-p5"}"""))
        val client = client()

        val pollStory = client.createStory(
            CreateStoryOptions(
                text = "poll story",
                poll = StoryPollInput(question = "Tea or coffee?", options = listOf("Tea", "Coffee")),
            ),
        )
        assertEquals("story-p4", pollStory.id)
        val pollRequest = server.takeRequest().jsonObject()
        val poll = pollRequest["poll"] as JsonObject
        assertEquals("Tea or coffee?", poll.stringField("question"))
        val options = poll["options"] as JsonArray
        assertEquals(listOf("Tea", "Coffee"), options.map { (it as kotlinx.serialization.json.JsonPrimitive).content })
        assertEquals(0.5, poll.numberField("x"))
        assertEquals(0.5, poll.numberField("y"))
        assertEquals(1.0, poll.numberField("scale"))
        assertEquals(0.0, poll.numberField("rotation"))
        assertEquals(0.75, poll.numberField("aspect"))

        val songStory = client.createStory(
            CreateStoryOptions(
                text = "song story",
                songLink = "https://music.apple.com/gb/song/cruel-summer/1468058171",
            ),
        )
        assertEquals("story-p5", songStory.id)
        assertEquals("apple:gb:1468058171", server.takeRequest().jsonObject().stringField("songLink"))

        try {
            client.createStory(
                CreateStoryOptions(
                    text = "bad poll",
                    poll = StoryPollInput(question = "Q", options = listOf("OnlyOne")),
                ),
            )
            fail("expected poll validation")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("between 2 and 4"))
        }
        try {
            client.createStory(
                CreateStoryOptions(text = "both", songLink = "apple:us:123", musicId = "clip-1"),
            )
            fail("expected mutual exclusion")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("cannot specify both songLink and musicId"))
        }
        try {
            client.createStory(CreateStoryOptions(photo = "", text = ""))
            fail("expected content validation")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("at least one of photo"))
        }
        assertEquals(2, server.requestCount)
    }
}
