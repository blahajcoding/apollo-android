package dev.blahaj.apollo.client

import org.junit.After
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class TolerantTest {
    private val log = java.util.Collections.synchronizedList(mutableListOf<String>())

    @After
    fun stop() {
        ShapeLog.listener = null
    }

    private fun decode(json: String) = decodeTolerant(AppState.serializer(), ApolloJson.parseToJsonElement(json))

    @Test
    fun oneOddFieldCostsOnlyThatField() {
        ShapeLog.listener = { log += it }
        val state = decode(
            """{"unseenNotifications":{"count":3},"role":["admin"],"blocked":null,"lastAttended":"2026-12-20T10:00:00Z",
            "rooms":[{"id":"r-1","unread":{"n":1},"messages":[
              {"seq":1,"sender":"u","created":5,"text":"secret words","reply":{"text":"no seq here"},"snap":"maybe"},
              {"seq":2,"sender":"u","created":6,"text":"second"}]}]}""",
        )
        assertEquals(0, state.unseenNotifications)
        assertNull(state.role)
        val room = state.rooms.single()
        assertEquals(listOf(1L, 2L), room.messages.map { it.seq })
        assertEquals("secret words", room.messages[0].text)
        assertNull(room.messages[0].reply)
        assertTrue(log.toString(), log.any { it.startsWith("AppState.unseenNotifications: got object with [count (whole number)]") })
        assertTrue(log.toString(), log.any { it.startsWith("Message.reply: got object") })
        assertTrue(log.toString(), log.any { it == "Room.unread: got object with [n (whole number)]" })
    }

    @Test
    fun theLogNeverContainsContents() {
        ShapeLog.listener = { log += it }
        decode("""{"role":{"8c1f-user-id":"private one"},"extra":"private two","notes":[{"id":"private three"}],"stories":["private four"]}""")
        assertTrue(log.isNotEmpty())
        assertTrue(log.toString(), log.none { "private" in it || "8c1f" in it })
    }

    @Test
    fun receiptsKeepWhatIsReadable() {
        val messages = decode(
            """{"rooms":[{"id":"r","messages":[
              {"seq":1,"sender":"u","created":5,"receipts":{"a":1,"b":2,"c":{"odd":1}},"needsRead":true},
              {"seq":2,"sender":"u","created":5,"receipts":null},
              {"seq":3,"sender":"u","created":5,"receipts":[]}]}]}""",
        ).rooms.single().messages
        assertEquals(listOf(mapOf("a" to 1, "b" to 2), emptyMap(), emptyMap()), messages.map { it.receipts })
        assertEquals(true, messages[0].needsRead)
    }

    /** The shapes the live server sent on 2026-12-30, which differ from the SDK notes. */
    @Test
    fun liveShapes() {
        ShapeLog.listener = { log += it }
        val person = """{"id":"u1","name":"Ann","username":"ann","revision":3,"verified":true}"""
        val state = decode(
            """{"chatActivity":{"typing":true,"receipts":false},
            "stories":[{"id":"s1","author":$person,"public":1,"viewed":0,"created":5,"collaborators":[$person,"u2"]},{"id":"s2","author":"u3","public":false}],
            "rooms":[{"id":"r1","unread":true},{"id":"r2","unread":0}],
            "events":[{"id":"e1","title":"T","invited":1}],
            "notifications":[{"id":"n1","kind":"k","seen":1,"opened":0}]}""",
        )
        val (first, second) = state.stories
        assertEquals("u1", first.author)
        assertEquals("Ann", first.authorProfile?.name)
        assertEquals(true, first.authorProfile?.verified)
        assertTrue(first.public && !first.viewed)
        assertEquals(listOf("u1", "u2"), first.collaborators.map { it.id })
        assertEquals("u3", second.author)
        assertNull(second.authorProfile)
        assertEquals(listOf(true, false), state.rooms.map { it.unread })
        assertEquals(true, state.events.single().invited)
        assertTrue(state.notifications.single().seen)
        assertEquals(false, state.notifications.single().opened)
        assertEquals(emptyList<String>(), log.filterNot { it.startsWith("Notification type") || it.startsWith("Event:") })
    }

    @Test
    fun imageFlagsAndReshares() {
        val person = """{"id":"u1","name":"Ann","username":"ann"}"""
        val stories = decode(
            """{"stories":[{"id":"text","author":"a","image":0,"video":0,"text":"hi"},{"id":"photo","author":"a","image":1},
            {"id":"shared","author":"a","image":0,"text":"","embed":{"id":"orig","author":$person,"image":1,"video":1,"text":"theirs","expires":9}}]}""",
        ).stories.associateBy { it.id }
        assertNull(stories.getValue("text").image)
        assertEquals("1", stories.getValue("photo").image)
        assertNull(stories.getValue("photo").mediaId)
        val shared = stories.getValue("shared")
        assertEquals("orig", shared.mediaId)
        assertTrue(shared.video)
        assertEquals("theirs", shared.text)
        assertEquals("ann", shared.resharedFrom?.username)
        val original = shared.original!!
        assertEquals(listOf("orig", "u1", "ann", "theirs"), listOf(original.id, original.author, original.authorProfile?.username, original.text))
        assertTrue(original.video)
        assertNull(stories.getValue("photo").original)
    }

    @Test
    fun theCaptionOfAReshareIsKeptApartFromTheOriginalsWords() {
        val person = """{"id":"u1","name":"Ann","username":"ann"}"""
        val stories = decode(
            """{"stories":[{"id":"1","author":"a","image":0,"text":"mine","embed":{"id":"o","author":$person,"text":"theirs"}},
            {"id":"2","author":"a","image":0,"text":"mine","embed":{"id":"o","author":$person,"image":1}},
            {"id":"3","author":"a","image":0,"text":"","embed":{"id":"o","author":$person,"text":"theirs"}},
            {"id":"4","author":"a","text":"plain"}]}""",
        ).stories
        assertEquals(listOf("theirs", null, "theirs", "plain"), stories.map { it.text })
        assertEquals(listOf("mine", "mine", null, null), stories.map { it.caption })
    }

    @Test
    fun aReshareSurvivesAnOriginalWithoutAnAuthor() {
        val story = decode("""{"stories":[{"id":"shared","author":"a","embed":{"id":"orig","text":"theirs"}}]}""").stories.single()
        assertEquals("theirs", story.text)
        assertNull(story.original)
    }

    @Test
    fun theLiveCursorSurvives() {
        val page = decodeTolerant(
            NotificationsHistoryResponse.serializer(),
            ApolloJson.parseToJsonElement("""{"items":[],"more":true,"cursor":{"before":1766000000,"skip":["n1"]}}"""),
        )
        assertEquals("1766000000", page.cursor?.before)
        assertEquals("""["n1"]""", page.cursor?.skip.toString())
    }
}
