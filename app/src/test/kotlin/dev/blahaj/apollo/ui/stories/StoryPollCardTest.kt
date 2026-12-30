package dev.blahaj.apollo.ui.stories

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryPollCardTest : ScreenshotTest() {
    @Test
    fun votedPollCardIsNotTallerThanUnvotedAndShowsEveryOption() {
        val repo = demoRepo()
        val stories = repo.state.value!!.stories
        val story = stories.first { it.id == "story-suki-poll" }
        val poll = story.poll!!
        val queue = StoryQueue.build(stories, "user-suki", story.id)!!
        val author = repo.state.value!!.friends.first { it.id == "user-suki" }
        var voted by mutableStateOf(false)

        compose.setContent {
            UiEnv(repo = repo) {
                val state = if (voted) {
                    PollUi(
                        question = poll.question.orEmpty(),
                        options = poll.options,
                        x = poll.x ?: 0.5,
                        y = poll.y ?: 0.5,
                        scale = poll.scale ?: 1.0,
                        rotation = poll.rotation ?: 0.0,
                        closed = false,
                        choice = 0,
                        counts = listOf(4, 2, 1),
                    )
                } else {
                    PollUi(
                        question = poll.question.orEmpty(),
                        options = poll.options,
                        x = poll.x ?: 0.5,
                        y = poll.y ?: 0.5,
                        scale = poll.scale ?: 1.0,
                        rotation = poll.rotation ?: 0.0,
                        closed = false,
                        choice = null,
                        counts = null,
                    )
                }
                StoryViewerContent(
                    state = StoryViewerState(
                        queue = queue,
                        author = author,
                        meId = repo.me.value?.id,
                        isOwn = false,
                        canMessage = true,
                        progress = 0.4f,
                        media = StoryMediaUi.Background,
                        poll = state,
                        isDemo = true,
                        effectivePublic = false,
                        nowSeconds = FIXED_NOW,
                    ),
                )
            }
        }
        compose.waitForIdle()
        for (option in poll.options) {
            compose.onNodeWithText(option).assertIsDisplayed()
        }
        val unvotedHeight = compose.onNodeWithTag("story_poll_card", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height

        compose.runOnIdle { voted = true }
        compose.waitForIdle()
        for (option in poll.options) {
            compose.onNodeWithText(option).assertIsDisplayed()
        }
        val votedHeight = compose.onNodeWithTag("story_poll_card", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height
        assertTrue(
            "voted poll card $votedHeight should be at most 1.2x unvoted $unvotedHeight",
            votedHeight <= unvotedHeight * 1.2f,
        )
    }
}
