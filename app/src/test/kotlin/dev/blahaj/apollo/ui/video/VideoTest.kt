package dev.blahaj.apollo.ui.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.PreparedVideo
import dev.blahaj.apollo.ui.chat.MediaDraft
import dev.blahaj.apollo.ui.chat.MediaPreviewContent
import dev.blahaj.apollo.ui.chat.outgoingMedia
import dev.blahaj.apollo.ui.compose_story.CameraContent
import dev.blahaj.apollo.ui.compose_story.CameraFlash
import dev.blahaj.apollo.ui.compose_story.CameraPermissionState
import dev.blahaj.apollo.ui.compose_story.DraftVideo
import dev.blahaj.apollo.ui.compose_story.EditorState
import dev.blahaj.apollo.ui.compose_story.LAYER_TEXT
import dev.blahaj.apollo.ui.compose_story.PhotoEditorContent
import dev.blahaj.apollo.ui.compose_story.StoryBakery
import dev.blahaj.apollo.ui.compose_story.StoryDraft
import dev.blahaj.apollo.ui.compose_story.StoryLayer
import dev.blahaj.apollo.ui.compose_story.StoryTrimPanel
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import java.io.File
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeClip(private val file: File) : ClipRecorder {
    var stops = 0
    private lateinit var done: (File?) -> Unit
    override fun start(onStarted: () -> Unit, onFinished: (File?) -> Unit) {
        done = onFinished
        onStarted()
    }
    override fun stop() {
        stops++
        done(file)
    }
}

private fun picture(width: Int, height: Int, from: Int = 0xFF2A5D8F.toInt(), to: Int = 0xFFE8A15C.toInt()): Bitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), from, to, Shader.TileMode.CLAMP) }
        Canvas(it).drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

private class FakeVideoTools : VideoTools {
    val exports = mutableListOf<VideoExport>()
    override suspend fun info(context: Context, source: String) = VideoInfo(20_000, 720, 1280)
    override suspend fun picture(context: Context, source: String, atMs: Long, maxEdge: Int, exact: Boolean) =
        picture(90, 160, from = 0xFF000000.toInt() or (atMs * 97).toInt())
    override suspend fun export(context: Context, export: VideoExport): PreparedVideo {
        exports += export
        return PreparedVideo(byteArrayOf(1), byteArrayOf(2))
    }
    @Composable
    override fun Player(clip: VideoClip, playing: Boolean, muted: Boolean, contentScale: ContentScale, modifier: Modifier, onReady: () -> Unit) {
        Image(remember { picture(90, 160).asImageBitmap() }, null, modifier, contentScale = contentScale)
    }
}

class VideoTest : ScreenshotTest() {
    private val clips = mutableListOf<File>()
    private val problems = mutableListOf<String>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun file() = File.createTempFile("clip", ".mp4")

    private fun shotAfter(name: String, content: @Composable () -> Unit, act: () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent(content)
        compose.mainClock.advanceTimeBy(1_000)
        act()
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("../.crew/shots/$name.png")
    }

    private fun touchShutter(then: TouchInjectionScope.() -> Unit) {
        val shutter = compose.onNodeWithContentDescription("Take photo")
        shutter.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(500)
        shutter.performTouchInput(then)
        compose.mainClock.advanceTimeBy(100)
    }

    private fun TestScope.clip(recorder: ClipRecorder) =
        ClipRecording(this, 10_000, { recorder }, { problems += it }, { currentTime }) { clips += it }

    @Test
    fun aClipIsKeptWhetherLetGoLockedOrFull() = runTest {
        val held = clip(FakeClip(file()))
        held.press()
        advanceTimeBy(2_000)
        assertEquals(1_980f, held.elapsedMs.toFloat(), 40f)
        held.release()
        assertEquals(ClipPhase.Idle, held.phase)
        assertEquals(1, clips.size)

        val recorder = FakeClip(file())
        val locked = clip(recorder)
        locked.press()
        advanceTimeBy(1_000)
        locked.handsFree()
        locked.release()
        assertEquals(ClipPhase.HandsFree, locked.phase)
        assertEquals(0, recorder.stops)
        // It ends by itself when a story is full.
        advanceTimeBy(9_100)
        assertEquals(ClipPhase.Idle, locked.phase)
        assertEquals(listOf(1, 2), listOf(recorder.stops, clips.size))
        assertTrue(problems.isEmpty())
    }

    @Test
    fun tooShortOrThrownAwayLeavesNoFile() = runTest {
        val short = file()
        clip(FakeClip(short)).run {
            press()
            advanceTimeBy(200)
            release()
        }
        assertEquals(listOf("Hold the button a little longer to record a video"), problems)
        val dropped = file()
        clip(FakeClip(dropped)).run {
            press()
            advanceTimeBy(3_000)
            handsFree()
            drop()
        }
        assertEquals(1, problems.size)
        assertTrue(clips.isEmpty())
        assertFalse(short.exists() || dropped.exists())
    }

    @Test
    fun sizesAndTrimsStayWithinTheLimits() {
        assertEquals(720 to 1280, videoSize(2160, 3840, 4_000_000))
        assertEquals(540 to 960, videoSize(1080, 1920, 800_000))
        assertEquals(360 to 640, videoSize(1080, 1920, 700_000, attempt = 1))
        assertEquals(270 to 480, videoSize(1080, 1920, 700_000, attempt = 5))
        assertEquals(640 to 480, videoSize(640, 480, 4_000_000))
        assertEquals(720 to 720, videoSize(3000, 3000, 4_000_000))
        for ((seconds, limit) in listOf(10.0 to 5_000_000, 60.0 to 8_000_000)) {
            assertTrue((videoBitrate(seconds, limit) + 96_000) * seconds / 8 < limit * 0.9)
        }
        assertEquals(5_000L, trimStart(0, 15_000, 10_000))
        assertEquals(14_000L, trimStart(99_000, 15_000, 10_000))
        assertEquals(12_000L, trimEnd(2_000, 99_000, 60_000, 10_000))
        assertEquals(700L, trimEnd(0, 100, 700, 10_000))
        assertEquals(10f, slideZoom(1f, 1f, 0.5f, 10f), 0.01f)
        assertEquals(0.5f, slideZoom(1f, -2f, 0.5f, 10f), 0.01f)
        assertEquals(2f, slideZoom(2f, 0f, 0.5f, 10f), 0.01f)
    }

    @Test
    fun theCaptionGoesLast() {
        val tools = FakeVideoTools()
        val photo = MediaDraft(byteArrayOf(1))
        val video = MediaDraft(byteArrayOf(2), MediaDraft.Video("file:///v.mp4", VideoInfo(90_000, 720, 1280)))
        val several = outgoingMedia(context, tools, listOf(video, photo), " Look ", viewOnce = false)
        assertEquals(listOf(null, null, "Look"), several.map { it.text })
        assertEquals(60.0, several.first().video!!.seconds, 0.0)
        assertNull(several.last().photoJpeg)
        assertEquals(2, outgoingMedia(context, tools, listOf(video, photo), " ", viewOnce = false).size)
        val single = outgoingMedia(context, tools, listOf(photo), "Look", viewOnce = true).single()
        assertEquals("Look" to true, single.text to single.snap)
    }

    @Test
    fun aVideoStoryIsMadeFromTheChosenPart() = runTest {
        val tools = FakeVideoTools()
        val still = file().apply { writeBytes(picture(90, 160).toJpeg()) }
        val draft = StoryDraft(
            id = "d",
            backgroundImagePath = still.path,
            video = DraftVideo("file:///v.mp4", 20_000, 720, 1280, startMs = 4_000, endMs = 9_000, muted = true),
            backgroundZoom = 2.0,
        )
        val media = StoryBakery.bake(context, tools, draft)
        assertEquals(1, media.video!!.size)
        val made = tools.exports.single()
        assertEquals(VideoClip("file:///v.mp4", 4_000, 9_000), made.clip)
        assertEquals(listOf(true, 10, 5_000_000), listOf(made.muted, made.maxSeconds, made.maxBytes))
        assertEquals(2f, made.frame!!.zoom)
    }

    private fun camera(name: String, touch: (ClipRecording) -> Unit) {
        lateinit var clip: ClipRecording
        var time = 0L
        shotAfter(name, content = {
            UiEnv(repo = demoRepo()) {
                val scope = rememberCoroutineScope()
                clip = remember { ClipRecording(scope, 10_000, { FakeClip(file()) }, { problems += it }, { time }) { clips += it } }
                CameraContent(
                    permission = CameraPermissionState.Granted,
                    flash = CameraFlash.Off,
                    capturing = false,
                    isDemo = false,
                    clip = clip,
                    zoom = { 2f },
                    onHold = { clip.press() },
                    viewfinder = { Image(remember { picture(90, 160).asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) },
                )
            }
        }) {
            touch(clip)
            time = 6_400
        }
    }

    @Test
    fun cameraHeld() = camera("camera_recording") {
        touchShutter {
            moveBy(Offset(0f, -200f))
        }
        assertEquals(ClipPhase.Holding, it.phase)
    }

    @Test
    fun cameraLocked() = camera("camera_locked") {
        touchShutter {
            moveBy(Offset(100.dp.toPx(), 0f))
            up()
        }
        assertEquals(ClipPhase.HandsFree, it.phase)
    }

    @Test
    fun cameraWithoutAGesture() = camera("camera_idle") {
        compose.onNodeWithContentDescription("Take photo").performSemanticsAction(SemanticsActions.OnLongClick)
        compose.mainClock.advanceTimeBy(100)
        assertEquals(ClipPhase.HandsFree, it.phase)
    }

    @Test
    fun trimAStory() = shot("story_trim") {
        CompositionLocalProvider(LocalVideoTools provides FakeVideoTools()) {
            UiEnv(repo = demoRepo()) {
                val video = DraftVideo("file:///v.mp4", 20_000, 720, 1280, endMs = 10_000)
                Box(Modifier.fillMaxSize()) {
                    PhotoEditorContent(EditorState(StoryDraft(id = "d", backgroundImagePath = "none", video = video), trimming = true))
                    StoryTrimPanel(video, 2_000, 9_000, { _, _ -> }, {}, Modifier.align(androidx.compose.ui.Alignment.BottomCenter))
                }
            }
        }
    }

    @Test
    fun editAVideoStory() = shot("story_video_editor") {
        CompositionLocalProvider(LocalVideoTools provides FakeVideoTools()) {
            UiEnv(repo = demoRepo()) {
                val video = DraftVideo("file:///v.mp4", 8_000, 720, 1280)
                PhotoEditorContent(
                    EditorState(StoryDraft(id = "d", backgroundImagePath = "none", video = video, layers = listOf(StoryLayer("t", LAYER_TEXT, "Hello")))),
                )
            }
        }
    }

    @Test
    fun severalPicked() {
        val video = MediaDraft(picture(360, 640).toJpeg(), MediaDraft.Video("file:///v.mp4", VideoInfo(90_000, 720, 1280)))
        val media = listOf(video, MediaDraft(picture(640, 480, 0xFF3B7A57.toInt()).toJpeg()), MediaDraft(picture(480, 480, 0xFF7A3B6E.toInt()).toJpeg()))
        var sent: Pair<String, Boolean>? = null
        shotAfter("chat_media_preview", content = {
            CompositionLocalProvider(LocalVideoTools provides FakeVideoTools()) {
                UiEnv(repo = demoRepo()) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.padding(16.dp)) { MediaPreviewContent(media, false, {}, {}, { words, once -> sent = words to once }) }
                    }
                }
            }
        }) {
            compose.onNodeWithText("Send 3").performClick()
        }
        assertEquals("" to false, sent)
    }

    @Test
    fun aVideoPlaysOnTheWholeScreen() = shot("chat_video") {
        UiEnv(repo = demoRepo()) {
            ChatVideoContent(ChatVideoUi(playing = false, loading = false, positionMs = 12_000, durationMs = 42_000)) {
                Image(remember { picture(160, 90).asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
    }
}
