package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.CreateStoryOptions
import dev.blahaj.apollo.client.StoryPollInput
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoApolloRepositoryTest {
    private val now = 1_800_000_000L

    private fun repo() = DemoApolloRepository(scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), clock = { now })

    @Test
    fun seedHasRequiredRichData() = runTest {
        val repo = repo()
        val state = repo.state.value!!
        assertEquals("Avery Quinn", repo.me.value?.name)
        assertEquals(8, state.friends.size)
        assertEquals(10, state.rooms.size)
        assertEquals(1, state.rooms.count { it.group != null })
        assertEquals(4, state.incoming.size)
        assertEquals(10, state.notifications.size)
        assertEquals(3, state.unseenNotifications)
        assertEquals(6, state.notes.size)
        assertEquals(8, state.events.size)
        assertEquals(7, state.stories.size)
        assertEquals(2, state.stories.count { it.poll != null })
        assertEquals(1, state.stories.count { it.songLink != null })
        val ownStory = state.stories.first { it.author == repo.me.value!!.id }
        assertNotNull(ownStory.viewCount)
        assertEquals(3, repo.getStoryViewers(ownStory.id).getOrThrow().size)

        val events = state.events
        assertTrue(events.all { it.date.epochSeconds in (now + 1)..(now + 10 * 86_400L) })
        assertEquals(setOf("public", "friends", "private"), events.mapNotNull { it.visibility }.toSet())
        assertTrue(events.any { it.going.me == true })
        assertTrue(events.any { it.going.me == false })

        val discover = repo.discoverUsers().getOrThrow()
        assertEquals(6, discover.people.size)
        assertNull(discover.next)
        assertEquals(1, repo.discoverUsers("tariq").getOrThrow().people.size)
        assertEquals(0, repo.discoverUsers("not-a-person").getOrThrow().people.size)

        assertTrue(state.rooms.any { room -> room.unread })
        assertTrue(state.rooms.any { room -> room.messages.any { it.reactions.isNotEmpty() } })
        assertTrue(state.rooms.any { room -> room.messages.any { it.reply != null } })
        assertTrue(state.rooms.any { room -> room.messages.any { it.unsent == true } })

        repo.refresh()
        assertEquals(SyncStatus.Idle, repo.sync.value)
    }

    @Test
    fun sendMessageAddsOneMessageAndNoFakeReply() = runTest {
        val repo = repo()
        val roomBefore = repo.state.value!!.rooms.first { it.id == "room-mina" }
        val countBefore = roomBefore.messages.size
        val seq = repo.sendMessage("room-mina", text = "See you there").getOrThrow()
        assertNotNull(seq)
        val roomAfter = repo.state.value!!.rooms.first { it.id == "room-mina" }
        assertEquals(countBefore + 1, roomAfter.messages.size)
        val sent = roomAfter.messages.last()
        assertEquals("See you there", sent.text)
        assertEquals(repo.me.value!!.id, sent.sender)
        assertEquals(seq, sent.seq)

        assertTrue(repo.sendMessage("room-mina", text = null).isFailure)
        assertTrue(repo.sendMessage("missing-room", text = "hi").isFailure)
        assertTrue(repo.pendingMessages.value.isEmpty())
        assertTrue(repo.retryPending("room-mina", "id").isFailure)
        repo.discardPending("room-mina", "id")
    }

    @Test
    fun reactUnsendHistoryAndPending() = runTest {
        val repo = repo()
        val minaRoom = repo.state.value!!.rooms.first { it.id == "room-mina" }
        val reactionMessage = minaRoom.messages.last()
        val cleared = repo.reactMessage(reactionMessage.seq, "").getOrThrow()
        assertEquals(listOf("❤️"), cleared.map { it.emoji })
        assertFalse(cleared.any { it.mine })
        val added = repo.reactMessage(reactionMessage.seq, "👍").getOrThrow()
        assertTrue(added.any { it.emoji == "👍" && it.mine && it.count == 1 })
        assertTrue(repo.reactMessage(999_999, "👍").isFailure)

        val sentSeq = repo.sendMessage("room-mina", text = "to unsend").getOrThrow()!!
        repo.unsendMessage(sentSeq).getOrThrow()
        val unsent = repo.state.value!!.rooms.first { it.id == "room-mina" }.messages.first { it.seq == sentSeq }
        assertEquals(true, unsent.unsent)
        assertNull(unsent.text)
        val otherMessage = minaRoom.messages.first { it.sender != repo.me.value!!.id }
        assertTrue(repo.unsendMessage(otherMessage.seq).isFailure)

        val history = repo.getRoomHistory("room-mina", before = minaRoom.messages[2].seq).getOrThrow()
        assertEquals(2, history.messages.size)
        assertTrue(history.messages.all { it.seq < minaRoom.messages[2].seq })
        assertTrue(repo.pendingMessages.value.isEmpty())
    }

    @Test
    fun noteMutations() = runTest {
        val repo = repo()
        assertTrue(repo.setNote("another").isFailure) // own note exists
        repo.deleteNote("note-me").getOrThrow()
        val note = repo.setNote("Fresh thought").getOrThrow()
        assertEquals(repo.me.value!!.id, note.owner)
        assertEquals(now + 24 * 3600, note.expires)
        assertTrue(repo.setNote("duplicate").isFailure)
        assertTrue(repo.setNote("").isFailure)
        assertTrue(repo.deleteNote("note-me").isFailure)

        val voted = repo.voteNote("note-mina", 1).getOrThrow()
        assertEquals(6, voted.score)
        assertEquals(1, voted.vote)
        val down = repo.voteNote("note-mina", -1).getOrThrow()
        assertEquals(4, down.score)
        assertEquals(-1, down.vote)
        val cleared = repo.voteNote("note-mina", 0).getOrThrow()
        assertEquals(5, cleared.score)
        assertEquals(0, cleared.vote)
        assertTrue(repo.voteNote(note.id, 1).isFailure)
        repo.deleteNote(note.id).getOrThrow()
    }

    @Test
    fun storyMutationsAndPolls() = runTest {
        val repo = repo()
        val sukiPoll = "story-suki-poll"
        assertNull(repo.getPollResults(sukiPoll).getOrThrow().counts)
        val voted = repo.votePoll(sukiPoll, 0).getOrThrow()
        assertEquals(0, voted.choice)
        assertEquals(listOf(5, 2, 1), voted.counts)
        val results = repo.getPollResults(sukiPoll).getOrThrow()
        assertEquals(listOf(5, 2, 1), results.counts)
        assertEquals(0, results.choice)
        assertTrue(repo.votePoll(sukiPoll, 9).isFailure)
        assertTrue(repo.votePoll("story-me-1", 0).isFailure) // own poll/no poll
        assertTrue(repo.votePoll("missing", 0).isFailure)

        val created = repo.createStory(
            CreateStoryOptions(
                text = "Vote for lunch",
                poll = StoryPollInput("Lunch?", listOf("Soup", "Salad")),
            ),
        ).getOrThrow()
        val ownStory = repo.state.value!!.stories.first { it.id == created.id }
        assertEquals(true, ownStory.poll?.choice == null)
        assertEquals(0.5, ownStory.poll?.x ?: 0.0, 0.0001)
        assertEquals(listOf(0, 0), repo.getPollResults(created.id).getOrThrow().counts)
        assertEquals(false, repo.getPollResults(created.id).getOrThrow().closed)
        assertTrue(repo.votePoll(created.id, 0).isFailure)

        assertTrue(repo.createStory(CreateStoryOptions(text = "hi", songLink = "https://example.com/nope")).isFailure)
        val song = repo.createStory(CreateStoryOptions(text = "song", songLink = "https://music.apple.com/us/song/example/1468058171"))
        assertEquals("apple:us:1468058171", repo.state.value!!.stories.first { it.id == song.getOrThrow().id }.songLink)
        assertTrue(repo.createStory(CreateStoryOptions(text = "bad", poll = StoryPollInput("Q", listOf("one")))).isFailure)

        repo.setStoryAudience(created.id, false).getOrThrow()
        assertEquals(false, repo.state.value!!.stories.first { it.id == created.id }.public)
        assertTrue(repo.setStoryAudience("story-mina-1", false).isFailure)

        repo.setStoryPinned("story-me-1", false).getOrThrow()
        assertTrue(repo.getProfile(repo.me.value!!.id).getOrThrow().pins.isEmpty())
        repo.setStoryPinned("story-me-1", true).getOrThrow()
        assertEquals(listOf("story-me-1"), repo.getProfile(repo.me.value!!.id).getOrThrow().pins.map { it.id })
        assertTrue(repo.setStoryPinned("story-mina-1", true).isFailure)

        assertTrue(repo.getStoryMedia("story-me-1").isFailure)
        repo.deleteStory(created.id).getOrThrow()
        assertTrue(repo.state.value!!.stories.none { it.id == created.id })
        assertTrue(repo.deleteStory("story-mina-1").isFailure)
        assertTrue(repo.getStoryViewers("missing").isFailure)
        assertTrue(repo.getPollResults("missing").isFailure)
    }

    @Test
    fun profileFriendsAndRooms() = runTest {
        val repo = repo()
        val me = repo.me.value!!
        val updated = repo.setProfile(name = "Avery Quinn", username = "avery.quinn", birthday = "2000-01-01").getOrThrow()
        assertEquals("avery.quinn", updated.username)
        assertEquals(27, updated.age ?: -1)
        assertTrue(repo.setProfile(username = "x").isFailure)
        assertTrue(repo.setProfile(birthday = "2015-01-01").isFailure)
        assertTrue(repo.setProfile(birthday = "not-a-date").isFailure)

        val mentions = repo.setBio("Thanks @minao and @theol, cc @nobody").getOrThrow()
        assertEquals(setOf("user-mina", "user-theo"), mentions.map { it.id }.toSet())
        val selfProfile = repo.getProfile(me.id).getOrThrow()
        assertEquals("Thanks @minao and @theol, cc @nobody", selfProfile.bio)
        assertEquals(8, selfProfile.friendCount)
        assertNotNull(selfProfile.profilePrivacy)

        val minaProfile = repo.getProfile("user-mina").getOrThrow()
        assertNotNull(minaProfile.bio)
        assertEquals(null, minaProfile.profilePrivacy)
        assertTrue(repo.getProfile("user-missing").isFailure)
        assertEquals("user-mina", repo.findUser("@minao").getOrThrow().id)
        assertTrue(repo.findUser("").isFailure)
        assertTrue(repo.findUser("nobody").isFailure)

        repo.acceptFriend("user-zara").getOrThrow()
        assertEquals(9, repo.state.value!!.friends.size)
        assertEquals(3, repo.state.value!!.incoming.size)
        repo.declineFriend("user-lukas").getOrThrow()
        assertEquals(2, repo.state.value!!.incoming.size)
        assertTrue(repo.declineFriend("user-lukas").isFailure)
        repo.addFriend("user-tariq").getOrThrow()
        assertTrue(repo.state.value!!.outgoing.any { it.id == "user-tariq" })
        repo.cancelFriend("user-tariq").getOrThrow()
        assertTrue(repo.state.value!!.outgoing.none { it.id == "user-tariq" })
        repo.cancelFriend("user-mina").getOrThrow()
        assertTrue(repo.state.value!!.friends.none { it.id == "user-mina" })
        assertTrue(repo.cancelFriend("user-mina").isFailure)

        assertEquals("room-mina", repo.createRoom(listOf("user-mina")).getOrThrow())
        val newRoom = repo.createRoom(listOf("user-theo", "user-suki")).getOrThrow()
        val groupRoom = repo.state.value!!.rooms.first { it.id == newRoom }
        assertNotNull(groupRoom.group)
        assertTrue(groupRoom.messages.isEmpty())
        assertEquals(11, repo.state.value!!.rooms.size)
        assertTrue(repo.createRoom(emptyList()).isFailure)
    }

    @Test
    fun eventMutations() = runTest {
        val repo = repo()
        val future = now + 2 * 86_400L
        val id = repo.createEvent(
            CreateEventOptions(
                title = "Garden lunch",
                location = "Community garden",
                date = future,
                visibility = "public",
                invitees = listOf("user-mina"),
            ),
        ).getOrThrow()
        val created = repo.state.value!!.events.first { it.id == id }
        assertEquals(future, created.date.epochSeconds)
        assertEquals(1, created.going.count)
        assertEquals(true, created.going.me)
        assertEquals(listOf("user-mina"), created.invitees.map { it.id })

        repo.rsvpEvent(id, false).getOrThrow()
        assertEquals(0, repo.state.value!!.events.first { it.id == id }.going.count)
        assertEquals(false, repo.state.value!!.events.first { it.id == id }.going.me)
        repo.rsvpEvent(id, true, invitees = listOf("user-theo")).getOrThrow()
        assertEquals(1, repo.state.value!!.events.first { it.id == id }.going.count)
        assertEquals(listOf(repo.me.value!!.id), repo.state.value!!.events.first { it.id == id }.attendees.map { it.id })
        assertEquals(listOf("user-mina", "user-theo"), repo.state.value!!.events.first { it.id == id }.invitees.map { it.id })

        assertTrue(repo.createEvent(CreateEventOptions("Past", "Here", now - 100)).isFailure)
        assertTrue(repo.createEvent(CreateEventOptions("", "Here", future)).isFailure)
        assertTrue(repo.rsvpEvent("missing", true).isFailure)

        assertTrue(repo.cancelEvent("event-1").isFailure) // hosted by Mina
        repo.cancelEvent("event-6").getOrThrow() // hosted by me
        assertTrue(repo.state.value!!.events.none { it.id == "event-6" })
        assertTrue(repo.cancelEvent("event-6").isFailure)
    }

    @Test
    fun notificationsAndImages() = runTest {
        val repo = repo()
        val all = repo.listNotifications().getOrThrow()
        assertEquals(10, all.items.size)
        assertFalse(all.more)
        val page = repo.listNotifications(skip = kotlinx.serialization.json.JsonPrimitive(3)).getOrThrow()
        assertEquals(7, page.items.size)
        val seenFirst = repo.listNotifications(newFirst = true).getOrThrow()
        assertFalse(seenFirst.items.first().seen)
        val before = repo.listNotifications(before = (now - 1_000).toString()).getOrThrow()
        assertTrue(before.items.all { it.created.epochSeconds < now - 1_000 })
    }
}
