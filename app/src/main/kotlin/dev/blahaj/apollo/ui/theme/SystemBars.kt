package dev.blahaj.apollo.ui.theme

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat

private var screensOverDarkMedia by mutableIntStateOf(0)

/** Status and navigation bar icons follow the theme chosen in the app, which can differ from Android's. Called once, by [ApolloTheme]. */
@Composable
internal fun ThemedSystemBars(dark: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val whiteIcons = dark || screensOverDarkMedia > 0
    LaunchedEffect(window, whiteIcons) {
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !whiteIcons
            isAppearanceLightNavigationBars = !whiteIcons
        }
    }
}

/** White bar icons while this is on screen, for content that is dark behind the bars in both themes. */
@Composable
fun WhiteSystemBarIcons() {
    DisposableEffect(Unit) {
        screensOverDarkMedia++
        onDispose { screensOverDarkMedia-- }
    }
}
