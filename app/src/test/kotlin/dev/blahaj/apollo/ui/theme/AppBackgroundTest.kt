package dev.blahaj.apollo.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.AppSettings
import dev.blahaj.apollo.data.Appearance
import dev.blahaj.apollo.data.SettingsStore
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.chat.ChatContent
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import dev.blahaj.apollo.ui.settings.CustomizeContent
import dev.blahaj.apollo.ui.settings.CustomizeUiState
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private val HOLIDAY = LocalDate.of(2027, 1, 1)
private val SUMMER = LocalDate.of(2027, 7, 1)

class AppBackgroundTest : ScreenshotTest() {
    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun textStaysReadableOnEveryBackground() {
        for (accent in ApolloAccent.entries) for (dark in listOf(true, false)) for (background in AppBackground.entries) {
            val scheme = background.applyTo(apolloColorScheme(accent, dark) ?: continue, dark)
            val surfaces = with(scheme) {
                listOf(surface, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)
            }
            for (surface in surfaces) for (text in listOf(scheme.onSurface, scheme.onSurfaceVariant, scheme.primary, scheme.error)) {
                val ratio = contrast(text, surface)
                assertTrue("$accent dark=$dark $background: $ratio", ratio >= 4.4f)
            }
        }
    }

    @Test
    fun newYearIsThereAroundTheTurnOfTheYearOnly() {
        fun offered(month: Int, day: Int) = AppBackground.NewYear.isOffered(LocalDate.of(2027, month, day))
        assertFalse(offered(12, 26))
        assertTrue(offered(12, 27))
        assertTrue(offered(1, 10))
        assertFalse(offered(1, 11))
        assertTrue(AppBackground.Plum.isOffered(SUMMER))
        assertEquals(AppBackground.NewYear, AppBackground.named("NewYear", HOLIDAY))
        assertEquals(AppBackground.Accent, AppBackground.named("NewYear", SUMMER))
        assertEquals(AppBackground.Accent, AppBackground.named("Gone", HOLIDAY))
    }

    @Test
    fun backgroundAndTextSizeAreKept() = runBlocking {
        val store = SettingsStore(compose.activity)
        store.setBackground(AppBackground.Plum.name)
        store.setTextSize(9f)
        val kept = withTimeout(5_000) { store.settings.first { it.background == "Plum" && it.textSize != 1f } }
        assertEquals(1.5f, kept.textSize)
        store.setBackground(AppBackground.Accent.name)
        store.setTextSize(1f)
    }

    @Test
    fun textSizeScalesTheLinesToo() {
        val large = ApolloTypography.scaled(1.5f)
        assertEquals(24f, large.bodyLarge.fontSize.value)
        assertEquals(36f, large.bodyLarge.lineHeight.value)
    }

    private fun customize(name: String, dark: Boolean, background: AppBackground, textSize: Float = 1f) = shot(name) {
        UiEnv(repo = demoRepo(), dark = dark) {
            ApolloTheme(dark = dark, background = background, textSize = textSize) {
                CustomizeContent(
                    state = CustomizeUiState(
                        AppSettings(Appearance.Dark, ApolloAccent.Mono.name, background = background.name, textSize = textSize),
                    ),
                    today = HOLIDAY,
                )
            }
        }
    }

    @Test fun customizeNewYear() = customize("bg_customize_new_year", true, AppBackground.NewYear)

    @Test fun customizeLightLarge() = customize("bg_customize_light_large", false, AppBackground.Forest, 1.5f)

    private fun chat(name: String, dark: Boolean, background: AppBackground, atMillis: Long) = shot(name, atMillis) {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == "room-mina" }
        UiEnv(repo = repo, dark = dark) {
            ApolloTheme(dark = dark, background = background) {
                ChatContent(
                    room = room,
                    me = repo.me.value!!,
                    friends = state.friends,
                    messages = room.messages,
                    pending = emptyList(),
                    sync = SyncStatus.Idle,
                    now = FIXED_NOW,
                )
            }
        }
    }

    @Test fun chatNewYear() = chat("bg_chat_new_year", true, AppBackground.NewYear, 3_200)

    @Test fun chatNewYearLight() = chat("bg_chat_new_year_light", false, AppBackground.NewYear, 3_200)

    @Test fun chatPlum() = chat("bg_chat_plum", true, AppBackground.Plum, 1_500)
}
