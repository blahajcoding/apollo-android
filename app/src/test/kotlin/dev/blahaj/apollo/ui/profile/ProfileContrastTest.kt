package dev.blahaj.apollo.ui.profile

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.blahaj.apollo.ui.theme.MonoDark
import dev.blahaj.apollo.ui.theme.MonoLight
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
    fun profileScrimsPassWorstCaseContrastInDarkAndLight() {
        val schemes = listOf("dark" to MonoDark, "light" to MonoLight)
        val photos = listOf("white" to Color.White, "black" to Color.Black)
        for ((theme, scheme) in schemes) {
            for ((photo, backdrop) in photos) {
                val top = compositeOver(scheme.surface, ProfileTopScrim.ALPHA_BAR_BOTTOM, backdrop)
                val topRatio = contrast(scheme.onSurface, top)
                assertTrue(
                    "$theme theme, $photo photo: clock $topRatio:1 < 4.5:1",
                    topRatio >= 4.5f,
                )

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
}
