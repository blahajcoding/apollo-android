package dev.blahaj.apollo.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle

internal val LocalTextSize = staticCompositionLocalOf { 1f }

/** How much larger than designed text is, by the setting in Android and the one in the app together. */
@Composable
@ReadOnlyComposable
fun textScale(): Float = LocalDensity.current.fontScale * LocalTextSize.current

/** All text of the app in another size. Part of the theme and not of the density, which dialogs and sheets would reset. */
internal fun Typography.scaled(by: Float): Typography {
    if (by == 1f) return this
    fun TextStyle.s() = copy(fontSize = fontSize * by, lineHeight = lineHeight * by)
    return Typography(
        displayLarge = displayLarge.s(),
        displayMedium = displayMedium.s(),
        displaySmall = displaySmall.s(),
        headlineLarge = headlineLarge.s(),
        headlineMedium = headlineMedium.s(),
        headlineSmall = headlineSmall.s(),
        titleLarge = titleLarge.s(),
        titleMedium = titleMedium.s(),
        titleSmall = titleSmall.s(),
        bodyLarge = bodyLarge.s(),
        bodyMedium = bodyMedium.s(),
        bodySmall = bodySmall.s(),
        labelLarge = labelLarge.s(),
        labelMedium = labelMedium.s(),
        labelSmall = labelSmall.s(),
        displayLargeEmphasized = displayLargeEmphasized.s(),
        displayMediumEmphasized = displayMediumEmphasized.s(),
        displaySmallEmphasized = displaySmallEmphasized.s(),
        headlineLargeEmphasized = headlineLargeEmphasized.s(),
        headlineMediumEmphasized = headlineMediumEmphasized.s(),
        headlineSmallEmphasized = headlineSmallEmphasized.s(),
        titleLargeEmphasized = titleLargeEmphasized.s(),
        titleMediumEmphasized = titleMediumEmphasized.s(),
        titleSmallEmphasized = titleSmallEmphasized.s(),
        bodyLargeEmphasized = bodyLargeEmphasized.s(),
        bodyMediumEmphasized = bodyMediumEmphasized.s(),
        bodySmallEmphasized = bodySmallEmphasized.s(),
        labelLargeEmphasized = labelLargeEmphasized.s(),
        labelMediumEmphasized = labelMediumEmphasized.s(),
        labelSmallEmphasized = labelSmallEmphasized.s(),
    )
}
