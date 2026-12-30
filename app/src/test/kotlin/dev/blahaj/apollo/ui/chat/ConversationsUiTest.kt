package dev.blahaj.apollo.ui.chat

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import dev.blahaj.apollo.client.MUTED_FOREVER
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.home.FakeNavigator
import dev.blahaj.apollo.ui.home.SheetShotFrame
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import java.io.IOException
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PRIYA = "room-priya"

class ConversationsUiTest : ScreenshotTest() {
    private fun waitFor(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun ApolloRepository.room(id: String) = state.value!!.rooms.firstOrNull { it.id == id }

    @Test
    fun notificationsSheet() = shot("chat_notifications") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.group != null }.copy(mutedUntil = MUTED_FOREVER)
        UiEnv(repo = repo) {
            SheetShotFrame(title = "Notifications") { NotificationsSheetContent(room, repo.me.value, state.friends, FIXED_NOW) }
        }
    }

    @Test
    fun editingAMessage() = shot("chat_editing") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == PRIYA }
        val messages = room.messages.map { if (it.text == "Where was this?") it.copy(editCount = 1) else it }
        val editing = messages.first { it.text == "Where was this?" }
        UiEnv(repo = repo) {
            ChatContent(
                room, repo.me.value!!, state.friends, messages, emptyList(), now = FIXED_NOW,
                ui = ChatUiState(input = "Where was this taken?", editingSeq = editing.seq),
            )
        }
    }

    @Test
    fun muteTimesReadRight() {
        val room = demoRepo().state.value!!.rooms.first()
        val now = 1_798_600_000L // 2026-12-30 03:06:40 UTC
        fun status(until: Long?) = muteStatus(room.copy(mutedUntil = until), now, ZoneOffset.UTC)
        assertEquals("Notifications on", status(null))
        assertEquals("Notifications on", status(now))
        assertEquals("Muted", status(MUTED_FOREVER))
        assertEquals("Muted until 04:06", status(MuteFor.Hour.until(now)))
        assertEquals("Muted until Thu 31 Dec, 03:06", status(MuteFor.Day.until(now)))
        assertEquals(MUTED_FOREVER, MuteFor.Forever.until(now))
    }

    @Test
    fun onlyMyOwnWordsCanBeEdited() {
        val messages = demoRepo().room(PRIYA)!!.messages
        fun find(text: String): Message = messages.first { it.text == text }
        assertTrue(canEdit(find("Where was this?")))
        assertFalse(canEdit(find("Shared a story")))
        assertFalse(canEdit(find("Where was this?").copy(unsent = true)))
        assertFalse(canEdit(find("Where was this?").copy(text = null)))
    }

    @Test
    fun aMessageIsEditedInTheComposerAndTheDraftComesBack() {
        val repo = demoRepo()
        compose.setContent { UiEnv(repo = repo, navigator = FakeNavigator()) { ChatScreen(PRIYA) } }
        waitFor("Where was this?")
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("half a thought")
        compose.onAllNodesWithText("Where was this?", useUnmergedTree = true).onFirst().performTouchInput { longClick() }
        waitFor("Unsend")
        compose.onNodeWithText("Edit").performScrollTo().performClick()
        compose.onNodeWithText("Editing message").assertIsDisplayed()
        field.performTextReplacement("Where is this?")
        compose.onNodeWithContentDescription("Save").performClick()
        waitFor("half a thought")
        val edited = repo.room(PRIYA)!!.messages.first { it.text == "Where is this?" }
        assertEquals(1L, edited.editCount)
        assertTrue(repo.room(PRIYA)!!.messages.none { it.text == "Where was this?" })
    }

    @Test
    fun backClosesAMessageMenuAndThenAnEdit() {
        var dispatcher: OnBackPressedDispatcher? = null
        compose.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            UiEnv(repo = demoRepo(), navigator = FakeNavigator()) { ChatScreen(PRIYA) }
        }
        fun back() {
            compose.runOnUiThread {
                assertTrue(dispatcher!!.hasEnabledCallbacks())
                dispatcher!!.onBackPressed()
            }
            compose.waitForIdle()
        }
        fun openMenu() {
            compose.onAllNodesWithText("Where was this?", useUnmergedTree = true).onFirst().performTouchInput { longClick() }
            waitFor("Unsend")
        }
        waitFor("Where was this?")
        openMenu()
        back()
        compose.onNodeWithText("Unsend").assertDoesNotExist()
        openMenu()
        compose.onNodeWithText("Edit").performScrollTo().performClick()
        compose.onNodeWithText("Editing message").assertIsDisplayed()
        back()
        compose.onNodeWithText("Editing message").assertDoesNotExist()
        compose.runOnUiThread { assertFalse(dispatcher!!.hasEnabledCallbacks()) }
    }

    private class FailingEdits(private val base: ApolloRepository) : ApolloRepository by base {
        val tries = mutableListOf<Pair<String, String>>()
        override suspend fun editMessage(seq: Long, text: String, clientId: String): Result<Unit> {
            tries += text to clientId
            return Result.failure(IOException("timeout"))
        }
    }

    @Test
    fun aFailedEditKeepsItsTextAndOnlyTheSameWordsAreARetry() {
        val repo = FailingEdits(demoRepo())
        compose.setContent { UiEnv(repo = repo, navigator = FakeNavigator()) { ChatScreen(PRIYA) } }
        waitFor("Where was this?")
        compose.onAllNodesWithText("Where was this?", useUnmergedTree = true).onFirst().performTouchInput { longClick() }
        waitFor("Unsend")
        compose.onNodeWithText("Edit").performScrollTo().performClick()
        val field = compose.onNode(hasSetTextAction())
        fun save(text: String) {
            field.performTextReplacement(text)
            val before = repo.tries.size
            compose.onNodeWithContentDescription("Save").performClick()
            compose.waitUntil(5_000) { repo.tries.size == before + 1 }
            compose.waitForIdle()
            field.assertTextContains(text)
        }
        for (text in listOf("One", "One", "Two")) save(text)
        assertEquals(listOf("One", "One", "Two"), repo.tries.map { it.first })
        assertEquals(repo.tries[0].second, repo.tries[1].second)
        assertNotEquals(repo.tries[1].second, repo.tries[2].second)
    }

    @Test
    fun openingAChatReadsItAndItsMenuClearsAndBlocks() {
        val repo = demoRepo()
        val nav = FakeNavigator()
        kotlinx.coroutines.runBlocking { repo.setChatUnread(PRIYA, true) }
        assertEquals("demo", repo.room(PRIYA)!!.reminder)
        compose.setContent { UiEnv(repo = repo, navigator = nav) { ChatScreen(PRIYA) } }
        compose.waitUntil(5_000) { repo.room(PRIYA)!!.reminder == null }

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Notifications").performClick()
        waitFor("For 8 hours")
        compose.onNodeWithText("Until I turn them back on").performClick()
        compose.waitUntil(5_000) { repo.room(PRIYA)!!.mutedUntil == MUTED_FOREVER }

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Clear chat").performClick()
        assertTrue(repo.room(PRIYA)!!.messages.isNotEmpty())
        compose.onNodeWithText("Clear").performClick()
        waitFor("Say hi to Priya")

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Block").performClick()
        waitFor("Block Priya Nair?")
        compose.onAllNodesWithText("Block").onFirst().performClick()
        compose.waitUntil(5_000) { nav.backs > 0 }
        assertNull(repo.room(PRIYA))
        assertEquals(listOf("Priya Nair"), repo.state.value!!.blocked.map { it.name })
    }
}
