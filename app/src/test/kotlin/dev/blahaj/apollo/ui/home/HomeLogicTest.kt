package dev.blahaj.apollo.ui.home

import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.StoryFilter
import dev.blahaj.apollo.data.StorySort
import dev.blahaj.apollo.data.roomPreview
import dev.blahaj.apollo.ui.components.RingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLogicTest {
    private val now = 1_000_000L
    private val me = UserProfile("me", "Avery Quinn", "averyq")
    private val alice = UserProfile("alice", "Alice Brown", "aliceb")
    private val bob = UserProfile("bob", "Bob Carter", "bobc")
    private val cara = UserProfile("cara", "Cara Diaz", "carad")
    private val dan = UserProfile("dan", "Dan Evans", "dane")

    private fun story(
        id: String,
        author: String,
        created: Long,
        viewed: Boolean,
        public: Boolean,
        score: Int = 0,
        views: Int? = null,
    ) = Story(
        id = id,
        author = author,
        created = ApolloTime(created),
        viewed = viewed,
        public = public,
        score = score,
        viewCount = views,
    )

    @Test
    fun aPublicStoryFromSomeoneElseGetsATile() {
        val shared = story("d", dan.id, created = 100, viewed = false, public = true).copy(authorProfile = dan)
        val tiles = homeOtherTiles(listOf(shared), emptyList(), listOf(alice), me.id, StoryFilter.All, StorySort.Recent)
        assertEquals(listOf("dan"), tiles.map { it.key })
        assertEquals("d", tiles.single().openStoryId)
    }

    @Test
    fun storyOrderingAndFilters() {
        val stories = listOf(
            story("a", alice.id, created = 100, viewed = false, public = true, score = 100, views = 10),
            story("b", bob.id, created = 200, viewed = false, public = false, score = 50, views = 0),
            story("c", cara.id, created = 300, viewed = true, public = true, score = 5, views = 2),
        )
        val notes = listOf(
            Note("n-dan", dan.id, "Looking for a band", now + 3600, 0, 0),
            Note("n-alice", alice.id, "Tea at five", now + 7200, 0, 0),
        )
        val friends = listOf(alice, bob, cara, dan)

        val recent = homeStoryTiles(me, stories, notes, friends, StoryFilter.All, StorySort.Recent)
        assertEquals("You", recent.first().label)
        assertTrue(recent.first().isMe)
        assertEquals(listOf("bob", "alice"), recent.drop(1).take(2).map { it.key })
        assertEquals("dan", recent[3].key)
        assertEquals(RingState.None, recent[3].state)
        assertEquals("cara", recent.last().key)
        assertEquals(RingState.Seen, recent.last().state)
        assertEquals("Tea at five", recent.first { it.key == "alice" }.noteText)

        val popular = homeOtherTiles(stories, notes, friends, me.id, StoryFilter.All, StorySort.Popular)
        assertEquals(listOf("alice", "bob"), popular.take(2).map { it.key })

        val friendsOnly = homeOtherTiles(stories, notes, friends, me.id, StoryFilter.FriendsOnly, StorySort.Recent)
        assertEquals(listOf("bob", "dan"), friendsOnly.map { it.key })

        val publicOnly = homeOtherTiles(stories, notes, friends, me.id, StoryFilter.Public, StorySort.Recent)
        assertEquals(listOf("alice", "cara"), publicOnly.map { it.key })
        assertTrue(publicOnly.all { it.story?.public == true })
        assertFalse(publicOnly.any { it.note?.owner == dan.id })
    }

    private fun roomWith(
        id: String,
        other: UserProfile,
        messages: List<Message>,
        unread: Boolean = false,
        typing: List<String> = emptyList(),
    ) = Room(
        id = id,
        members = listOf(PersonRef(other.id, other)),
        unread = unread,
        messages = messages.sortedBy { it.seq },
        canSend = true,
        typing = typing,
    )

    private fun msg(seq: Long, sender: String, minutesAgo: Long, text: String? = null, apply: (Message) -> Message = { it }) =
        apply(
            Message(
                seq = seq,
                sender = sender,
                text = text,
                created = ApolloTime(now - minutesAgo * 60),
            ),
        )

    @Test
    fun roomPreviewStringsUsedInRows() {
        val mineText = roomWith("r1", alice, listOf(msg(1, me.id, 10, "On my way")))
        val theirsText = roomWith("r2", bob, listOf(msg(1, bob.id, 130, "See you there")), unread = true)
        val photo = roomWith("r3", cara, listOf(msg(1, cara.id, 250, apply = { it.copy(image = "x") })))
        val gif = roomWith("r4", dan, listOf(msg(1, dan.id, 300, apply = { it.copy(gifID = "g1") })))
        val voice = roomWith("r5", alice, listOf(msg(1, alice.id, 400, apply = { it.copy(voiceDuration = 8.0) })))
        val blast = roomWith("r6", bob, listOf(msg(1, bob.id, 500, text = "Party", apply = { it.copy(blast = true) })))
        val unsent = roomWith("r7", cara, listOf(msg(1, cara.id, 600, apply = { it.copy(unsent = true) })))
        val empty = roomWith("r8", dan, emptyList())
        val typing = roomWith("r9", alice, listOf(msg(1, alice.id, 700, "hi")), typing = listOf(alice.id))
        val rooms = listOf(mineText, theirsText, photo, gif, voice, blast, unsent, empty, typing)
        val rows = homeChatRows(rooms, listOf(alice, bob, cara, dan), me, now)

        val byRoom = rows.filter { it.room != null }.associateBy { it.room!!.id }
        assertEquals("You: On my way", byRoom["r1"]!!.supporting)
        assertEquals("See you there", byRoom["r2"]!!.supporting)
        assertTrue(byRoom["r2"]!!.unread)
        assertEquals("Photo", byRoom["r3"]!!.supporting)
        assertEquals("GIF", byRoom["r4"]!!.supporting)
        assertEquals("Voice message", byRoom["r5"]!!.supporting)
        assertEquals("Blast to friends · Party", byRoom["r6"]!!.supporting)
        assertEquals("Message unsent", byRoom["r7"]!!.supporting)
        assertEquals("Tap to start chatting", byRoom["r8"]!!.supporting)
        assertEquals("typing...", byRoom["r9"]!!.supporting)
        assertTrue(byRoom["r9"]!!.typing)
        rooms.forEach { room ->
            assertEquals(roomPreview(room, me), byRoom[room.id]!!.supporting)
        }
        assertTrue(rows.all { it.room != null })
        assertTrue(homeRowDescription(byRoom["r2"]!!, now).contains("Bob Carter, unread, See you there, 2 hours ago"))
    }

    @Test
    fun storyTileOpensOldestUnseenStoryOrNewestWhenAllSeen() {
        val olderUnseen = story("u-old", alice.id, created = 100, viewed = false, public = false)
        val newerUnseen = story("u-new", alice.id, created = 200, viewed = false, public = false)
        val newestSeen = story("u-seen", alice.id, created = 300, viewed = true, public = false)
        val allSeenNewest = story("v-new", bob.id, created = 500, viewed = true, public = false)
        val allSeenOlder = story("v-old", bob.id, created = 400, viewed = true, public = false)
        val stories = listOf(newestSeen, newerUnseen, olderUnseen, allSeenNewest, allSeenOlder)
        val friends = listOf(alice, bob)

        assertEquals("u-old", storyIdToOpen(stories, alice.id))
        assertEquals("v-new", storyIdToOpen(stories, bob.id))
        val tiles = homeOtherTiles(stories, emptyList(), friends, me.id, StoryFilter.All, StorySort.Recent)
        assertEquals("u-old", tiles.first { it.key == alice.id }.openStoryId)
        assertEquals("v-new", tiles.first { it.key == bob.id }.openStoryId)
    }

    @Test
    fun friendsWithoutDmAppearAsStartChatRows() {
        val dm = roomWith("r1", alice, listOf(msg(1, alice.id, 10, "Hi")))
        val rows = homeChatRows(listOf(dm), listOf(alice, bob, cara), me, now)
        assertEquals(3, rows.size)
        val start = rows.filter { it.room == null }
        assertEquals(listOf("Bob Carter", "Cara Diaz"), start.map { it.title })
        assertTrue(start.all { it.supporting == "Tap to start chatting" })
        assertTrue(start.all { it.timeLabel == null })
    }

    @Test
    fun pinnedChatsComeFirstAndMarksShow() {
        val old = roomWith("r1", alice, listOf(msg(1, alice.id, 500, "Old"))).copy(pinPriority = 0, mutedUntil = now + 60)
        val new = roomWith("r2", bob, listOf(msg(1, bob.id, 5, "New"))).copy(reminder = "MARK", mutedUntil = now)
        val rows = homeChatRows(listOf(new, old), listOf(alice, bob, cara), me, now)
        assertEquals(listOf("r1", "r2", null), rows.map { it.room?.id })
        assertTrue(rows[0].pinned && rows[0].muted && !rows[0].unread)
        assertTrue(rows[1].unread && !rows[1].pinned && !rows[1].muted)
        assertTrue(homeRowDescription(rows[0], now).contains("pinned, muted"))
        fun labels(row: HomeRow) = chatRowMenu(row).flatten().map { it.second }
        assertEquals(listOf("View profile", "Unpin", "Notifications", "Mark as unread", "Clear chat", "Block user"), labels(rows[0]))
        assertEquals(listOf("View profile", "Pin", "Notifications", "Mark as read", "Clear chat", "Block user"), labels(rows[1]))
        assertEquals(listOf("View profile"), labels(rows[2]))
    }
}
