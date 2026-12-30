package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.GroupAccess
import dev.blahaj.apollo.client.GroupDetails
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.StoryCard
import dev.blahaj.apollo.client.StorySend
import dev.blahaj.apollo.client.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupsAndSharingTest {
    private val me = UserProfile("user-me", "Me", "me")
    private val mina = UserProfile("user-mina", "Mina", "mina")
    private val theo = UserProfile("user-theo", "Theo", "theo")

    private fun group(id: String, name: String? = null, revision: Long = 4, picture: String? = null) = Room(
        id = id,
        members = listOf(PersonRef(mina.id, mina), PersonRef(theo.id, theo)),
        canSend = true,
        group = GroupDetails(me.id, name, revision, picture, false),
    )

    private fun serverWith(state: () -> AppState, reply: (FakeServer.Recorded) -> String): FakeServer = FakeServer().also { server ->
        server.handler = { rec ->
            when (rec.path) {
                "/me" -> server.ok(rec, profileJson(me))
                "/state" -> server.ok(rec, stateJson(state()))
                else -> server.ok(rec, reply(rec))
            }
        }
    }

    @Test
    fun joiningFindsTheChatEvenWhenTheServerDoesNotNameIt() = runTest {
        var state = AppState(rooms = listOf(group("r1")))
        val server = serverWith({ state }) { "{}" }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)
        repo.refresh()
        assertNull(repo.joinGroup(CODE).getOrThrow())
        state = AppState(rooms = listOf(group("r1"), group("r2")))
        assertEquals("r2", repo.joinGroup(CODE).getOrThrow())
    }

    @Test
    fun changesCarryTheGroupsRevisionAndLinksAreMadeWhenMissing() = runTest {
        val server = serverWith({ AppState(rooms = listOf(group("r1", picture = "7"))) }) { rec ->
            if (rec.path.endsWith("/invite")) """{"code":"$CODE"}""" else "{}"
        }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false)
        repo.refresh()
        repo.setGroupAccess("r1", GroupAccess.Open).getOrThrow()
        assertEquals("""{"mode":"open","revision":4}""", server.records.last { it.path == "/rooms/r1/access" }.body)
        repo.setGroupDetails("r1", name = "").getOrThrow()
        assertEquals("""{"revision":4,"name":""}""", server.records.last { it.path == "/rooms/r1/details" }.body)
        assertEquals("friends://group/$CODE", repo.groupInviteLink("r1").getOrThrow())
        assertTrue(repo.groupPhotoModel(repo.state.value!!.rooms.single()).toString().endsWith("/rooms/r1/photo?v=7"))
        repo.leaveGroup("r1").getOrThrow()
        assertEquals("{}", server.records.last { it.path == "/rooms/r1/leave" }.body)
    }

    @Test
    fun anAnsweredInvitationShowsItOnlyOnItsOwnCard() {
        fun card(id: String, sender: String, kind: String = "tag") = Message(
            seq = 1, sender = sender, created = ApolloTime(1), storyCard = StoryCard(kind, id, "pending"),
        )
        val rooms = listOf(
            group("r").copy(messages = listOf(card("S1", mina.id), card("s1", me.id), card("s2", mina.id), card("s1", mina.id, "share"))),
        )
        fun statuses(shown: Boolean) = rooms.withInvitationAnswer("s1", me.id, shown).single().messages.map { it.storyCard?.status }
        assertEquals(listOf(CARD_LISTED, "pending", "pending", "pending"), statuses(true))
        assertEquals(CARD_HIDDEN, statuses(false).first())
    }

    @Test
    fun previewsAndSizesReadRight() {
        val invited = Message(
            seq = 1, sender = me.id, created = ApolloTime(1), text = "Invited you to collaborate on a story", storyCard = StoryCard("tag", "s"),
        )
        val room = group("r").copy(messages = listOf(invited))
        assertEquals("You invited them to collaborate", roomPreview(room, me))
        assertEquals("Invited you to collaborate on a story", roomPreview(room, mina))
        assertEquals(3, groupSize(room, me.id))
        assertEquals(2, groupSize(room.copy(pastGroup = true), me.id))
    }

    @Test
    fun groupLinksThatOpenTheApp() {
        assertEquals(CODE, groupLinkCode("friends://group/${CODE.uppercase()}"))
        for (other in listOf(null, CODE, "https://apollo.example/#$CODE", "friends://profile/$CODE", "friends://group/nope")) {
            assertNull(groupLinkCode(other))
        }
        assertNull(profileLinkUserId("friends://group/$CODE"))
    }

    private fun demo() = DemoApolloRepository(CoroutineScope(Dispatchers.Unconfined), clock = { 1_800_000_000L })

    @Test
    fun demoGroupsCanBeChanged() = runTest {
        val repo = demo()
        fun group() = repo.state.value!!.rooms.first { it.id == "room-group-weekend" }
        assertTrue(repo.groupInviteLink(group().id).isFailure)
        assertTrue(repo.addToGroup(group().id, "user-ines").isFailure)
        repo.setGroupAccess(group().id, GroupAccess.Open).getOrThrow()
        val link = repo.groupInviteLink(group().id).getOrThrow()
        assertTrue(repo.previewGroup(link).getOrThrow().member)
        repo.setGroupAccess(group().id, GroupAccess.ReplaceLink).getOrThrow()
        assertTrue(link != repo.groupInviteLink(group().id).getOrThrow())
        repo.addToGroup(group().id, "user-ines").getOrThrow()
        assertTrue(group().members.any { it.id == "user-ines" })
        repo.setGroupDetails(group().id, name = "").getOrThrow()
        assertNull(group().group?.name)
        repo.leaveGroup(group().id).getOrThrow()
        assertFalse(repo.state.value!!.rooms.any { it.id == "room-group-weekend" })
        val joined = repo.joinGroup(CODE).getOrThrow()
        assertTrue(repo.state.value!!.rooms.any { it.id == joined })
    }

    @Test
    fun demoStoriesAreSentAndTakenBack() = runTest {
        val repo = demo()
        val sent = repo.sendStory("story-me-1", StorySend.Invite, listOf("user-mina")).getOrThrow()
        assertEquals(9, sent.remaining)
        val card = repo.state.value!!.rooms.first { it.id == "room-mina" }.messages.last().storyCard!!
        assertTrue(card.isInvitation)
        assertEquals("story-me-1", card.id)
        repo.revokeStoryInvite("story-me-1", "user-mina").getOrThrow()
        assertEquals(emptyList<String>(), repo.getStoryRecipients("story-me-1", StorySend.Invite).getOrThrow().sent)
        repo.showStoryOnProfile("story-jonas-1", true).getOrThrow()
        assertTrue(repo.state.value!!.stories.first { it.id == "story-jonas-1" }.collaborators.any { it.id == "user-me" })
    }

    private companion object {
        const val CODE = "0b9f3c1e-1111-4222-8333-444455556666"
    }
}
