package dev.blahaj.apollo.ui.profile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.Navigator
import dev.blahaj.apollo.ui.components.AppSnackbarHost
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.Tab
import kotlinx.coroutines.launch

/** Someone's whole profile on a card over what is on screen (IMG_0214). Anything opened from it closes the card. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileCard(userId: String, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val navigator = LocalNavigator.current
    val statusBar = WindowInsets.statusBars.getTop(LocalDensity.current)
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    fun close() {
        scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
    }
    val fromCard = remember(navigator) {
        object : Navigator {
            override fun back() = close()
            override fun go(route: Route) = leave { navigator.go(route) }
            override fun backToTabs() = leave { navigator.backToTabs() }
            override fun replaceWith(route: Route) = leave { navigator.replaceWith(route) }
            override fun selectTab(tab: Tab) = leave { navigator.selectTab(tab) }

            private fun leave(move: () -> Unit) {
                close()
                move()
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = scheme.surface,
        contentColor = scheme.onSurface,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
        properties = ModalBottomSheetProperties(
            isAppearanceLightStatusBars = false,
            isAppearanceLightNavigationBars = scheme.surface.luminance() > 0.5f,
        ),
    ) {
        Box(
            modifier = Modifier.layout { measurable, constraints ->
                // Everything below the status bar.
                val height = (constraints.maxHeight - statusBar).coerceAtLeast(0)
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
        ) {
            CompositionLocalProvider(LocalNavigator provides fromCard) { ProfileScreen(userId, isCard = true) }
            LocalSnackbar.current.hostState?.let { host ->
                AppSnackbarHost(host, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
            }
        }
    }
}
