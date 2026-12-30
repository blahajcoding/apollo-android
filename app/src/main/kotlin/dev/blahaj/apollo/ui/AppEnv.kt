package dev.blahaj.apollo.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.staticCompositionLocalOf
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.Tab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

val LocalRepo = staticCompositionLocalOf<ApolloRepository> { error("No ApolloRepository provided") }
val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No Navigator provided") }
val LocalSnackbar = staticCompositionLocalOf { AppSnackbar() }
val LocalUnsupported = staticCompositionLocalOf { UnsupportedHandler() }
val LocalAuthActions = staticCompositionLocalOf { AuthActions() }

interface Navigator {
    fun go(route: Route)
    fun back()

    /** Leaves every page on top of the tabs. */
    fun backToTabs() = back()
    fun replaceWith(route: Route)
    fun selectTab(tab: Tab)
}

class AppSnackbar(
    /** Also shown by windows of their own, such as [dev.blahaj.apollo.ui.profile.ProfileCard], which would cover the message. */
    val hostState: SnackbarHostState? = null,
    private val scope: CoroutineScope? = null,
) {
    fun show(message: String, action: String? = null, onAction: (() -> Unit)? = null) {
        val state = hostState ?: return
        val job = scope ?: return
        job.launch {
            val result = state.showSnackbar(
                message = message,
                actionLabel = action,
                withDismissAction = false,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }
}

class UnsupportedHandler(
    private val onShow: (feature: String, body: String, altLabel: String?, onAlt: (() -> Unit)?) -> Unit = { _, _, _, _ -> },
) {
    fun show(feature: String, body: String, altLabel: String? = null, onAlt: (() -> Unit)? = null) {
        onShow(feature, body, altLabel, onAlt)
    }
}

class AuthActions(
    val signOut: () -> Unit = {},
    val deleteAccount: suspend () -> Result<Unit> = { Result.success(Unit) },
    val exitDemo: () -> Unit = {},
)
