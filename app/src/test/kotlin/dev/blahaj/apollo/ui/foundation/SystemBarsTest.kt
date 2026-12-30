package dev.blahaj.apollo.ui.foundation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.theme.ApolloTheme
import dev.blahaj.apollo.ui.theme.SystemBarIcons
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemBarsTest : ScreenshotTest() {
    private fun darkIcons(): Boolean {
        compose.waitForIdle()
        val window = compose.activity.window
        return WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
    }

    @Test
    fun iconsFollowTheAppThemeAndTurnWhiteOverMedia() {
        var dark by mutableStateOf(true)
        var whiteOverMedia by mutableStateOf(true)
        var overMedia by mutableStateOf(false)
        compose.setContent {
            ApolloTheme(dark = dark) { if (overMedia) SystemBarIcons(whiteStatus = whiteOverMedia) }
        }
        assertEquals("dark theme", false, darkIcons())
        dark = false
        assertEquals("light theme", true, darkIcons())
        overMedia = true
        assertEquals("light theme over dark media", false, darkIcons())
        whiteOverMedia = false
        dark = true
        assertEquals("dark theme over bright media", true, darkIcons())
        dark = false
        overMedia = false
        assertEquals("back in light theme", true, darkIcons())
    }
}
