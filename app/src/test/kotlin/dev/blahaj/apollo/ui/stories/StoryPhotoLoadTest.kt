package dev.blahaj.apollo.ui.stories

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real stories are loaded by Coil, unlike the ready-made bitmaps in the screenshot tests. */
class StoryPhotoLoadTest : ScreenshotTest() {
    @Test
    fun aPhotoThatCoilLoadsBecomesReady() {
        val repo = demoRepo()
        val png = ByteArrayOutputStream().also {
            Bitmap.createBitmap(90, 200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val stories = listOf(Story(id = "photo", author = "user-mina", image = "1", public = true, created = ApolloTime(1_800_000_000)))
        val queue = StoryQueue.build(stories, stories.first().author, stories.first().id)!!
        val state = StoryViewerState(
            queue = queue,
            author = repo.me.value,
            meId = repo.me.value?.id,
            isOwn = false,
            canMessage = true,
            progress = 0f,
            media = StoryMediaUi.Photo(png, ready = false),
            poster = null,
            song = null,
            poll = null,
            isDemo = true,
            chromeVisible = true,
            video = false,
            effectivePublic = true,
            nowSeconds = 1_800_000_000,
        )
        var ready = false
        var failed = false
        compose.setContent {
            UiEnv(repo = repo) {
                StoryViewerContent(
                    state = state,
                    callbacks = StoryViewerCallbacks(onMediaReady = { ready = true }, onMediaError = { failed = true }),
                )
            }
        }
        val wait = runCatching { compose.waitUntil(10_000) { ready || failed } }
        assertTrue("photo never became ready (error=$failed) $wait", ready)
    }

    @Test
    fun aPhotoReadyWhenTheStoryOpensFadesIn() {
        val repo = demoRepo()
        val green = android.graphics.Color.GREEN
        val bitmap = Bitmap.createBitmap(90, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(green) }
        val stories = listOf(Story(id = "photo", author = "user-mina", image = "1", public = true, created = ApolloTime(1_800_000_000)))
        val queue = StoryQueue.build(stories, stories.first().author, stories.first().id)!!
        val state = StoryViewerState(
            queue = queue,
            author = repo.me.value,
            meId = repo.me.value?.id,
            isOwn = false,
            canMessage = true,
            progress = 0f,
            media = StoryMediaUi.Photo(bitmap, ready = true),
            poster = null,
            song = null,
            poll = null,
            isDemo = true,
            chromeVisible = false,
            video = false,
            effectivePublic = true,
            nowSeconds = 1_800_000_000,
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            UiEnv(repo = repo) { StoryViewerContent(state = state) }
        }
        fun center(): Int {
            val screen = compose.onRoot().captureToImage().asAndroidBitmap()
            return screen.getPixel(screen.width / 2, screen.height / 2)
        }
        val first = center()
        assertTrue("first frame was already fully shown", first != green)
        compose.mainClock.advanceTimeBy(1200)
        assertTrue("photo did not finish fading in", center() == green)
    }
}
