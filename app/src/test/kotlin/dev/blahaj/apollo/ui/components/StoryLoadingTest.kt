package dev.blahaj.apollo.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.settings.W5Providers
import dev.blahaj.apollo.ui.settings.w5Repo
import dev.blahaj.apollo.ui.theme.ApolloAccent
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StoryLoadingTest : ScreenshotTest() {
    private lateinit var loader: ImageLoader
    private val gate = CompletableDeferred<Unit>()
    private val green = android.graphics.Color.GREEN
    private val bitmap by lazy { Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(green) } }

    @Before
    fun installLoader() {
        clearDisplayedImages()
        val context = compose.activity
        loader = ImageLoader.Builder(context)
            .memoryCache { MemoryCache.Builder().maxSizeBytes(4 * 1024 * 1024).build() }
            .components {
                add(Interceptor { chain ->
                    val url = chain.request.data.toString()
                    val cached = loader.memoryCache?.get(MemoryCache.Key(url))
                    if (cached != null) {
                        SuccessResult(cached.image, chain.request, DataSource.MEMORY_CACHE)
                    } else {
                        gate.await()
                        if (url.contains("missing")) {
                            ErrorResult(null, chain.request, IOException("no image"))
                        } else {
                            val image = bitmap.asImage()
                            loader.memoryCache?.set(MemoryCache.Key(url), MemoryCache.Value(image))
                            SuccessResult(image, chain.request, DataSource.NETWORK)
                        }
                    }
                })
            }
            .build()
        SingletonImageLoader.setUnsafe(SingletonImageLoader.Factory { loader })
    }

    @After
    fun restoreLoader() {
        gate.complete(Unit)
        SingletonImageLoader.reset()
        loader.shutdown()
        clearDisplayedImages()
    }

    private fun hex(color: Int) = Integer.toHexString(color)

    private fun pixel(tag: String): Int {
        val image = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().asAndroidBitmap()
        return image.getPixel(image.width / 2, image.height / 3)
    }

    private fun near(expected: Int, actual: Int, tolerance: Int = 6): Boolean =
        listOf(0, 8, 16).all { abs(((expected shr it) and 255) - ((actual shr it) and 255)) <= tolerance }

    @Test
    fun tilesLoadOnNeutralSurfaceFadeInAndReuseCachedImages() {
        val photo = Story(id = "photo", author = "a", image = "1", text = "Photo")
        val text = Story(id = "text", author = "a", text = "Only words")
        val base = w5Repo()
        val repo = object : ApolloRepository by base {
            override fun avatarModel(userId: String, revision: String?): Any? = "https://example.test/avatar/" + userId
            override fun storyModel(story: Story): Any? = if (story.image != null) "https://example.test/stories/" + story.id else null
        }
        var visible by mutableStateOf(true)
        lateinit var scheme: ColorScheme
        compose.mainClock.autoAdvance = false
        compose.setContent {
            W5Providers(repo, accent = ApolloAccent.OceanBlue) {
                CompositionLocalProvider(LocalRepo provides repo) {
                    scheme = MaterialTheme.colorScheme
                    if (visible) {
                        Column {
                            StoryRingTile(
                                label = "Zed",
                                imageUserId = "zed",
                                state = RingState.Unseen,
                                note = null,
                                isMe = false,
                                onClick = {},
                            )
                            StoryThumb(photo, modifier = Modifier.testTag("photo"), onClick = {})
                            StoryThumb(text, modifier = Modifier.testTag("text"), onClick = {})
                            Avatar(userId = "missing", name = "Quinn", size = 56.dp, modifier = Modifier.testTag("missing"))
                            FadingImage(
                                model = "https://example.test/avatar/cached",
                                modifier = Modifier.fillMaxWidth().height(40.dp).testTag("cached"),
                            )
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(100)
        val neutral = scheme.surfaceContainerHigh.toArgb()
        assertTrue("story placeholder " + hex(pixel("photo")), near(neutral, pixel("photo")))
        assertTrue("avatar placeholder " + hex(pixel("missing")), near(neutral, pixel("missing")))
        compose.onNodeWithText("Z", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Q", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Only words", useUnmergedTree = true).assertExists()
        assertNotEquals(neutral, pixel("text"))

        val home = compose.onNodeWithContentDescription("Zed, new story").captureToImage().asAndroidBitmap()
        val homeColor = home.getPixel(home.width / 2, home.height / 3)
        assertTrue("home tile " + hex(homeColor), near(neutral, homeColor))

        gate.complete(Unit)
        compose.waitUntil(10_000) {
            compose.mainClock.advanceTimeByFrame()
            loader.memoryCache?.get(MemoryCache.Key("https://example.test/stories/photo")) != null
        }
        runCatching {
            compose.waitUntil(10_000) {
                compose.mainClock.advanceTimeBy(100)
                near(green, pixel("photo"))
            }
        }
        compose.mainClock.advanceTimeBy(1200)
        assertTrue("loaded " + hex(pixel("photo")), near(green, pixel("photo")))
        compose.onNodeWithText("Q", useUnmergedTree = true).assertExists()
        assertTrue(near(scheme.secondaryContainer.toArgb(), pixel("missing")))

        visible = false
        compose.mainClock.advanceTimeBy(100)
        visible = true
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        assertTrue("cached story " + hex(pixel("photo")), near(green, pixel("photo")))
        assertTrue("cached image " + hex(pixel("cached")), near(green, pixel("cached")))
        compose.onNodeWithText("Q", useUnmergedTree = true).assertExists()
    }

    @Test
    fun imageThatIsReadyOnFirstCompositionStillFadesIn() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            W5Providers(w5Repo(), accent = ApolloAccent.OceanBlue) {
                FadingImage(
                    model = bitmap,
                    modifier = Modifier.size(100.dp).testTag("bitmap"),
                    background = Color.Black,
                )
            }
        }
        val first = pixel("bitmap")
        assertNotEquals("first frame should not be fully shown", green, first)
        compose.mainClock.advanceTimeBy(1200)
        assertEquals(green, pixel("bitmap"))
    }
}
