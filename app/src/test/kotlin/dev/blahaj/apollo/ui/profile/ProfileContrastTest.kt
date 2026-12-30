package dev.blahaj.apollo.ui.profile

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.blahaj.apollo.ui.theme.MonoDark
import dev.blahaj.apollo.ui.theme.MonoLight
import dev.blahaj.apollo.ui.theme.PhotoTone
import dev.blahaj.apollo.ui.theme.whiteIconsOver
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileContrastTest {
    private fun compositeOver(foreground: Color, alpha: Float, background: Color): Color = Color(
        red = foreground.red * alpha + background.red * (1f - alpha),
        green = foreground.green * alpha + background.green * (1f - alpha),
        blue = foreground.blue * alpha + background.blue * (1f - alpha),
        alpha = 1f,
    )

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    @Test
    fun profileNamePassesWorstCaseContrastInDarkAndLight() {
        val schemes = listOf("dark" to MonoDark, "light" to MonoLight)
        val photos = listOf("white" to Color.White, "black" to Color.Black)
        for ((theme, scheme) in schemes) {
            for ((photo, backdrop) in photos) {
                val bottom = compositeOver(scheme.surface, ProfileBottomScrim.ALPHA_AT_NAME_TOP, backdrop)
                val bottomRatio = contrast(scheme.onSurface, bottom)
                assertTrue(
                    "$theme theme, $photo photo: name $bottomRatio:1 < 4.5:1",
                    bottomRatio >= 4.5f,
                )
            }
        }
    }

    @Test
    fun editButtonUsesPrimaryOnPrimaryPair() {
        for ((theme, scheme) in listOf("dark" to MonoDark, "light" to MonoLight)) {
            val ratio = contrast(scheme.onPrimary, scheme.primary)
            assertTrue("$theme theme: Edit button $ratio:1 < 4.5:1", ratio >= 4.5f)
        }
    }

    private fun icons(rows: FloatArray, scrolled: Float = 0f, surface: Color = MonoDark.surface) =
        whiteStatusIconsOverHeader(PhotoTone(rows), Color.Gray, surface, scrolled, statusBar = 40f, header = 400f)

    @Test
    fun statusBarIconsSwitchWithThePhotoBehindThem() {
        val white = FloatArray(48) { 1f }
        val black = FloatArray(48) { 0f }
        assertTrue("white icons on black", icons(black))
        assertTrue("black icons on white", !icons(white))
        val brightTopDarkMiddle = FloatArray(48) { if (it < 12) 1f else 0f }
        assertTrue("bright top", !icons(brightTopDarkMiddle))
        assertTrue("dark part scrolled up", icons(brightTopDarkMiddle, scrolled = 200f))
        assertTrue("white photo faded into a dark page", icons(white, scrolled = 355f))
        assertTrue("white photo faded into a light page", !icons(white, scrolled = 355f, surface = MonoLight.surface))
    }

    @Test
    fun chosenIconsAreReadableOnEvenPhotos() {
        for (step in 0..20) {
            val luminance = step / 20f
            val icon = if (whiteIconsOver(luminance)) 1f else 0f
            val ratio = (max(icon, luminance) + 0.05f) / (min(icon, luminance) + 0.05f)
            assertTrue("luminance $luminance gives $ratio:1", ratio >= 3f)
        }
    }
}
