package dev.blahaj.apollo.ui.settings

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.ProfilePrivacy
import dev.blahaj.apollo.data.ApolloRepository
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePrivacyTest : ScreenshotTest() {
    private lateinit var snackbar: W5SnackbarHarness

    private fun open(repo: ApolloRepository) {
        compose.setContent {
            snackbar = rememberW5Snackbar()
            W5Providers(repo, snackbar = snackbar.snackbar) { ProfilePrivacyScreen() }
        }
        compose.waitForIdle()
    }

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))

    @Test
    fun choosingAnAudienceSavesOnlyThatField() {
        val repo = w5Repo()
        open(repo)
        compose.onNodeWithText("Age").performClick()
        compose.onNode(isPopup()).assertExists()
        compose.onNodeWithText("Only me").performClick()
        compose.waitForIdle()
        assertEquals(ProfilePrivacy("nobody", "everyone", "friends", "friends"), repo.state.value?.profilePrivacy)
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText("Only me").assertExists()
    }

    @Test
    fun switchesSave() {
        val repo = w5Repo()
        open(repo)
        scrollTo("Send read receipts")
        compose.onNodeWithText("Send read receipts").assertIsOn().performClick().assertIsOff()
        assertEquals(ChatActivity(typing = true, receipts = false), repo.state.value?.chatActivity)
        scrollTo("Mute blasts")
        compose.onNodeWithText("Mute blasts").assertIsOff().performClick().assertIsOn()
        assertEquals(true, repo.state.value?.blast?.muted)
    }

    @Test
    fun refusedChangeShowsAtOnceThenGoesBack() {
        val answer = CompletableDeferred<Result<ChatActivity>>()
        val base = w5Repo()
        open(object : ApolloRepository by base {
            override suspend fun setChatActivity(typing: Boolean?, receipts: Boolean?) = answer.await()
        })
        scrollTo("Typing indicators")
        compose.onNodeWithText("Typing indicators").performClick().assertIsOff()
        answer.complete(Result.failure(IllegalStateException("Try later.")))
        compose.waitForIdle()
        compose.onNodeWithText("Typing indicators").assertIsOn()
        assertEquals("Couldn't save. Try later.", snackbar.hostState.currentSnackbarData?.visuals?.message)
    }

    @Test
    fun menuLook() {
        open(w5Repo())
        scrollTo("Who can message you")
        compose.onNodeWithText("Who can message you").performClick()
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("../.crew/shots/privacy_menu.png")
    }
}
