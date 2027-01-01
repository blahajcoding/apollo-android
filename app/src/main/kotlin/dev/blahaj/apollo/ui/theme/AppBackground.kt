package dev.blahaj.apollo.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import java.time.LocalDate
import java.time.Month
import kotlin.math.cos
import kotlin.math.sin

/** What the app is drawn on. [hue] is an OKLCH angle; the accent's own neutrals keep their lightness, so text stays as readable. */
enum class AppBackground(val label: String, private val hue: Double? = null, private val strength: Double = 1.0) {
    Accent("Default"),
    Pure("Pure"),
    Midnight("Midnight", 265.0),
    Lagoon("Lagoon", 205.0),
    Forest("Forest", 150.0),
    Coffee("Coffee", 65.0),
    Wine("Wine", 15.0),
    Plum("Plum", 325.0),

    /** With fireworks, around the turn of the year only. */
    NewYear("New Year", 285.0, 1.4),
    ;

    fun isOffered(today: LocalDate): Boolean = this != NewYear ||
        (today.month == Month.DECEMBER && today.dayOfMonth >= 27) || (today.month == Month.JANUARY && today.dayOfMonth <= 10)

    internal fun applyTo(scheme: ColorScheme, dark: Boolean): ColorScheme {
        if (this == Accent) return scheme
        val page = if (this == Pure) { _: Color -> if (dark) Color.Black else Color.White } else { color: Color -> tint(color, dark) }
        val raised = { color: Color -> tint(color, dark) }
        return scheme.copy(
            background = page(scheme.background),
            surface = page(scheme.surface),
            surfaceDim = page(scheme.surfaceDim),
            surfaceBright = raised(scheme.surfaceBright),
            surfaceContainerLowest = page(scheme.surfaceContainerLowest),
            surfaceContainerLow = raised(scheme.surfaceContainerLow),
            surfaceContainer = raised(scheme.surfaceContainer),
            surfaceContainerHigh = raised(scheme.surfaceContainerHigh),
            surfaceContainerHighest = raised(scheme.surfaceContainerHighest),
            surfaceVariant = raised(scheme.surfaceVariant),
            outlineVariant = raised(scheme.outlineVariant),
        )
    }

    private fun tint(color: Color, dark: Boolean): Color {
        val lab = color.convert(ColorSpaces.Oklab)
        if (hue == null) return Color(if (dark) lab.red * 0.82f else lab.red, 0f, 0f, 1f, ColorSpaces.Oklab).convert(ColorSpaces.Srgb)
        val chroma = strength * if (dark) 0.04 else 0.025
        val angle = Math.toRadians(hue)
        return Color(lab.red, (chroma * cos(angle)).toFloat(), (chroma * sin(angle)).toFloat(), 1f, ColorSpaces.Oklab).convert(ColorSpaces.Srgb)
    }

    companion object {
        /** The one called [name], or the default when it isn't known or its time is over. */
        fun named(name: String, today: LocalDate): AppBackground = entries.firstOrNull { it.name == name && it.isOffered(today) } ?: Accent
    }
}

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
