package dev.blahaj.apollo.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ChatPhotoTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun largePngUri(width: Int = 3200, height: Int = 2400): Uri {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(40, 120, 200))
        val file = File(context.cacheDir, "picked-${width}x$height.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        return Uri.fromFile(file)
    }

    @Test
    fun pickedPhotoIsSampledUprightJpegAndRefusesUnreadableInput() = runBlocking {
        val jpeg = encodeChatPhoto(context, largePngUri())
        assertNotNull("PNG picker input must be converted to JPEG", jpeg)
        val bytes = jpeg!!
        assertEquals(0xFF.toByte(), bytes[0])
        assertEquals(0xD8.toByte(), bytes[1])
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        assertEquals(1600, bounds.outWidth)
        assertEquals(1200, bounds.outHeight)

        val missing = File(context.cacheDir, "does-not-exist.png")
        assertNull(encodeChatPhoto(context, Uri.fromFile(missing)))
    }

    @Test
    fun receivedPhotoBytesAndBase64DecodeSampledOffTheMainSize() = runBlocking {
        val jpeg = encodeChatPhoto(context, largePngUri(4000, 3000))!!
        val fromBytes = decodeChatPhoto(jpeg, maxEdge = 1080)
        assertNotNull(fromBytes)
        assertTrue(fromBytes!!.width <= 1080 && fromBytes.height <= 1080)
        assertEquals(1080, fromBytes.width)
        assertEquals(810, fromBytes.height)

        val encoded = Base64.getEncoder().encodeToString(jpeg)
        val fromBase64 = decodeChatBase64(encoded, maxEdge = 720)
        assertNotNull(fromBase64)
        assertTrue(fromBase64!!.width <= 720 && fromBase64.height <= 720)

        assertNull(decodeChatBase64("not base64 !!!"))
    }
}
