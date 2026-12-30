package dev.blahaj.apollo.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.abs
import kotlin.random.Random

/** Flat, seeded placeholder art so demo mode never bundles photos. */
object DemoImages {
    private val backgrounds = intArrayOf(
        0xFF3A7BF6.toInt(), 0xFF4DAB7A.toInt(), 0xFFEA6F3A.toInt(), 0xFF8A5EF6.toInt(),
        0xFFEB488D.toInt(), 0xFFF8D34C.toInt(), 0xFF2E9CA8.toInt(), 0xFFD95A2C.toInt(),
    )
    private val accents = intArrayOf(
        0xFFFFFFFF.toInt(), 0xFFFFE3A3.toInt(), 0xFFBFD6FF.toInt(), 0xFFFFC7D8.toInt(),
        0xFFCFF1D8.toInt(), 0xFFE7DBFF.toInt(),
    )

    fun avatar(seed: String): Bitmap {
        val random = Random(seed.hashCode())
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val background = backgrounds[random.nextInt(backgrounds.size)]
        canvas.drawColor(background)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = accents[random.nextInt(accents.size)]
        paint.alpha = 225
        when (random.nextInt(4)) {
            0 -> canvas.drawCircle(size * (0.25f + random.nextFloat() * 0.5f), size * (0.25f + random.nextFloat() * 0.5f), size * 0.32f, paint)
            1 -> {
                val left = size * (0.2f + random.nextFloat() * 0.25f)
                val top = size * (0.2f + random.nextFloat() * 0.25f)
                canvas.drawRoundRect(RectF(left, top, left + size * 0.42f, top + size * 0.42f), 24f, 24f, paint)
            }
            2 -> {
                val path = Path()
                val cx = size * 0.5f
                val cy = size * (0.35f + random.nextFloat() * 0.3f)
                path.moveTo(cx, cy - size * 0.28f)
                path.lineTo(cx + size * 0.28f, cy + size * 0.22f)
                path.lineTo(cx - size * 0.28f, cy + size * 0.22f)
                path.close()
                canvas.drawPath(path, paint)
            }
            else -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = size * 0.13f
                canvas.drawCircle(size * 0.5f, size * 0.5f, size * 0.27f, paint)
            }
        }
        paint.alpha = 120
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL
        canvas.drawCircle(size * (0.15f + random.nextFloat() * 0.7f), size * (0.15f + random.nextFloat() * 0.7f), size * 0.12f, paint)
        return bitmap
    }

    fun cover(seed: String): Bitmap {
        val random = Random(seed.hashCode() * 31 + 7)
        val width = 320
        val height = 400
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(backgrounds[random.nextInt(backgrounds.size)])
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = accents[random.nextInt(accents.size)]
        paint.alpha = 200
        val cx = width * (0.3f + random.nextFloat() * 0.4f)
        val cy = height * (0.28f + random.nextFloat() * 0.35f)
        val radius = width * (0.34f + random.nextFloat() * 0.2f)
        if (random.nextBoolean()) {
            canvas.drawCircle(cx, cy, radius, paint)
        } else {
            canvas.save()
            canvas.rotate((-16 + random.nextInt(33)).toFloat(), cx, cy)
            canvas.drawRoundRect(RectF(cx - radius, cy - radius * 0.7f, cx + radius, cy + radius * 0.7f), radius * 0.35f, radius * 0.35f, paint)
            canvas.restore()
        }
        paint.alpha = 90
        paint.color = Color.WHITE
        canvas.drawCircle(width * (0.2f + random.nextFloat() * 0.6f), height * (0.65f + random.nextFloat() * 0.25f), width * 0.18f, paint)
        return bitmap
    }
}
