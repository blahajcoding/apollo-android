package dev.blahaj.apollo.ui.settings

import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.AppSettings
import dev.blahaj.apollo.data.SettingsStore
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import dev.blahaj.apollo.ui.theme.ApolloTheme
import dev.blahaj.apollo.ui.theme.ApolloTypography
import dev.blahaj.apollo.ui.theme.scaled
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class TextSizeTest : ScreenshotTest() {
    @Test
    fun textSizeIsKeptWithinItsLimits() = runBlocking {
        val store = SettingsStore(compose.activity)
        store.setTextSize(9f)
        assertEquals(1.5f, withTimeout(5_000) { store.settings.first { it.textSize != 1f } }.textSize)
        store.setTextSize(1f)
    }

    @Test
    fun linesGrowWithTheText() {
        val large = ApolloTypography.scaled(1.5f)
        assertEquals(24f, large.bodyLarge.fontSize.value)
        assertEquals(36f, large.bodyLarge.lineHeight.value)
    }

    @Test
    fun customizeWithLargeText() = shot("customize_large_text") {
        UiEnv(repo = demoRepo()) {
            ApolloTheme(dark = true, textSize = 1.5f) { CustomizeContent(CustomizeUiState(AppSettings(textSize = 1.5f))) }
        }
    }
}
