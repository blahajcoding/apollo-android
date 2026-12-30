package dev.blahaj.apollo.ui.chat

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.GroupPreview
import dev.blahaj.apollo.client.StorySend
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.FakeNavigator
import dev.blahaj.apollo.ui.home.HomeScreen
import dev.blahaj.apollo.ui.home.SheetShotFrame
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.stories.StoryPeopleContent
import dev.blahaj.apollo.ui.stories.StoryPeopleUi
import dev.blahaj.apollo.ui.stories.StoryPerson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.swipeDown
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GROUP = "room-group-weekend"

class GroupsUiTest : ScreenshotTest() {
    private fun waitFor(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun chatShot(name: String, roomId: String, ui: ChatUiState = ChatUiState(), dark: Boolean = true) = shot(name) {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == roomId }
        UiEnv(repo = repo, dark = dark) {
            ChatContent(room, repo.me.value!!, state.friends, room.messages, emptyList(), now = FIXED_NOW, ui = ui)
        }
    }

    @Test
    fun cardsSent() = chatShot("chat_story_cards", "room-priya")

    @Test
    fun cardsSentLight() = chatShot("chat_story_cards_light", "room-priya", dark = false)

    @Test
    fun cardInvitation() = chatShot("chat_story_invitation", "room-jonas")

    @Test
    fun groupChat() = chatShot("chat_group_header", GROUP)

    @Test
    fun search() = chatShot(
        "chat_search",
        GROUP,
        ChatUiState(search = ChatSearchUi("hike", listOf(1), canLookBack = true)),
    )

    @Test
    fun detailsForCreator() = shot("group_details_creator") {
        val repo = demoRepo()
        val state = repo.state.value!!
        UiEnv(repo = repo) { GroupDetailsContent(state.rooms.first { it.id == GROUP }, repo.me.value!!, state.friends, isPublic = true) }
    }

    @Test
    fun detailsForMember() = shot("group_details_member") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == GROUP }
        UiEnv(repo = repo, dark = false) {
            GroupDetailsContent(room.copy(group = room.group?.copy(creator = "user-mina", name = null)), repo.me.value!!, state.friends)
        }
    }

    @Test
    fun editGroup() = shot("group_edit") {
        val repo = demoRepo()
        val state = repo.state.value!!
        UiEnv(repo = repo) {
            EditGroupContent(state.rooms.first { it.id == GROUP }, repo.me.value!!, state.friends, name = "", changed = true)
        }
    }

    @Test
    fun peopleToInvite() = shot("story_collaborators") {
        val repo = demoRepo()
        val friends = repo.state.value!!.friends
        UiEnv(repo = repo) {
            SheetShotFrame(title = "Collaborators") {
                StoryPeopleContent(
                    StoryPeopleUi(
                        StorySend.Invite,
                        repo.state.value!!.stories.first(),
                        listOf(StoryPerson(friends[0], sent = true, joined = true), StoryPerson(friends[1], sent = true)) +
                            friends.drop(2).take(4).map { StoryPerson(it) },
                        remaining = 8,
                    ),
                    selected = listOf(friends[2].id),
                )
            }
        }
    }

    @Test
    fun joinPreview() = shot("group_join") {
        UiEnv(repo = demoRepo()) {
            SheetShotFrame(title = "Join a group") { JoinGroupPreview(GroupPreview("Sunday Runners", 3)) }
        }
    }

    @Test
    fun tappingACardOpensItsStoryAndTheInvitationCanBeAnswered() {
        // The screen goes by the real time, and the story has to be up.
        val repo = DemoApolloRepository(CoroutineScope(Dispatchers.Unconfined))
        val nav = FakeNavigator()
        compose.setContent { UiEnv(repo = repo, navigator = nav) { ChatScreen("room-jonas") } }
        waitFor("Invited you to collaborate")
        compose.onNodeWithText("Invited you to collaborate").performClick()
        compose.waitForIdle()
        assertEquals(Route.StoryViewer("user-jonas", "story-jonas-1", "card-story-jonas-1"), nav.routes.single())
        compose.onNodeWithText("Show on my profile").performClick()
        waitFor("Remove from profile")
        assertTrue(repo.state.value!!.stories.first { it.id == "story-jonas-1" }.collaborators.any { it.id == "user-me" })
        compose.onNodeWithText("Remove from profile").performClick()
        waitFor("Show on my profile")
    }

    @Test
    fun groupChatsLeadToDetailsSearchAndLeaving() {
        val repo = demoRepo()
        val nav = FakeNavigator()
        compose.setContent { UiEnv(repo = repo, navigator = nav) { ChatScreen(GROUP) } }
        waitFor("5 people")
        compose.onNodeWithText("5 people").performClick()
        assertEquals(Route.GroupDetails(GROUP), nav.routes.single())
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Search messages").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("snacks")
        waitFor("1 of 1")
        compose.onNodeWithContentDescription("Older match").assertIsNotEnabled()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Leave group").performClick()
        compose.onNodeWithText("Leave").performClick()
        compose.waitUntil(5_000) { nav.backs > 0 }
        assertTrue(repo.state.value!!.rooms.none { it.id == GROUP })
    }

    @Test
    fun theChatFollowsNewMessagesUnlessYouScrolledUp() {
        val repo = demoRepo()
        fun arrive(text: String) = runBlocking { repo.sendMessage(GROUP, text = text) }
        repeat(20) { arrive("Earlier $it") }
        compose.setContent { UiEnv(repo = repo, navigator = FakeNavigator()) { ChatScreen(GROUP) } }
        waitFor("Earlier 19")
        arrive("Just in")
        compose.waitForIdle()
        compose.onNodeWithText("Just in").assertIsDisplayed()
        compose.onNodeWithText("New messages").assertDoesNotExist()

        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        compose.waitForIdle()
        arrive("While reading")
        compose.waitForIdle()
        compose.onNodeWithText("While reading").assertDoesNotExist()
        compose.onNodeWithText("New messages").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("While reading").assertIsDisplayed()
        compose.onNodeWithText("New messages").assertDoesNotExist()
    }

    @Test
    fun aGroupIsMadePublicOnlyAfterAsking() {
        val repo = demoRepo()
        compose.setContent { UiEnv(repo = repo) { GroupDetailsScreen(GROUP) } }
        fun isPublic() = repo.state.value!!.rooms.first { it.id == GROUP }.group?.isPublic
        compose.onNodeWithText("Add friends").assertDoesNotExist()
        compose.onNodeWithText("Public group").performClick()
        assertEquals(false, isPublic())
        compose.onNodeWithText("Make public").performClick()
        waitFor("Share invite link")
        assertEquals(true, isPublic())
        compose.onNodeWithText("Add friends").performScrollTo().performClick()
        compose.onNodeWithText("Ines", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Add").performClick()
        compose.waitUntil(5_000) { repo.state.value!!.rooms.first { it.id == GROUP }.members.any { it.id == "user-ines" } }
        waitFor("6 people")
    }

    @Test
    fun renamingAGroupSavesOnlyRealChanges() {
        val repo = demoRepo()
        val nav = FakeNavigator()
        compose.setContent { UiEnv(repo = repo, navigator = nav) { EditGroupScreen(GROUP) } }
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("x".repeat(60))
        waitFor("Use 50 characters or fewer.")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { nav.backs == 1 }
        assertNull(repo.state.value!!.rooms.first { it.id == GROUP }.group?.name)
    }

    @Test
    fun joiningAsksForTheLinkAndOpensTheChat() {
        val repo = demoRepo()
        val nav = FakeNavigator()
        compose.setContent { UiEnv(repo = repo, navigator = nav) { JoinGroupSheet(onDismiss = {}) } }
        compose.onNode(hasSetTextAction()).performTextInput("https://apollo.example/group")
        compose.onNodeWithText("Next").performClick()
        waitFor("including the part after #")
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNode(hasSetTextAction()).performTextInput("friends://group/0b9f3c1e-1111-4222-8333-444455556666")
        compose.onNodeWithText("Next").performClick()
        waitFor("Sunday Runners")
        compose.onNodeWithText("Join group").performClick()
        compose.waitUntil(5_000) { nav.routes.isNotEmpty() }
        val room = (nav.routes.single() as Route.Chat).roomId
        assertTrue(repo.state.value!!.rooms.any { it.id == room })
    }

    @Test
    fun holdingYourStorySharesIt() {
        val repo = demoRepo()
        compose.setContent { UiEnv(repo = repo) { HomeScreen() } }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("You, story", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("Unpin").assertExists()
        compose.onNodeWithText("Viewers").assertDoesNotExist()
        compose.onNodeWithText("Share story").performClick()
        waitFor("It arrives as a chat message")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("@minao")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("@minao").performScrollTo().performClick()
        compose.onNodeWithText("Send").performClick()
        compose.waitUntil(5_000) {
            repo.state.value!!.rooms.first { it.id == "room-mina" }.messages.last().storyCard?.id == "story-me-1"
        }
    }

    @Test
    fun holdingAChatOpensItsMenu() {
        compose.setContent { UiEnv(repo = demoRepo()) { HomeScreen() } }
        compose.waitForIdle()
        compose.onAllNodes(hasText("Weekend Crew")).onFirst().performTouchInput { longClick() }
        for (label in listOf("Group details", "Pin", "Notifications", "Clear chat")) compose.onNodeWithText(label).assertExists()
        // It already has new messages, and a group has no one person to block.
        compose.onNodeWithText("Mark as unread").assertDoesNotExist()
        compose.onNodeWithText("Block user").assertDoesNotExist()
    }
}
