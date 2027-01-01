package dev.blahaj.apollo.ui.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

private const val MINE = "Not yet. Going on Saturday."
private const val THEIRS = "Also, bring the tote bag if you can."

class SwipeToReplyTest : ScreenshotTest() {
    @Before
    fun open() {
        val repo = demoRepo()
        compose.setContent { UiEnv(repo = repo) { ChatScreen("room-mina") } }
        compose.waitForIdle()
    }

    private fun pull(text: String, byDp: Int, letGo: Boolean = true) {
        compose.onNodeWithContentDescription(text, substring = true).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(byDp.dp.toPx() / 10, 0f)) }
            if (letGo) up()
        }
        compose.waitForIdle()
    }

    private fun replying(): Int = compose.onAllNodes(hasText("Replying to", substring = true)).fetchSemanticsNodes().size

    @Test
    fun pullingTheirMessageToTheRightAnswersIt() {
        pull(THEIRS, 110, letGo = false)
        compose.onRoot().captureRoboImage("../.crew/shots/swipe_to_reply.png")
        assertEquals("not before letting go", 0, replying())
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(1, replying())
    }

    @Test
    fun pullingYourOwnMessageToTheLeftAnswersIt() {
        pull(MINE, 110)
        assertEquals("not to the right", 0, replying())
        pull(MINE, -110, letGo = false)
        compose.onRoot().captureRoboImage("../.crew/shots/swipe_to_reply_mine.png")
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(1, replying())
    }

    @Test
    fun aShortPullOrOneTheWrongWayDoesNothing() {
        pull(THEIRS, 40)
        pull(THEIRS, -110)
        pull(MINE, -40)
        assertEquals(0, replying())
    }
}
