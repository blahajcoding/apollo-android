package dev.blahaj.apollo.ui.chat

import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.ProfileDetailResponse
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryCard
import dev.blahaj.apollo.client.StoryRecipients
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.CARD_HIDDEN
import dev.blahaj.apollo.data.CARD_LISTED
import dev.blahaj.apollo.ui.foundation.FakeApolloRepository
import dev.blahaj.apollo.ui.foundation.FakeData
import dev.blahaj.apollo.ui.stories.peopleNames
import dev.blahaj.apollo.ui.stories.storyPeople
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryCardsTest {
    private val invite = StoryCard("tag", "s1", "pending", "friends", expires = 100)

    @Test
    fun cardsSayWhatTheyAre() {
        fun text(card: StoryCard, mine: Boolean) = storyCardText(card, mine).let { it.title to it.subtitle }
        assertEquals("You invited them to collaborate" to "Invitation sent", text(invite.copy(status = "sent"), true))
        assertEquals("Invited you to collaborate" to "Friends only", text(invite, false))
        assertEquals("Invited you to collaborate" to "On your profile", text(invite.copy(status = CARD_LISTED), false))
        assertEquals("You shared a story" to "Public", text(StoryCard("share", "s1", "sent", "public"), true))
        assertEquals("Shared a story" to null, text(StoryCard("share", "s1"), false))
        assertEquals("You replied to their story" to null, text(StoryCard("reply", "s1", audience = "public"), true))
        assertEquals("Replied to your story" to null, text(StoryCard("reply", "s1"), false))
        assertEquals("Story unavailable" to "Story reply", text(StoryCard("reply"), true))
        assertEquals("Story unavailable" to "Collaboration invitation", text(StoryCard("tag"), false))
    }

    @Test
    fun wordsSentWithAStoryAreKept() {
        assertEquals("Hello", storyCardNote(" Hello "))
        assertNull(storyCardNote("Shared a story"))
        assertNull(storyCardNote("Invited you to collaborate on a story"))
        assertNull(storyCardNote(" "))
        assertNull(storyCardNote(null))
    }

    @Test
    fun onlyTheInvitedPersonGetsAnOfferWhileTheStoryIsUp() {
        assertEquals(true, invitationOffer(invite, mine = false, now = 50))
        assertEquals(true, invitationOffer(invite.copy(status = CARD_HIDDEN), mine = false, now = 50))
        assertEquals(false, invitationOffer(invite.copy(status = CARD_LISTED), mine = false, now = 50))
        assertNull(invitationOffer(invite, mine = true, now = 50))
        assertNull(invitationOffer(invite, mine = false, now = 101))
        assertNull(invitationOffer(StoryCard("tag"), mine = false, now = 50))
        assertNull(invitationOffer(invite.copy(kind = "share"), mine = false, now = 50))
    }

    @Test
    fun aCardsStoryIsFoundHereOrOnTheSendersProfile() = runTest {
        val base = FakeApolloRepository()
        val pinned = Story("s-9", FakeData.mina.id)
        val repo = object : ApolloRepository by base {
            override suspend fun getProfile(userId: String) =
                Result.success(ProfileDetailResponse(FakeData.mina, pins = if (userId == FakeData.mina.id) listOf(pinned) else emptyList()))
        }
        assertEquals("s-1", findCardStory(repo, StoryCard("share", "S-1"), "u-theo")?.id)
        assertEquals(pinned, findCardStory(repo, StoryCard("share", "s-9"), FakeData.mina.id))
        assertNull(findCardStory(repo, StoryCard("share", "s-9"), "u-theo"))
        assertNull(findCardStory(repo, StoryCard("share"), FakeData.mina.id))
    }

    @Test
    fun peopleWhoHaveTheStoryComeFirst() {
        val story = Story("s", FakeData.me.id, collaborators = listOf(PersonRef(FakeData.suki.id, FakeData.suki)))
        val people = storyPeople(story, StoryRecipients(listOf("u-theo", "U-MINA", "u-suki", "u-unknown"), listOf("u-suki", "u-gone")), FakeData.state)
        assertEquals(listOf("Someone", "Suki Tan", "Mina Okafor", "Theo Lindqvist"), people.map { it.profile.name })
        assertEquals(listOf(true, true, false, false), people.map { it.sent })
        assertEquals(listOf(false, true, false, false), people.map { it.joined })
        assertEquals("Mina", peopleNames(listOf("Mina")))
        assertEquals("Mina and Theo", peopleNames(listOf("Mina", "Theo")))
        assertEquals("Mina and 2 others", peopleNames(listOf("Mina", "Theo", "Suki")))
    }

    @Test
    fun searchFindsWordsNewestFirst() {
        fun message(seq: Long, text: String?, unsent: Boolean? = null) =
            Message(seq = seq, sender = "a", text = text, created = ApolloTime(seq), unsent = unsent)
        val messages = listOf(message(1, "Tea at five"), message(2, "no"), message(3, "more TEA"), message(4, null), message(5, "tea", true))
        assertEquals(listOf(3L, 1L), searchMessages(messages, " tea "))
        assertEquals(emptyList<Long>(), searchMessages(messages, "  "))
        val found = ChatSearchUi("tea", listOf(3, 1), canLookBack = true)
        assertEquals("1 of 2 so far", found.status)
        assertTrue(found.canGoOlder)
        assertFalse(found.canGoNewer)
        assertFalse(found.copy(position = 1, canLookBack = false).canGoOlder)
        assertEquals("No messages found", ChatSearchUi("x").status)
        assertEquals("Not in the latest messages", ChatSearchUi("x", canLookBack = true).status)
    }

    @Test
    fun addingPeopleTellsWhoIsntIn() {
        assertEquals("Added Mina and Theo.", addedMessage(listOf("Mina", "Theo"), null))
        assertEquals("Added Mina. Theo wasn't added: No.", addedMessage(listOf("Mina"), "Theo" to "No."))
        assertEquals("Theo wasn't added: No.", addedMessage(emptyList(), "Theo" to "No."))
    }
}
