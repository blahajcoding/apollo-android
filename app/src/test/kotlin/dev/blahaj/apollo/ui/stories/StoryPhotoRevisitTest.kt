package dev.blahaj.apollo.ui.stories

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Going back to a photo that Coil already has in memory must show it, not load forever. */
class StoryPhotoRevisitTest : ScreenshotTest() {
    @get:Rule
    val folder = TemporaryFolder()

    private class PhotoRepo(
        private val base: DemoApolloRepository,
        private val photos: Map<String, String>,
    ) : ApolloRepository by base {
        override val state: StateFlow<AppState?> = MutableStateFlow(
            base.state.value!!.copy(
                stories = photos.keys.mapIndexed { index, id ->
                    Story(id = id, author = "user-mina", image = "1", public = true, created = ApolloTime(1_767_250_000L + index))
                },
            ),
        )

        // A String, like the live repository, so the picture goes through Coil and its memory cache.
        override fun storyModel(story: Story): Any? = photos[story.id]
    }

    private fun photo(name: String, color: Int): String {
        val file = File(folder.root, "$name.png")
        val bitmap = Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Robolectric aborts when its first native use of a buffer happens on one of Coil's background threads.
        bitmap.copyPixelsToBuffer(ByteBuffer.allocateDirect(bitmap.byteCount))
        return "file://${file.absolutePath}"
    }

    private fun center(): Int {
        val screen = compose.onRoot().captureToImage().asAndroidBitmap()
        return screen.getPixel(screen.width / 2, screen.height / 2)
    }

    private fun waitForPhoto(step: String, color: Int) {
        // Two seconds of story time, less than a photo lasts, so it can't pass by moving on to the next one.
        var shown = false
        repeat(40) {
            if (shown) return@repeat
            Thread.sleep(25)
            compose.mainClock.advanceTimeBy(50)
            compose.waitForIdle()
            shown = center() == color
        }
        assertTrue("$step never showed", shown)
    }

    private fun tapAt(fraction: Float) {
        compose.onRoot().performTouchInput {
            down(Offset(width * fraction, height / 2f))
            up()
        }
        compose.mainClock.advanceTimeBy(1_000)
    }

    @Test
    fun aSkippedPhotoShowsAgainWhenYouGoBack() {
        val photos = linkedMapOf(
            "first" to photo("first", Color.GREEN),
            "second" to photo("second", Color.BLUE),
        )
        val repo = PhotoRepo(demoRepo(), photos)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            UiEnv(repo = repo) {
                StoryViewerScreenInternal(authorId = "user-mina", storyId = "first", source = "home")
            }
        }
        waitForPhoto("the first photo", Color.GREEN)
        tapAt(0.9f)
        waitForPhoto("the second photo", Color.BLUE)
        tapAt(0.1f)
        waitForPhoto("the first photo, after going back,", Color.GREEN)
    }
}
