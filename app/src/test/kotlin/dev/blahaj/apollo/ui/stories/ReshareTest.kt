package dev.blahaj.apollo.ui.stories

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.FakeNavigator
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import dev.blahaj.apollo.ui.nav.Route
import org.junit.Assert.assertEquals
import org.junit.Test

class ReshareTest : ScreenshotTest() {
    /** Not a friend: only the reshare tells who this is. */
    private val ann = UserProfile("user-ann", "Ann Lee", "ann")
    private val original = Story(id = "orig", author = ann.id, authorProfile = ann, text = "First snow of the year")
    private val reshare = Story(
        id = "shared",
        author = "user-mina",
        text = original.text,
        created = ApolloTime(FIXED_NOW - 600),
        resharedFrom = ann,
        original = original,
    )

    private fun open(story: Story, source: String): FakeNavigator {
        val navigator = FakeNavigator()
        StoryViewerSource.put(source, listOf(story))
        val repo = demoRepo()
        compose.mainClock.autoAdvance = false
        compose.setContent { UiEnv(repo = repo, navigator = navigator) { StoryViewerScreen(story.author, story.id, source) } }
        compose.mainClock.advanceTimeBy(600)
        return navigator
    }

    @Test
    fun aReshareLeadsToTheOriginal() {
        val navigator = open(reshare, "card-shared")
        compose.onRoot().captureRoboImage("../.crew/shots/story_reshare.png")
        compose.onNodeWithText("View @ann's story").performClick()
        compose.mainClock.advanceTimeBy(100)
        val route = navigator.routes.single() as Route.StoryViewer
        assertEquals("user-ann" to "orig", route.authorId to route.storyId)
        assertEquals(listOf(original), StoryViewerSource.get(route.source))
    }

    @Test
    fun theOriginalShowsItsOwnAuthor() {
        open(original, "original-orig")
        compose.onRoot().captureRoboImage("../.crew/shots/story_original.png")
        compose.onNodeWithText("Ann Lee").assertExists()
        compose.onNodeWithText("@ann").assertExists()
        compose.onNodeWithText("View @ann's story").assertDoesNotExist()
    }
}
