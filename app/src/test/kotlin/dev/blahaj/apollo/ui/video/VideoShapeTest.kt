package dev.blahaj.apollo.ui.video

import android.os.Looper
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.VideoSize
import com.google.common.util.concurrent.Futures
import dev.blahaj.apollo.ScreenshotTest
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoShapeTest : ScreenshotTest() {
    private class FakeVideo(private val size: VideoSize) : SimpleBasePlayer(Looper.getMainLooper()) {
        override fun getState(): State =
            State.Builder().setAvailableCommands(Player.Commands.Builder().addAllCommands().build()).setVideoSize(size).build()
        override fun handleSetVideoOutput(videoOutput: Any) = Futures.immediateVoidFuture()
        override fun handleClearVideoOutput(videoOutput: Any?) = Futures.immediateVoidFuture()
    }

    private fun pictures(view: View): List<TextureView> = when (view) {
        is TextureView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { pictures(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test
    fun everyVideoKeepsItsShape() {
        var shown by mutableStateOf(VideoSize(720, 1280) to ContentScale.Fit)
        // A story's frame: 9 by 16.
        compose.setContent {
            key(shown) { Box(Modifier.size(360.dp, 640.dp)) { VideoSurface(FakeVideo(shown.first), contentScale = shown.second) } }
        }
        val shapes = listOf(VideoSize(720, 1280), VideoSize(1280, 720), VideoSize(960, 1280), VideoSize(480, 480), VideoSize(480, 480, 1.5f))
        for (scale in listOf(ContentScale.Fit, ContentScale.Crop)) for (shape in shapes) {
            shown = shape to scale
            compose.waitForIdle()
            val picture = pictures(compose.activity.window.decorView).single()
            val expected = shape.width * shape.pixelWidthHeightRatio / shape.height
            assertEquals("$shape $scale", expected, picture.width.toFloat() / picture.height, 0.01f)
        }
    }

    @Test
    fun nothingPlaysOnABareSurface() {
        val bare = File("src/main/kotlin").walk().filter { it.extension == "kt" && it.readText().contains(Regex("\\bPlayerSurface\\(")) }.map { it.name }.toList()
        assertTrue(bare.toString(), bare == listOf("VideoSurface.kt"))
    }
}
