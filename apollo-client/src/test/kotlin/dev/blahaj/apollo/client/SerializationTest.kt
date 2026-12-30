package dev.blahaj.apollo.client

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SerializationTest {
    @Test
    fun decodesSampleStateWithMixedMembersAndTolerance() {
        val stateJson = """
            {
              "friends": [{"id":"u-2","name":"Alex","username":"alex"}],
              "incoming": [],
              "outgoing": [],
              "blocked": [],
              "stories": [
                {
                  "id": "st-1",
                  "author": "u-2",
                  "text": "coffee run",
                  "public": false,
                  "created": "2026-12-28T10:00:00Z",
                  "viewed": false,
                  "viewCount": 3,
                  "video": 1
                }
              ],
              "rooms": [
                {
                  "id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
                  "members": ["u-1", {"id":"u-2","name":"Alex","username":"alex"}],
                  "unread": 1,
                  "canSend": true,
                  "hasEarlier": true,
                  "messages": [
                    {
                      "seq": 42,
                      "sender": "u-2",
                      "text": "hey!",
                      "created": "2026-12-28T11:00:00Z"
                    }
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
        val state = ApolloJson.decodeFromString(AppState.serializer(), stateJson)
        assertEquals("alex", state.friends.single().username)
        val story = state.stories.single()
        assertEquals(Instant.parse("2026-12-28T10:00:00Z").epochSecond, story.created.epochSeconds)
        assertTrue(story.video)
        val room = state.rooms.single()
        assertEquals(2, room.members.size)
        assertEquals("u-1", room.members[0].id)
        assertNull(room.members[0].profile)
        assertEquals("u-2", room.members[1].id)
        assertEquals("alex", room.members[1].profile?.username)
        assertEquals(Instant.parse("2026-12-28T11:00:00Z").epochSecond, room.messages.single().created.epochSeconds)
        val notification = state.notifications.single()
        assertEquals("u-2", notification.actor?.id)
        assertNull(notification.actor?.profile)
        val event = state.events.single()
        assertEquals(Instant.parse("2026-12-30T20:00:00Z").epochSecond, event.date.epochSeconds)
        assertEquals(Going(count = 1, me = true), event.going)
        assertEquals("u-2", event.host?.id)
    }

    @Test
    fun decodesTimestampsFromIsoSecondsMillisNumericStringsAndGarbage() {
        val iso = "2026-12-28T10:00:00Z"
        val expected = Instant.parse(iso).epochSecond
        val cases = listOf(
            "\"$iso\"" to expected,
            "\"2026-12-28T11:00:00+01:00\"" to expected,
            "$expected" to expected,
            "${expected}000" to expected,
            "\"$expected\"" to expected,
            "\"${expected}000\"" to expected,
            "${expected}.75" to expected,
            "\"not-a-date\"" to 0L,
            "{}" to 0L,
        )
        for ((raw, wanted) in cases) {
            val json = """{"seq":1,"sender":"u-1","created":$raw}"""
            val message = ApolloJson.decodeFromString(Message.serializer(), json)
            assertEquals("raw=$raw", wanted, message.created.epochSeconds)
        }
    }

    @Test
    fun decodesVideoFlagsTolerantly() {
        val trueValues = listOf("1", "true", "\"1\"", "\"https://cdn/video.mp4\"")
        val falseValues = listOf("0", "false", "\"0\"", "\"false\"", "\"\"")
        for (raw in trueValues) {
            val story = ApolloJson.decodeFromString(
                Story.serializer(),
                """{"id":"s","author":"u","video":$raw}""",
            )
            assertTrue("video=$raw", story.video)
        }
        for (raw in falseValues) {
            val story = ApolloJson.decodeFromString(
                Story.serializer(),
                """{"id":"s","author":"u","video":$raw}""",
            )
            assertFalse("video=$raw", story.video)
        }
        val missing = ApolloJson.decodeFromString(Story.serializer(), """{"id":"s","author":"u"}""")
        assertFalse(missing.video)
    }

    @Test
    fun skipsMalformedListElementsWithoutLosingState() {
        val json = """
            {
              "friends": [5, {"name":"NoId"}, {"id":"u-1","name":"One","username":"one"}, {"id":"u-2","name":"Two","username":"two"}],
              "stories": [{"id":"bad"}, {"id":"s-1","author":"u-1"}],
              "rooms": [
                {"unread": 1},
                {"id":"r-1","members":["u-1", 42, {"bad":true}, {"id":"u-2","name":"Two","username":"two"}]}
              ],
              "notes": [{"id":"n-bad"}, {"id":"n-1","owner":"u-1","text":"hi","expires":10,"score":0,"vote":0}],
              "notifications": [{"kind":"bad"}, {"id":"n-2","kind":"message"}],
              "events": [{"title":"NoId"}, {"id":"ev-1","title":"Ok"}]
            }
        """.trimIndent()
        val state = ApolloJson.decodeFromString(AppState.serializer(), json)
        assertEquals(listOf("u-1", "u-2"), state.friends.map { it.id })
        assertEquals(listOf("s-1"), state.stories.map { it.id })
        val room = state.rooms.single()
        assertEquals("r-1", room.id)
        assertEquals(listOf("u-1", "u-2"), room.members.map { it.id })
        assertEquals(listOf("n-1"), state.notes.map { it.id })
        assertEquals(listOf("n-2"), state.notifications.map { it.id })
        assertEquals(listOf("ev-1"), state.events.map { it.id })
    }

    @Test
    fun decodesGoingRevisionAndImageVariants() {
        val goingCases = mapOf(
            "3" to Going(count = 3, me = null),
            "true" to Going(count = 1, me = true),
            "false" to Going(count = 0, me = false),
            "\"5\"" to Going(count = 5, me = null),
            "\"true\"" to Going(count = 1, me = true),
            "\"garbage\"" to Going(),
        )
        for ((raw, wanted) in goingCases) {
            val event = ApolloJson.decodeFromString(
                MeetupEvent.serializer(),
                """{"id":"ev","title":"T","going":$raw}""",
            )
            assertEquals("going=$raw", wanted, event.going)
        }

        val profile = ApolloJson.decodeFromString(
            UserProfile.serializer(),
            """{"id":"u","name":"N","username":"n","revision":7}""",
        )
        assertEquals("7", profile.revision)
        val profileStringRev = ApolloJson.decodeFromString(
            UserProfile.serializer(),
            """{"id":"u","name":"N","username":"n","revision":"rev-2"}""",
        )
        assertEquals("rev-2", profileStringRev.revision)

        val event = ApolloJson.decodeFromString(
            MeetupEvent.serializer(),
            """{"id":"ev","title":"T","revision":"8","coverRevision":9.5,"image":1,"invitees":["u-1",{"id":"u-2","name":"T","username":"t"}]}""",
        )
        assertEquals(8L, event.revision)
        assertEquals(9L, event.coverRevision)
        assertEquals("1", event.image)
        assertEquals(2, event.invitees.size)
        assertNotNull(event.invitees[1].profile)

        val story = ApolloJson.decodeFromString(
            Story.serializer(),
            """{"id":"s","author":"u","image":true}""",
        )
        assertEquals("true", story.image)
        val room = ApolloJson.decodeFromString(
            Room.serializer(),
            """{"id":"r","revision":"4","clearedThrough":12}""",
        )
        assertEquals(4L, room.revision)
        assertEquals(12L, room.clearedThrough)
    }
}
