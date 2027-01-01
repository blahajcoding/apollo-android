package dev.blahaj.apollo.ui.stories

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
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
        caption = "Same here! Look at my street",
    )

    private val repo = demoRepo()

    private fun open(story: Story, source: String): FakeNavigator {
        val navigator = FakeNavigator()
        StoryViewerSource.put(source, listOf(story))
        compose.mainClock.autoAdvance = false
        compose.setContent { UiEnv(repo = repo, navigator = navigator) { StoryViewerScreen(story.author, story.id, source) } }
        compose.mainClock.advanceTimeBy(600)
        return navigator
    }

    @Test
    fun aReshareLeadsToTheOriginal() {
        val navigator = open(reshare, "card-shared")
        compose.onRoot().captureRoboImage("../.crew/shots/story_reshare.png")
        compose.onNodeWithText("Same here! Look at my street").assertExists()
        compose.onNodeWithText("First snow of the year").assertExists()
        compose.onNodeWithText("View @ann's story").performClick()
        compose.mainClock.advanceTimeBy(100)
        val route = navigator.routes.single() as Route.StoryViewer
        assertEquals("user-ann" to "orig", route.authorId to route.storyId)
        assertEquals(listOf(original), StoryViewerSource.get(route.source))
    }

    @Test
    fun theCaptionShowsOnAPhotoToo() {
        open(reshare.copy(image = "1", text = null, mediaId = "orig"), "card-shared")
        compose.onNodeWithText("Same here! Look at my street").assertExists()
    }

    @Test
    fun theOriginalShowsItsOwnAuthor() {
        open(original, "original-orig")
        compose.onRoot().captureRoboImage("../.crew/shots/story_original.png")
        compose.onNodeWithText("Ann Lee").assertExists()
        compose.onNodeWithText("@ann").assertExists()
        compose.onNodeWithText("View @ann's story").assertDoesNotExist()
    }

    /** Frame by frame, as menus and sheets are laid out again on their way. */
    private fun settle() = repeat(60) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private fun openMenu() {
        compose.onNodeWithContentDescription("More options").performClick()
        settle()
    }

    @Test
    fun someonesStoryGoesOnMineOnce() {
        val theirs = repo.state.value!!.stories.first { it.author != repo.me.value!!.id && it.public }
        open(theirs, "card-${theirs.id}")
        repeat(2) {
            openMenu()
            if (it == 0) captureScreenRoboImage("../.crew/shots/story_reshare_menu.png")
            compose.onNodeWithText("Add to your story").performClick()
            settle()
            if (it == 0) {
                compose.onNodeWithText("Anyone can see it.", substring = true).assertExists()
                captureScreenRoboImage("../.crew/shots/story_reshare_sheet.png")
            }
            compose.onNode(hasSetTextAction()).performTextInput("Wish I was there")
            settle()
            compose.onNodeWithText("Add").performClick()
            settle()
        }
        val mine = repo.state.value!!.stories.single { it.original?.id == theirs.id }
        assertEquals(repo.me.value!!.id, mine.author)
        assertEquals(true, mine.public)
        assertEquals("Wish I was there" to theirs.text, mine.caption to mine.text)
    }

    @Test
    fun aReshareItselfCantBeAdded() {
        open(reshare, "card-shared")
        openMenu()
        compose.onNodeWithText("Share story").assertExists()
        compose.onNodeWithText("Add to your story").assertDoesNotExist()
    }
}
