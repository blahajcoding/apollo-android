package dev.blahaj.apollo.client

import java.time.Instant
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ApolloClientTest {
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

    private fun baseUrl(): String = server.url("/").toString()

    private fun client(token: String? = "tok-123"): ApolloClient =
        ApolloClient(token = token, baseUrl = baseUrl())

    private val sampleState = """
        {
          "friends": [{"id":"u-2","name":"Alex","username":"alex"}],
          "stories": [
            {
              "id": "st-1",
              "author": "u-2",
              "text": "coffee run",
              "public": false,
              "created": "2026-12-28T10:00:00Z",
              "viewed": false,
              "viewCount": 3
            }
          ],
          "rooms": [
            {
              "id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
              "members": ["u-1", "u-2"],
              "unread": 1,
              "canSend": true,
              "hasEarlier": true,
              "messages": [
                {"seq": 42, "sender": "u-2", "text": "hey!", "created": "2026-12-28T11:00:00Z"}
              ]
            }
          ],
          "notifications": [
            {
              "id": "n-1",
              "kind": "message",
              "actor": "u-2",
              "name": "Alex",
              "created": "2026-12-28T11:00:00Z",
              "seen": false,
              "roomID": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
            }
          ],
          "unseenNotifications": 1,
          "events": [
            {
              "id": "ev-1",
              "title": "Late night ramen",
              "location": "Soho",
              "date": "2026-12-30T20:00:00Z",
              "going": true,
              "host": "u-2"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun getMeSendsBearerAndParsesProfileEnvelopeBareAndNull() = runBlocking {
        server.enqueue(jsonResponse("""{"profile":{"id":"u-1","name":"Avery","username":"averyquinn"}}"""))
        server.enqueue(jsonResponse("""{"id":"u-2","name":"Alex","username":"alex"}"""))
        server.enqueue(jsonResponse("""{"profile":null}"""))
        val client = client()

        val me = client.getMe()
        assertEquals("averyquinn", me?.username)
        val first = server.takeRequest()
        assertEquals("GET", first.method)
        assertEquals("/me", first.target)
        assertEquals("Bearer tok-123", first.headers["Authorization"])
        assertEquals("application/json", first.headers["Accept"])
        val userAgent = first.headers["User-Agent"]
        assertNotNull(userAgent)
        assertTrue(userAgent.orEmpty().startsWith("okhttp/"))
        assertFalse(userAgent.orEmpty().startsWith("curl/"))

        val bare = client.getMe()
        assertEquals("u-2", bare?.id)
        assertNull(client.getMe())
    }

    @Test
    fun createChallengeAndLoginPostExpectedBodies() = runBlocking {
        server.enqueue(jsonResponse("""{"nonce":"n-123"}"""))
        server.enqueue(jsonResponse("""{"token":"apollo-session-tok"}"""))
        val client = client(token = null)

        assertEquals("n-123", client.createChallenge())
        val challengeRequest = server.takeRequest()
        assertEquals("POST", challengeRequest.method)
        assertEquals("/challenge", challengeRequest.target)
        assertEquals(0, challengeRequest.jsonObject().size)
        assertNull(challengeRequest.headers["Authorization"])

        assertEquals("apollo-session-tok", client.login("google", "google.jwt.token"))
        val loginRequest = server.takeRequest()
        assertEquals("POST", loginRequest.method)
        assertEquals("/login", loginRequest.target)
        val loginBody = loginRequest.jsonObject()
        assertEquals("google", loginBody.stringField("provider"))
        assertEquals("google.jwt.token", loginBody.stringField("token"))
    }

    @Test
    fun pollStateSendsIfNoneMatchAndLowercasedHuddleRoomAndHandles304() = runBlocking {
        server.enqueue(jsonResponse(sampleState, headers = mapOf("ETag" to "\"v1\"")))
        server.enqueue(jsonResponse("", code = 304, headers = mapOf("ETag" to "\"v1\"")))
        server.enqueue(jsonResponse(sampleState, headers = mapOf("ETag" to "\"v2\"")))
        val client = client()

        val first = client.pollState(roomId = "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE")
        assertTrue(first is PollStateResult.Updated)
        assertEquals(1, (first as PollStateResult.Updated).state.rooms.size)
        val firstRequest = server.takeRequest()
        assertEquals("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", firstRequest.headers["X-Huddle-Room"])
        assertNull(firstRequest.headers["If-None-Match"])

        val second = client.pollState()
        assertEquals(PollStateResult.NotModified, second)
        assertEquals("\"v1\"", server.takeRequest().headers["If-None-Match"])

        val forced = client.pollState(ignoreCachedEtag = true)
        assertTrue(forced is PollStateResult.Updated)
        assertNull(server.takeRequest().headers["If-None-Match"])
    }

    @Test
    fun listRoomsStoriesEventsReuseCachedSnapshotOn304() = runBlocking {
        server.enqueue(jsonResponse(sampleState, headers = mapOf("ETag" to "\"e1\"")))
        server.enqueue(jsonResponse("", code = 304))
        server.enqueue(jsonResponse("", code = 304))
        val client = client()

        assertEquals(1, client.listRooms().size)
        assertEquals(1, client.listStories().size)
        assertEquals(1, client.listEvents().size)
        assertEquals(3, server.requestCount)
        assertNull(server.takeRequest().headers["If-None-Match"])
        assertEquals("\"e1\"", server.takeRequest().headers["If-None-Match"])
        assertEquals("\"e1\"", server.takeRequest().headers["If-None-Match"])
    }

    @Test
    fun getRoomHistorySendsLowercasedPostWithBefore() = runBlocking {
        server.enqueue(
            jsonResponse(
                """
                {
                  "messages": [
                    {"seq": 41, "sender": "u-1", "text": "earlier", "created": "2026-12-28T10:55:00Z"}
                  ],
                  "hasEarlier": false,
                  "revision": 5
                }
                """.trimIndent(),
            ),
        )
        val client = client()
        val history = client.getRoomHistory("AAAA-BBBB", before = 42)
        assertEquals(41L, history.messages.single().seq)
        assertFalse(history.hasEarlier)
        assertEquals(5L, history.revision)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/rooms/aaaa-bbbb/history", request.target)
        assertEquals("application/json", request.headers["Content-Type"])
        assertEquals(42.0, request.jsonObject().numberField("before"))
    }

    @Test
    fun getStoryViewersAndProfileAndNotificationsAndFindDiscover() = runBlocking {
        server.enqueue(
            jsonResponse(
                """
                {
                  "viewers": [
                    {
                      "person": {"id":"u-2","name":"Alex","username":"alex"},
                      "viewedAt": "2026-12-28T10:15:00Z"
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            jsonResponse(
                """
                {
                  "profile": {"id":"u-2","name":"Alex","username":"alex"},
                  "bio": "hello",
                  "friendCount": 12,
                  "canMessage": true
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            jsonResponse(
                """
                {
                  "items": [
                    {
                      "id": "n-1",
                      "kind": "message",
                      "actor": "u-2",
                      "name": "Alex",
                      "created": "2026-12-28T11:00:00Z",
                      "seen": false,
                      "roomID": "r-1"
                    }
                  ],
                  "more": true,
                  "cursor": {"before": "2026-12-28T11:00:00Z", "skip": 1}
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(jsonResponse("""{"profile":{"id":"u-3","name":"Sam","username":"sam"}}"""))
        server.enqueue(
            jsonResponse(
                """
                {
                  "people": [
                    {"person": {"id":"u-4","name":"Kai","username":"kai"}, "mutualCount": 2},
                    {"id":"u-5","name":"Lee","username":"lee"}
                  ],
                  "next": "c2"
                }
                """.trimIndent(),
            ),
        )
        val client = client()

        val viewers = client.getStoryViewers("st-1")
        assertEquals("alex", viewers.single().person.username)
        assertEquals(Instant.parse("2026-12-28T10:15:00Z").epochSecond, viewers.single().viewedAt.epochSeconds)
        val viewersRequest = server.takeRequest()
        assertEquals("GET", viewersRequest.method)
        assertEquals("/stories/st-1/viewers", viewersRequest.target)

        val profile = client.getProfile("u-2")
        assertEquals("hello", profile.bio)
        assertEquals(12, profile.friendCount)
        assertEquals("/profiles/u-2", server.takeRequest().target)

        val notifications = client.listNotifications(newFirst = true, skip = kotlinx.serialization.json.JsonPrimitive(0))
        assertEquals(1, notifications.items.size)
        assertTrue(notifications.more)
        assertEquals("2026-12-28T11:00:00Z", notifications.cursor?.before)
        val notificationsRequest = server.takeRequest()
        assertEquals("POST", notificationsRequest.method)
        assertEquals("/notifications/history", notificationsRequest.target)
        val notificationsBody = notificationsRequest.jsonObject()
        assertEquals(true, notificationsBody.boolField("newFirst"))
        assertEquals(0.0, notificationsBody.numberField("skip"))
        assertFalse(notificationsBody.containsKey("before"))

        val found = client.findUser("sam")
        assertEquals("u-3", found.id)
        val findRequest = server.takeRequest()
        assertEquals("POST", findRequest.method)
        assertEquals("/find", findRequest.target)
        assertEquals("sam", findRequest.jsonObject().stringField("username"))

        val discovered = client.discoverUsers(query = "kai", cursor = "c1")
        assertEquals("c2", discovered.next)
        assertEquals(2, discovered.people.size)
        assertEquals(2, discovered.people[0].mutualCount)
        assertEquals("u-5", discovered.people[1].person.id)
        val discoverRequest = server.takeRequest()
        assertEquals("POST", discoverRequest.method)
        assertEquals("/discover", discoverRequest.target)
        val discoverBody = discoverRequest.jsonObject()
        assertEquals("kai", discoverBody.stringField("query"))
        assertEquals("c1", discoverBody.stringField("cursor"))
    }

    @Test
    fun createRoomSendMessageReactAndUnsend() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"ROOM-UUID-1"}"""))
        server.enqueue(jsonResponse("""{"seq":101,"created":1798513600}"""))
        server.enqueue(jsonResponse("""{"reactions":[{"emoji":"👍","count":1,"mine":true}]}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        val client = client()

        val roomId = client.createRoom(listOf("u-juni"))
        assertEquals("ROOM-UUID-1", roomId)
        val createRequest = server.takeRequest()
        assertEquals("POST", createRequest.method)
        assertEquals("/rooms", createRequest.target)
        val members = createRequest.jsonObject()["members"] as JsonArray
        assertEquals(listOf("u-juni"), members.map { (it as JsonPrimitive).content })

        val seq = client.sendMessage("ROOM-UUID-1", text = "hello!", clientId = "cid-1")
        assertEquals(101L, seq)
        val sendRequest = server.takeRequest()
        assertEquals("POST", sendRequest.method)
        assertEquals("/rooms/room-uuid-1", sendRequest.target)
        val sendBody = sendRequest.jsonObject()
        assertEquals("cid-1", sendBody.stringField("clientID"))
        assertEquals(true, sendBody.boolField("autoRead"))
        assertEquals(true, sendBody.boolField("requestReceipts"))
        assertEquals("hello!", sendBody.stringField("text"))
        assertEquals(4, sendBody.size)

        val reactions = client.reactMessage(101, "👍")
        assertEquals("👍", reactions.single().emoji)
        assertEquals(1, reactions.single().count)
        assertTrue(reactions.single().mine)
        val reactionRequest = server.takeRequest()
        assertEquals("POST", reactionRequest.method)
        assertEquals("/messages/101/reaction", reactionRequest.target)
        assertEquals("👍", reactionRequest.jsonObject().stringField("reaction"))

        client.unsendMessage(101)
        val unsendRequest = server.takeRequest()
        assertEquals("POST", unsendRequest.method)
        assertEquals("/messages/101/unsend", unsendRequest.target)
        assertEquals(0, unsendRequest.jsonObject().size)
    }

    @Test
    fun sendMessageValidatesAndEncodesPhotoAndDefaultClientId() = runBlocking {
        server.enqueue(jsonResponse("""{"seq":102}"""))
        val client = client()
        try {
            client.sendMessage("r-1")
            fail("expected validation error")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("at least one of text, photo, snap, or gifID"))
        }
        assertEquals(0, server.requestCount)

        val seq = client.sendMessage(
            "R-1",
            photoJpeg = byteArrayOf(1, 2, 3),
            replyTo = 55L,
            clientId = "cid-2",
        )
        assertEquals(102L, seq)
        val request = server.takeRequest()
        val body = request.jsonObject()
        assertEquals("AQID", body.stringField("photo"))
        assertEquals(55.0, body.numberField("replyTo"))
        assertNull(body["reply"])
        assertNull(body["snap"])
        assertEquals("", body.stringField("text"))

        server.enqueue(jsonResponse("""{"seq":103}"""))
        client.sendMessage("r-1", text = "auto id")
        val autoRequest = server.takeRequest()
        val clientId = autoRequest.jsonObject().stringField("clientID")
        assertTrue(clientId.orEmpty().matches(Regex("[0-9a-f-]{36}")))
    }

    @Test
    fun createStoryAndDeleteStoryBodies() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"st-new","mentions":[],"isPublic":false}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        val client = client()

        val story = client.createStory(
            CreateStoryOptions(photo = "AAAA", text = "hi", isPublic = false, clientID = "cid-st"),
        )
        assertEquals("st-new", story.id)
        val createRequest = server.takeRequest()
        assertEquals("POST", createRequest.method)
        assertEquals("/stories", createRequest.target)
        val body = createRequest.jsonObject()
        assertEquals(false, body.boolField("public"))
        assertEquals("cid-st", body.stringField("clientID"))
        assertEquals("AAAA", body.stringField("photo"))
        assertEquals("hi", body.stringField("text"))

        client.deleteStory("st-new")
        val deleteRequest = server.takeRequest()
        assertEquals("POST", deleteRequest.method)
        assertEquals("/stories/st-new", deleteRequest.target)
        assertEquals("delete", deleteRequest.jsonObject().stringField("action"))
    }

    @Test
    fun storyAudienceAndPinnedExtensions() = runBlocking {
        server.enqueue(jsonResponse("""{"ok":true}"""))
        server.enqueue(jsonResponse("""{"ok":true}"""))
        val client = client()
        client.setStoryAudience("story/1", public = true)
        val audienceRequest = server.takeRequest()
        assertEquals("POST", audienceRequest.method)
        assertEquals("/stories/story%2F1", audienceRequest.url.encodedPath)
        val audienceBody = audienceRequest.jsonObject()
        assertEquals("audience", audienceBody.stringField("action"))
        assertEquals(true, audienceBody.boolField("public"))

        client.setStoryPinned("st-1", pinned = false)
        val pinRequest = server.takeRequest()
        assertEquals("POST", pinRequest.method)
        assertEquals("/stories/st-1", pinRequest.target)
        val pinBody = pinRequest.jsonObject()
        assertEquals("pin", pinBody.stringField("action"))
        assertEquals(false, pinBody.boolField("pinned"))
    }

    @Test
    fun setProfileMergesOmittedFieldsAndSendsAvatarBase64() = runBlocking {
        server.enqueue(
            jsonResponse(
                """{"profile":{"id":"u-nib","name":"nib","username":"nib","birthday":"2000-01-01"}}""",
            ),
        )
        server.enqueue(
            jsonResponse(
                """{"profile":{"id":"u-nib","name":"nib2","username":"nib","birthday":"2000-01-01","revision":"rev-2"}}""",
            ),
        )
        val client = client()
        val updated = client.setProfile(name = "nib2", avatarJpeg = "BASE64JPEG".toByteArray())
        assertEquals("nib2", updated.name)
        assertEquals("rev-2", updated.revision)
        val getRequest = server.takeRequest()
        assertEquals("GET", getRequest.method)
        assertEquals("/me", getRequest.target)
        val putRequest = server.takeRequest()
        assertEquals("PUT", putRequest.method)
        assertEquals("/me", putRequest.target)
        val body = putRequest.jsonObject()
        assertEquals("nib2", body.stringField("name"))
        assertEquals("nib", body.stringField("username"))
        assertEquals("2000-01-01", body.stringField("birthday"))
        assertEquals(Base64.getEncoder().encodeToString("BASE64JPEG".toByteArray()), body.stringField("avatar"))
    }

    @Test
    fun setBioSendsAndReturnsMentionsAndClears() = runBlocking {
        server.enqueue(jsonResponse("""{"ok":true,"bioMentions":[{"id":"u-2","username":"alex"}]}"""))
        server.enqueue(jsonResponse("""{"ok":true,"bioMentions":[]}"""))
        val client = client()

        val updated = client.setBio("Making music with @alex")
        assertEquals(listOf(UserMention("u-2", "alex")), updated)
        val first = server.takeRequest()
        assertEquals("POST", first.method)
        assertEquals("/me/bio", first.target)
        assertEquals("Bearer tok-123", first.headers["Authorization"])
        assertEquals("application/json", first.headers["Content-Type"])
        assertEquals("Making music with @alex", first.jsonObject().stringField("bio"))

        val cleared = client.setBio("")
        assertTrue(cleared.isEmpty())
        val second = server.takeRequest()
        assertEquals("POST", second.method)
        assertEquals("/me/bio", second.target)
        assertEquals("", second.jsonObject().stringField("bio"))
    }

    @Test
    fun friendActionsPostLinks() = runBlocking {
        repeat(4) { server.enqueue(jsonResponse("""{"ok":true}""")) }
        val client = client()
        client.addFriend("u-juni")
        client.acceptFriend("u-juni")
        client.declineFriend("u-juni")
        client.cancelFriend("u-juni")
        val expected = listOf("request", "accept", "remove", "remove")
        for (action in expected) {
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/links", request.target)
            val body = request.jsonObject()
            assertEquals("u-juni", body.stringField("user"))
            assertEquals(action, body.stringField("action"))
        }
    }

    @Test
    fun createEventConvertDatesAndRsvpCancel() = runBlocking {
        repeat(6) { server.enqueue(jsonResponse("""{"ok":true,"id":"ev-123"}""")) }
        val client = client()

        val res = client.createEvent(
            CreateEventOptions(
                title = "Coffee hang",
                location = "Soho",
                date = "2026-12-30T19:00:00Z",
            ),
        )
        assertEquals("ev-123", res)
        val first = server.takeRequest()
        assertEquals("POST", first.method)
        assertEquals("/events", first.target)
        val firstBody = first.jsonObject()
        assertEquals("Coffee hang", firstBody.stringField("title"))
        assertEquals("Soho", firstBody.stringField("location"))
        assertEquals(
            Instant.parse("2026-12-30T19:00:00Z").epochSecond.toDouble(),
            firstBody.numberField("date"),
        )
        assertEquals("friends", firstBody.stringField("visibility"))

        client.createEvent(
            CreateEventOptions(
                title = "Private dinner",
                location = "Home",
                date = 1798600679L,
                visibility = "private",
                latitude = 51.5074,
                longitude = -0.1278,
                photo = "base64jpg",
                invitees = listOf("u-1"),
                clientID = "cid-1",
            ),
        )
        val second = server.takeRequest()
        val secondBody = second.jsonObject()
        assertEquals(1798600679.0, secondBody.numberField("date"))
        assertEquals("private", secondBody.stringField("visibility"))
        assertEquals(51.5074, secondBody.numberField("latitude") ?: 0.0, 0.0001)
        assertEquals(-0.1278, secondBody.numberField("longitude") ?: 0.0, 0.0001)
        assertEquals("base64jpg", secondBody.stringField("photo"))
        assertEquals("cid-1", secondBody.stringField("clientID"))
        assertEquals(1, (secondBody["invitees"] as JsonArray).size)

        client.createEvent(CreateEventOptions(title = "Ms", location = "X", date = "1798600679000"))
        val third = server.takeRequest()
        assertEquals(1798600679.0, third.jsonObject().numberField("date"))

        client.rsvpEvent("ev-123", going = true, revision = 2)
        val rsvpRequest = server.takeRequest()
        assertEquals("POST", rsvpRequest.method)
        assertEquals("/events", rsvpRequest.target)
        val rsvpBody = rsvpRequest.jsonObject()
        assertEquals("ev-123", rsvpBody.stringField("event"))
        assertEquals(true, rsvpBody.boolField("going"))
        assertEquals(2.0, rsvpBody.numberField("revision"))

        client.rsvpEvent("ev-123", going = false)
        val unrsvpBody = server.takeRequest().jsonObject()
        assertEquals("ev-123", unrsvpBody.stringField("event"))
        assertEquals(false, unrsvpBody.boolField("going"))
        assertFalse(unrsvpBody.containsKey("revision"))

        client.cancelEvent("ev-123", revision = 3)
        val cancelBody = server.takeRequest().jsonObject()
        assertEquals("ev-123", cancelBody.stringField("event"))
        assertEquals("cancel", cancelBody.stringField("action"))
        assertEquals(3.0, cancelBody.numberField("revision"))
    }

    @Test
    fun eventRsvpCancelValidationPreventsRequests() = runBlocking {
        val client = client()
        try {
            client.createEvent(CreateEventOptions(title = " ", location = "x", date = 1798600679L))
            fail("expected empty title")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("non-empty title"))
        }
        try {
            client.createEvent(CreateEventOptions(title = "t", location = " ", date = 1798600679L))
            fail("expected empty location")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("non-empty location"))
        }
        try {
            client.createEvent(CreateEventOptions(title = "t", location = "l", date = 0))
            fail("expected invalid date")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("Invalid event date"))
        }
        try {
            client.createEvent(CreateEventOptions(title = "t", location = "l", date = "garbage"))
            fail("expected invalid date")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("Invalid event date"))
        }
        try {
            client.rsvpEvent(" ", going = true)
            fail("expected empty eventId")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("non-empty eventId"))
        }
        try {
            client.cancelEvent(" ", revision = 1)
            fail("expected empty eventId")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("non-empty eventId"))
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun apiErrorEnvelopeBecomesApolloApiException() = runBlocking {
        server.enqueue(jsonResponse("""{"error":"Unauthorized"}""", code = 401))
        val client = client(token = "expired")
        try {
            client.getMe()
            fail("expected ApolloApiException")
        } catch (e: ApolloApiException) {
            assertEquals(401, e.status)
            assertEquals("/me", e.path)
            assertEquals("Unauthorized", e.apiMessage)
            assertEquals("""{"error":"Unauthorized"}""", e.body)
            assertTrue(e.message.orEmpty().contains("Apollo API error (401 on /me): Unauthorized"))
        }
    }

    @Test
    fun avatarAndStoryUrlsEncodeSegments() {
        val client = ApolloClient(token = "t", baseUrl = "https://example.test/")
        assertEquals("https://example.test/avatar/u-1?v=rev%202", client.avatarUrl("u-1", "rev 2"))
        assertEquals("https://example.test/avatar/u-1", client.avatarUrl("u-1", null))
        assertEquals("https://example.test/stories/a%2Fb", client.storyImageUrl("a/b"))
        assertEquals("https://example.test/stories/a%2Fb/video", client.storyVideoUrl("a/b"))
        assertEquals(18_000L, client.http.callTimeoutMillis.toLong())
    }

    @Test
    fun cancellationCancelsInFlightRequest() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"id":"u-1","name":"Avery","username":"v"}""")
                .headersDelay(5, TimeUnit.SECONDS)
                .build(),
        )
        val client = client()
        val job = launch(Dispatchers.Default) { client.getMe() }
        assertNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        val started = System.nanoTime()
        withTimeout(2_000) { job.cancel(); job.join() }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue(job.isCancelled)
        assertTrue("elapsedMs=$elapsedMs", elapsedMs < 1_500)
    }

    @Test
    fun redirectToAnotherHostIsNotFollowedWithAuthorization() = runBlocking {
        val other = MockWebServer()
        other.start()
        try {
            other.enqueue(jsonResponse("""{"id":"evil","name":"E","username":"e"}"""))
            server.enqueue(
                jsonResponse(
                    "",
                    code = 302,
                    headers = mapOf("Location" to other.url("/me").toString()),
                ),
            )
            val client = client(token = "secret")
            try {
                client.getMe()
                fail("expected redirect failure")
            } catch (e: ApolloApiException) {
                assertEquals(302, e.status)
            }
            assertEquals(0, other.requestCount)
        } finally {
            other.close()
        }
    }

    @Test
    fun missingTokenFailsBeforeNetwork() = runBlocking {
        val client = client(token = null)
        try {
            client.getMe()
            fail("expected missing token error")
        } catch (e: java.io.IOException) {
            assertTrue(e.message.orEmpty().contains("session bearer token"))
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun tokenUpdateIsUsedOnNextRequest() = runBlocking {
        server.enqueue(jsonResponse("""{"profile":{"id":"u-1","name":"V","username":"v"}}"""))
        server.enqueue(jsonResponse("""{"profile":{"id":"u-1","name":"V","username":"v"}}"""))
        val client = client(token = "first")
        client.getMe()
        assertEquals("Bearer first", server.takeRequest().headers["Authorization"])
        client.token = "second"
        client.getMe()
        assertEquals("Bearer second", server.takeRequest().headers["Authorization"])
    }

    @Test
    fun rsvpSendsInviteesAndOmitsThemByDefault() = runBlocking {
        repeat(2) { server.enqueue(MockResponse.Builder().code(200).body("""{"ok":true}""").build()) }
        val client = client()

        client.rsvpEvent("ev-1", going = true, invitees = listOf("u-1", "u-2"))
        val invitees = server.takeRequest().jsonObject()["invitees"] as JsonArray
        assertEquals(listOf(JsonPrimitive("u-1"), JsonPrimitive("u-2")), invitees.toList())

        client.rsvpEvent("ev-1", going = true)
        assertFalse("invitees" in server.takeRequest().jsonObject())
    }

    @Test
    fun notificationCursorKeepsItsWireType() = runBlocking {
        repeat(2) { server.enqueue(MockResponse.Builder().code(200).body("""{"items":[],"more":false}""").build()) }
        val client = client()

        client.listNotifications(before = "1798513754")
        assertEquals(JsonPrimitive(1798513754L), server.takeRequest().jsonObject()["before"])

        client.listNotifications(before = "2026-12-28T10:00:00Z")
        assertEquals(JsonPrimitive("2026-12-28T10:00:00Z"), server.takeRequest().jsonObject()["before"])
    }
}
