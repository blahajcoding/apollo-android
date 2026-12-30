package dev.blahaj.apollo.ui.stories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.home.FakeNavigator
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.profile.ProfileScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MINA = "user-mina"

class StoryProfileCardTest : ScreenshotTest() {
    private val nav = FakeNavigator()

    private fun open(onTop: Boolean = true) {
        val repo = demoRepo()
        compose.setContent {
            UiEnv(repo = repo, navigator = nav) {
                CompositionLocalProvider(LocalPageOnTop provides onTop) { StoryViewerScreenInternal(authorId = MINA) }
            }
        }
        compose.waitForIdle()
    }

    private fun openCard() {
        compose.onNode(hasText("@minao", substring = true)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Message")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    @Test
    fun theAuthorOpensTheirProfileOverThePausedStory() {
        open()
        openCard()
        compose.mainClock.advanceTimeBy(60_000)
        assertEquals(0, nav.backs)
        assertTrue(nav.routes.isEmpty())
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Message").assertDoesNotExist()
        assertEquals(0, nav.backs)
    }

    @Test
    fun openingAChatFromTheCardClosesIt() {
        open()
        openCard()
        compose.onAllNodesWithText("Message").onFirst().performClick()
        compose.waitUntil(5_000) { nav.routes.isNotEmpty() }
        compose.waitForIdle()
        assertTrue(nav.routes.single() is Route.Chat)
        compose.onNodeWithText("Message").assertDoesNotExist()
        assertEquals(0, nav.backs)
    }

    @Test
    fun aStoryUnderAnotherPageWaits() {
        open(onTop = false)
        compose.mainClock.advanceTimeBy(120_000)
        assertEquals(0, nav.backs)
    }

    @Test
    fun aStoryOnTopRunsOut() {
        open()
        compose.mainClock.advanceTimeBy(120_000)
        assertTrue(nav.backs > 0)
    }

    @Test
    fun profileCard() = shot("story_profile_card") {
        UiEnv(repo = demoRepo()) {
            Box(Modifier.fillMaxSize().background(Color.Black).padding(top = 48.dp)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))) { ProfileScreen(MINA, isCard = true) }
            }
        }
    }
}
