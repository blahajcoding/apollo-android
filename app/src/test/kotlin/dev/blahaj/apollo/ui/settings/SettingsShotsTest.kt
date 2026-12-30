package dev.blahaj.apollo.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.AppSettings
import dev.blahaj.apollo.data.Appearance
import dev.blahaj.apollo.ui.components.UnsupportedSheet
import dev.blahaj.apollo.ui.theme.ApolloAccent
import org.junit.Test

class SettingsShotsTest : ScreenshotTest() {
    @Test
    fun settings() = shot("settings") {
        val repo = w5Repo()
        W5Providers(repo) {
            SettingsContent(
                state = SettingsUiState(
                    me = repo.me.value,
                    appState = repo.state.value,
                    showScores = true,
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun customize() = shot("customize") {
        val repo = w5Repo()
        W5Providers(repo) {
            CustomizeContent(
                state = CustomizeUiState(
                    settings = AppSettings(appearance = Appearance.System, accent = ApolloAccent.Mono.name),
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun customizeLightOrange() = shot("customize_light_orange") {
        val repo = w5Repo()
        W5Providers(repo, dark = false, accent = ApolloAccent.EmergencyOrange) {
            CustomizeContent(
                state = CustomizeUiState(
                    settings = AppSettings(
                        appearance = Appearance.Light,
                        accent = ApolloAccent.EmergencyOrange.name,
                    ),
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun privacy() = shot("privacy") {
        val repo = w5Repo()
        W5Providers(repo) {
            ProfilePrivacyContent(
                state = ProfilePrivacyUiState(appState = repo.state.value, isDemo = true),
            )
        }
    }

    @Test
    fun unsupportedBlock() = shot("unsupported_block") {
        val repo = w5Repo()
        W5Providers(repo) {
            Box(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                UnsupportedSheet(
                    feature = "Blocking someone",
                    body = "Blocking isn't available on Android yet. You can remove this friend now, and block them in the iPhone app.",
                    onDismiss = {},
                    altLabel = "Remove friend",
                    onAlt = {},
                )
            }
        }
    }
}
