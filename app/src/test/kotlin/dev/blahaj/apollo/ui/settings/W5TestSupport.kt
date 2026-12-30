package dev.blahaj.apollo.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.AppSnackbar
import dev.blahaj.apollo.ui.AuthActions
import dev.blahaj.apollo.ui.LocalAuthActions
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.Navigator
import dev.blahaj.apollo.ui.UnsupportedHandler
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.Tab
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

const val W5_NOW = 1_800_000_000L

fun w5Repo(now: Long = W5_NOW): DemoApolloRepository =
    DemoApolloRepository(CoroutineScope(Dispatchers.Unconfined), clock = { now })

class W5Navigator : Navigator {
    val routes = mutableListOf<Route>()
    var backs = 0

    override fun go(route: Route) {
        routes += route
    }

    override fun back() {
        backs++
    }

    override fun replaceWith(route: Route) {
        routes += route
    }

    override fun selectTab(tab: Tab) = Unit
}

@Composable
fun W5Providers(
    repo: ApolloRepository,
    dark: Boolean = true,
    accent: ApolloAccent = ApolloAccent.Mono,
    fontScale: Float = 1f,
    navigator: Navigator = remember { W5Navigator() },
    snackbar: AppSnackbar? = null,
    content: @Composable () -> Unit,
) {
    ApolloTheme(accent = accent, dark = dark) {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, fontScale),
            LocalRepo provides repo,
            LocalNavigator provides navigator,
            LocalSnackbar provides (snackbar ?: remember { AppSnackbar() }),
            LocalUnsupported provides remember { UnsupportedHandler() },
            LocalAuthActions provides remember { AuthActions() },
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                content()
            }
        }
    }
}

class W5SnackbarHarness(val hostState: SnackbarHostState, val snackbar: AppSnackbar)

@Composable
fun rememberW5Snackbar(): W5SnackbarHarness {
    val hostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val snackbar = remember(hostState, scope) { AppSnackbar(hostState, scope) }
    return remember(hostState, snackbar) { W5SnackbarHarness(hostState, snackbar) }
}
