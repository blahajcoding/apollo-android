package dev.blahaj.apollo.ui.compose_story

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-night-420dpi")
class EditorCompactLayoutTest : ScreenshotTest() {
    private fun samplePhoto(): Pair<String, androidx.compose.ui.graphics.ImageBitmap> {
        val width = 540
        val height = 960
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.rgb(29, 78, 107)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = android.graphics.Color.rgb(244, 208, 111)
        canvas.drawCircle(width * 0.72f, height * 0.28f, width * 0.22f, paint)
        val dir = java.io.File(compose.activity.cacheDir, "compact_photo").apply { mkdirs() }
        val file = java.io.File(dir, "bg.jpg")
        file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
        return file.absolutePath to bitmap.asImageBitmap()
    }

    @Test
    fun compactToolbarKeepsAllSevenControlsInsideTheMargin() {
        val (path, bitmap) = samplePhoto()
        val draft = StoryDraft(id = "draft-compact", backgroundImagePath = path)
        val repo = demoRepo()
        compose.setContent {
            var menuOpen by remember { mutableStateOf(false) }
            UiEnv(repo = repo) {
                PhotoEditorContent(
                    state = EditorState(
                        draft = draft,
                        isDemo = true,
                        previewBitmaps = mapOf(backgroundBitmapKey(path, 0, false) to bitmap),
                        compact = true,
                    ),
                    callbacks = EditorCallbacks(onOpenMore = { menuOpen = true }),
                    menu = {
                        if (menuOpen) {
                            // The app shows this in a popup too.
                            Popup {
                                EditorOverflowMenu(
                                    layers = emptyList(),
                                    hasPoll = false,
                                    compact = true,
                                )
                            }
                        }
                    },
                )
            }
        }
        compose.waitForIdle()

        val density = compose.activity.resources.displayMetrics.density
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val maxRight = root.width - 16.dp.value * density + 1f
        listOf("Add text", "Add photo", "Add poll", "Add music", "More options").forEach { label ->
            val node = compose.onNodeWithContentDescription(label)
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue("$label ends at ${bounds.right}, expected <= $maxRight", bounds.right <= maxRight)
        }

        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Screenshot layout").assertIsDisplayed()
        compose.onNodeWithText("Mention").assertIsDisplayed()
    }

    @Test
    fun failedPostLeavesTheLayerToolsInReachAndCanBeSwipedAway() {
        val poll = DraftPoll("Tea?", listOf("Yes", "No"))
        var error by mutableStateOf<String?>("Check text.")
        compose.setContent {
            UiEnv(repo = demoRepo()) {
                PhotoEditorContent(
                    state = EditorState(StoryDraft("d", poll = poll), selectedId = POLL_SELECTION_ID, postError = error, compact = true),
                    callbacks = EditorCallbacks(onDismissError = { error = null }),
                )
            }
        }
        val tools = compose.onNodeWithContentDescription("Delete layer").fetchSemanticsNode().boundsInRoot
        val message = compose.onNodeWithText("Check text.").fetchSemanticsNode().boundsInRoot
        assertTrue("tools end at ${tools.bottom}, message starts at ${message.top}", tools.bottom <= message.top)
        compose.onNodeWithText("Check text.").performTouchInput { swipeRight(endX = right * 4) }
        compose.waitForIdle()
        compose.onNodeWithText("Check text.").assertDoesNotExist()
    }
}
