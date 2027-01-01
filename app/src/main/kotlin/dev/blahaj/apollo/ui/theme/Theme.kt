package dev.blahaj.apollo.ui.theme

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

val LocalExtendedColors = staticCompositionLocalOf { ExtendedDark }

/** True when the system animator duration scale is 0 (animations off). */
@Composable
fun reducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

@Composable
private fun Color.animated(spec: FiniteAnimationSpec<Color>): Color =
    animateColorAsState(targetValue = this, animationSpec = spec, label = "themeColorRole").value

@Composable
private fun animateScheme(target: ColorScheme, spec: FiniteAnimationSpec<Color>): ColorScheme =
    target.copy(
        primary = target.primary.animated(spec),
        onPrimary = target.onPrimary.animated(spec),
        primaryContainer = target.primaryContainer.animated(spec),
        onPrimaryContainer = target.onPrimaryContainer.animated(spec),
        inversePrimary = target.inversePrimary.animated(spec),
        secondary = target.secondary.animated(spec),
        onSecondary = target.onSecondary.animated(spec),
        secondaryContainer = target.secondaryContainer.animated(spec),
        onSecondaryContainer = target.onSecondaryContainer.animated(spec),
        tertiary = target.tertiary.animated(spec),
        onTertiary = target.onTertiary.animated(spec),
        tertiaryContainer = target.tertiaryContainer.animated(spec),
        onTertiaryContainer = target.onTertiaryContainer.animated(spec),
        background = target.background.animated(spec),
        onBackground = target.onBackground.animated(spec),
        surface = target.surface.animated(spec),
        onSurface = target.onSurface.animated(spec),
        surfaceVariant = target.surfaceVariant.animated(spec),
        onSurfaceVariant = target.onSurfaceVariant.animated(spec),
        surfaceTint = target.surfaceTint.animated(spec),
        inverseSurface = target.inverseSurface.animated(spec),
        inverseOnSurface = target.inverseOnSurface.animated(spec),
        error = target.error.animated(spec),
        onError = target.onError.animated(spec),
        errorContainer = target.errorContainer.animated(spec),
        onErrorContainer = target.onErrorContainer.animated(spec),
        outline = target.outline.animated(spec),
        outlineVariant = target.outlineVariant.animated(spec),
        scrim = target.scrim.animated(spec),
        surfaceBright = target.surfaceBright.animated(spec),
        surfaceDim = target.surfaceDim.animated(spec),
        surfaceContainer = target.surfaceContainer.animated(spec),
        surfaceContainerHigh = target.surfaceContainerHigh.animated(spec),
        surfaceContainerHighest = target.surfaceContainerHighest.animated(spec),
        surfaceContainerLow = target.surfaceContainerLow.animated(spec),
        surfaceContainerLowest = target.surfaceContainerLowest.animated(spec),
        primaryFixed = target.primaryFixed.animated(spec),
        primaryFixedDim = target.primaryFixedDim.animated(spec),
        onPrimaryFixed = target.onPrimaryFixed.animated(spec),
        onPrimaryFixedVariant = target.onPrimaryFixedVariant.animated(spec),
        secondaryFixed = target.secondaryFixed.animated(spec),
        secondaryFixedDim = target.secondaryFixedDim.animated(spec),
        onSecondaryFixed = target.onSecondaryFixed.animated(spec),
        onSecondaryFixedVariant = target.onSecondaryFixedVariant.animated(spec),
        tertiaryFixed = target.tertiaryFixed.animated(spec),
        tertiaryFixedDim = target.tertiaryFixedDim.animated(spec),
        onTertiaryFixed = target.onTertiaryFixed.animated(spec),
        onTertiaryFixedVariant = target.onTertiaryFixedVariant.animated(spec),
    )

@Composable
private fun animateExtended(target: ApolloExtendedColors, spec: FiniteAnimationSpec<Color>): ApolloExtendedColors =
    ApolloExtendedColors(
        storyUnseen = target.storyUnseen.animated(spec),
        storySeen = target.storySeen.animated(spec),
        presence = target.presence.animated(spec),
        verified = target.verified.animated(spec),
        upvote = target.upvote.animated(spec),
        downvote = target.downvote.animated(spec),
    )

@Composable
fun ApolloTheme(
    accent: ApolloAccent = ApolloAccent.Mono,
    dark: Boolean = isSystemInDarkTheme(),
    background: AppBackground = AppBackground.Accent,
    textSize: Float = 1f,
    content: @Composable () -> Unit,
) {
    ThemedSystemBars(dark)
    val context = LocalContext.current
    val reduced = reducedMotion()
    val motion = if (reduced) MotionScheme.standard() else MotionScheme.expressive()
    val spec: FiniteAnimationSpec<Color> = if (reduced) snap() else motion.defaultEffectsSpec()
    val base: ColorScheme = apolloColorScheme(accent, dark)
        ?: if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val targetScheme = remember(base, background, dark) { background.applyTo(base, dark) }
    val typography = remember(textSize) { ApolloTypography.scaled(textSize) }
    val scheme = animateScheme(targetScheme, spec)
    val extended = animateExtended(if (dark) ExtendedDark else ExtendedLight, spec)
    CompositionLocalProvider(LocalExtendedColors provides extended, LocalFireworks provides (background == AppBackground.NewYear), LocalTextSize provides textSize) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = motion,
            shapes = ApolloShapes,
            typography = typography,
        ) {
            // Screens draw straight on the window, not in a Surface; without this their text would be black in dark theme.
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
        }
    }
}
