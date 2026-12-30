package dev.blahaj.apollo.ui.nav

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import dev.blahaj.apollo.ui.theme.reducedMotion

val LocalSharedScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

internal val LocalAnimatedScope = staticCompositionLocalOf<AnimatedContentScope?> { null }

@Composable
internal fun ProvideNavAnimatedScope(content: @Composable () -> Unit) {
    val scope = LocalNavAnimatedContentScope.current
    CompositionLocalProvider(LocalAnimatedScope provides scope, content = content)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.apolloSharedBounds(key: Any): Modifier {
    val scope = LocalSharedScope.current ?: return this
    if (reducedMotion()) return this
    val animated = LocalAnimatedScope.current ?: return this
    return with(scope) {
        this@apolloSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animated,
        )
    }
}
