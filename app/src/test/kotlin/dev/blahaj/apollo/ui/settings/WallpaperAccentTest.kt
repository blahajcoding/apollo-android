package dev.blahaj.apollo.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.AppSettings
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WallpaperAccentTest : ScreenshotTest() {
    @Test
    fun theSwatchShowsTheWallpaperColourWhicheverAccentIsActive() {
        var accent by mutableStateOf(ApolloAccent.Mono)
        var swatch = Color.Unspecified
        var themePrimary = Color.Unspecified
        compose.setContent {
            ApolloTheme(accent = accent, dark = true) {
                swatch = wallpaperPrimary(isDark = true)
                themePrimary = MaterialTheme.colorScheme.primary
            }
        }
        val expected = dynamicDarkColorScheme(compose.activity).primary
        for (choice in listOf(ApolloAccent.Mono, ApolloAccent.IrisPurple)) {
            accent = choice
            compose.waitForIdle()
            assertEquals(choice.label, expected, swatch)
            assertNotEquals(choice.label, themePrimary, swatch)
        }
    }

    @Test
    fun aNewInstallFollowsTheWallpaper() {
        assertEquals(ApolloAccent.Dynamic, ApolloAccent.valueOf(AppSettings().accent))
    }
}
