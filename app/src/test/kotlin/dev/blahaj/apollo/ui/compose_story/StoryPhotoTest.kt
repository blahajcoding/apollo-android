package dev.blahaj.apollo.ui.compose_story

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import kotlin.math.max

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoryPhotoTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun saveJpeg(file: File, width: Int, height: Int) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(40, 120, 200))
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
        bitmap.recycle()
    }

    @Test
    fun decodeIsSampledAndExifUpright() = runBlocking {
        val dir = File(context.cacheDir, "w6-photo-test").apply { mkdirs() }
        val large = File(dir, "large.jpg")
        saveJpeg(large, 2400, 1600)
        val sampled = StoryBakery.decodeDraftPhoto(context, large.absolutePath, false, maxEdge = 800)
        assertNotNull(sampled)
        assertTrue(max(sampled!!.width, sampled.height) <= 800)
        sampled.recycle()

        val exifFile = File(dir, "exif.jpg")
        saveJpeg(exifFile, 200, 100)
        ExifInterface(exifFile.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val upright = StoryBakery.decodeDraftPhoto(context, exifFile.absolutePath, false)
        assertNotNull(upright)
        assertEquals(100, upright!!.width)
        assertEquals(200, upright.height)
        upright.recycle()
    }

    @Test
    fun unreadablePhotosStopTheBake() = runBlocking {
        val missing = File(context.cacheDir, "missing-${System.nanoTime()}.jpg").absolutePath
        val backgroundDraft = StoryDraft(id = "d-bg", backgroundImagePath = missing)
        val backgroundError = runCatching { StoryBakery.bakeJpeg(context, backgroundDraft) }.exceptionOrNull()
        assertTrue(backgroundError is IllegalStateException)
        assertEquals(StoryBakery.UNREADABLE_PHOTO, backgroundError?.message)

        val layerDraft = StoryDraft(
            id = "d-layer",
            layers = listOf(StoryLayer("p1", LAYER_PHOTO, imagePath = missing)),
        )
        val layerError = runCatching { StoryBakery.bakeJpeg(context, layerDraft) }.exceptionOrNull()
        assertTrue(layerError is IllegalStateException)
        assertEquals(StoryBakery.UNREADABLE_PHOTO, layerError?.message)
    }
}
