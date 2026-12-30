package dev.blahaj.apollo.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import dev.blahaj.apollo.data.AppGraph
import dev.blahaj.apollo.data.SettingsStore

/** Tests can provide their own store; the app falls back to the singleton graph. */
val LocalSettingsStore = staticCompositionLocalOf<SettingsStore?> { null }

@Composable
fun rememberSettingsStore(): SettingsStore {
    val context = LocalContext.current
    val provided = LocalSettingsStore.current
    return provided ?: remember(context) { AppGraph.get(context).settings }
}
