package dev.blahaj.apollo.ui.theme

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.core.view.WindowCompat

private data class BarIcons(val status: Boolean?, val navigation: Boolean?)

/** What the screens on show ask for, latest last. */
private val requests = mutableStateListOf<BarIcons>()

/** Status and navigation bar icons follow the theme chosen in the app, which can differ from Android's. Called once, by [ApolloTheme]. */
@Composable
internal fun ThemedSystemBars(dark: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val whiteStatus = requests.lastOrNull { it.status != null }?.status ?: dark
    val whiteNavigation = requests.lastOrNull { it.navigation != null }?.navigation ?: dark
    LaunchedEffect(window, whiteStatus, whiteNavigation) {
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !whiteStatus
            isAppearanceLightNavigationBars = !whiteNavigation
        }
    }
}

/**
 * Overrides the bar icons while this is on screen, for content behind the bars that doesn't follow the theme.
 * True is white icons, false is black, null leaves them to the theme.
 */
@Composable
fun SystemBarIcons(whiteStatus: Boolean? = null, whiteNavigation: Boolean? = null) {
    DisposableEffect(whiteStatus, whiteNavigation) {
        val request = BarIcons(whiteStatus, whiteNavigation)
        requests.add(request)
        onDispose { requests.remove(request) }
    }
}
