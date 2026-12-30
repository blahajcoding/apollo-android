package dev.blahaj.apollo.ui.foundation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.theme.ApolloTheme
import dev.blahaj.apollo.ui.theme.WhiteSystemBarIcons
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
        var overMedia by mutableStateOf(false)
        compose.setContent {
            ApolloTheme(dark = dark) { if (overMedia) WhiteSystemBarIcons() }
        }
        assertEquals("dark theme", false, darkIcons())
        dark = false
        assertEquals("light theme", true, darkIcons())
        overMedia = true
        assertEquals("light theme over media", false, darkIcons())
        overMedia = false
        assertEquals("back in light theme", true, darkIcons())
    }
}
