package dev.blahaj.apollo.ui.settings

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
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

    @Test
    fun update() {
        val release = dev.blahaj.apollo.data.AppRelease("0.1.3", "• Videos keep their shape\n• Apollo updates itself", "", 46_676_985, "")
        shot("update") {
            dev.blahaj.apollo.ui.theme.ApolloTheme(accent = dev.blahaj.apollo.ui.theme.ApolloAccent.HotPink, dark = true) {
                androidx.compose.material3.Surface {
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(16.dp)) {
                        UpdateContent(dev.blahaj.apollo.data.UpdateState.Available(release))
                        UpdateContent(dev.blahaj.apollo.data.UpdateState.Downloading(release, 0.4f))
                        UpdateContent(dev.blahaj.apollo.data.UpdateState.Ready(release, java.io.File("")))
                    }
                }
            }
        }
    }
}
