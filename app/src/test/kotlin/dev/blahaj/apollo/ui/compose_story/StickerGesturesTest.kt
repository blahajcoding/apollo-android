package dev.blahaj.apollo.ui.compose_story

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerGesturesTest : ScreenshotTest() {
    private var layer by mutableStateOf(StoryLayer("a", LAYER_TEXT, text = "Hi"))
    private var selected by mutableStateOf<String?>(null)

    private fun show() {
        compose.setContent {
            UiEnv(repo = demoRepo()) {
                PhotoEditorContent(
                    state = EditorState(StoryDraft("d", layers = listOf(layer)), selectedId = selected),
                    callbacks = EditorCallbacks(
                        onSelect = { selected = it },
                        onTransformLayer = { _, x, y, scale, rotation ->
                            layer = layer.copy(x = x, y = y, scale = scale, rotation = rotation)
                        },
                    ),
                )
            }
        }
        compose.waitForIdle()
    }

    private fun textCenter(): Offset = compose.onNodeWithText("Hi").fetchSemanticsNode().boundsInRoot.center

    /** Two fingers on opposite sides of the text, in dp from its middle, turning and closing in steps. */
    private fun pinch(from: Float, to: Float, degrees: Float = 0f) {
        val middle = textCenter()
        compose.onRoot().performTouchInput {
            fun at(t: Float): Offset {
                val angle = Math.toRadians((degrees * t).toDouble())
                val reach = (from + (to - from) * t).dp.toPx()
                return Offset((cos(angle) * reach).toFloat(), (sin(angle) * reach).toFloat())
            }
            down(0, middle + at(0f))
            down(1, middle - at(0f))
            for (step in 1..20) {
                updatePointerTo(0, middle + at(step / 20f))
                updatePointerTo(1, middle - at(step / 20f))
                move()
            }
            up(0)
            up(1)
        }
        compose.waitForIdle()
    }

    @Test
    fun smallTextCanBePinchedFromAroundItAndStaysInPlace() {
        layer = layer.copy(scale = 0.7)
        show()
        val before = textCenter()
        // Well outside the two letters, which are some 30 dp wide.
        pinch(from = 50f, to = 40f)
        assertEquals(0.56, layer.scale, 0.03)
        assertTrue("moved by ${(textCenter() - before).getDistance()}", (textCenter() - before).getDistance() < 6f)
    }

    @Test
    fun selectedTextCanBePinchedFromFurtherAway() {
        selected = "a"
        show()
        pinch(from = 90f, to = 60f)
        assertEquals(0.67, layer.scale, 0.03)
    }

    @Test
    fun turningStopsAtARightAngle() {
        show()
        pinch(from = 50f, to = 50f, degrees = 87f)
        assertEquals(90.0, layer.rotation, 0.0)
    }

    @Test
    fun aTurnInBetweenIsLeftAlone() {
        show()
        pinch(from = 50f, to = 50f, degrees = 40f)
        assertEquals(40.0, layer.rotation, 1.0)
    }

    @Test
    fun everyRightAngleSnapsInBothDirections() {
        for (angle in listOf(-270, -180, -90, 0, 90, 180, 270, 360)) {
            assertEquals(angle.toDouble() to true, snapToRightAngle(angle + 5.0))
            assertEquals(angle.toDouble() to true, snapToRightAngle(angle - 5.0))
            assertEquals(angle + 7.0 to false, snapToRightAngle(angle + 7.0))
        }
    }

    @Test
    fun aPollStillReportsTheShapeOfItsCard() {
        var aspect = 0.0
        compose.setContent {
            UiEnv(repo = demoRepo()) {
                PhotoEditorContent(
                    state = EditorState(StoryDraft("d", poll = DraftPoll("Tea?", listOf("Yes", "No"))), selectedId = POLL_SELECTION_ID),
                    callbacks = EditorCallbacks(onPollAspect = { aspect = it }),
                )
            }
        }
        compose.waitForIdle()
        val card = compose.onNodeWithTag("story_poll_card", useUnmergedTree = true).fetchSemanticsNode().size
        assertEquals(card.height.toDouble() / card.width, aspect, 0.01)
    }
}
