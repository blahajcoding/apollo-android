package dev.blahaj.apollo.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ui.theme.Space

/** How the app fills its window. The default is a phone. */
@Immutable
data class AppLayout(
    /** Tabs sit in a rail at the side instead of the floating toolbar. */
    val rail: Boolean = false,
    /** Pages open next to the tabs instead of over them. */
    val twoPane: Boolean = false,
    /** A half-folded or missing strip from top to bottom that no pane may cross, in window pixels. */
    val hinge: Rect? = null,
    /** The fold of a device standing half open on a table, in window pixels. What you look at goes above it, what you touch below. */
    val tabletop: Rect? = null,
)

/** Phones stay below this in one direction, also when turned sideways. */
private val RAIL_MIN_WIDTH = 600.dp
private val RAIL_MIN_HEIGHT = 480.dp
private val TWO_PANE_MIN_WIDTH = 840.dp

internal fun appLayout(window: DpSize, hinge: Rect? = null, tabletop: Rect? = null): AppLayout {
    val roomy = window.width >= RAIL_MIN_WIDTH && window.height >= RAIL_MIN_HEIGHT
    return AppLayout(
        // Half of a small foldable has no width to spare for a rail, but the toolbar fits below the list.
        rail = roomy && (hinge == null || window.width >= TWO_PANE_MIN_WIDTH),
        twoPane = roomy && (window.width >= TWO_PANE_MIN_WIDTH || hinge != null),
        hinge = hinge.takeIf { roomy },
        tabletop = tabletop,
    )
}

@Composable
internal fun rememberAppLayout(): AppLayout {
    val posture = currentWindowAdaptiveInfoV2().windowPosture
    return appLayout(
        window = LocalWindowInfo.current.containerDpSize,
        hinge = posture.hingeList.firstOrNull { it.isVertical && it.isSeparating }?.bounds,
        tabletop = if (posture.isTabletop) posture.hingeList.firstOrNull { !it.isVertical }?.bounds else null,
    )
}

val LocalAppLayout = compositionLocalOf { AppLayout() }

/** What the back button of a page does for it. */
enum class PaneBack {
    /** Goes back to the page it covers. */
    Back,

    /** Closes the pane next to the tabs. */
    Close,

    /** Nothing: the list it was opened from is right next to it. */
    Hidden,
}

val LocalPaneBack = compositionLocalOf { PaneBack.Back }

/** The page open next to the tabs, so the row that opened it can be marked. */
val LocalOpenPage = compositionLocalOf<Route?> { null }

/** True when something else is next to this page, so the status bar isn't its own to colour. */
val LocalBesideOthers = compositionLocalOf { false }

/** Keeps a page that draws a picture behind the status bar below it while that bar is shared with others. */
@Composable
internal fun BelowStatusBar(content: @Composable () -> Unit) {
    val shared = LocalBesideOthers.current
    Box(if (shared) Modifier.background(MaterialTheme.colorScheme.surface).statusBarsPadding() else Modifier) { content() }
}

private val READABLE_WIDTH = 640.dp

private val LocalPageInset = compositionLocalOf { 0.dp }

/** Space at both sides that keeps lists and forms from stretching across a wide page. 0 on phones. */
val pageInset: Dp
    @Composable @ReadOnlyComposable
    get() = LocalPageInset.current

/** Measures the page, so that [pageInset] is right for the space it really has and not for the whole window. */
@Composable
internal fun PageWidth(content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val inset = ((maxWidth - READABLE_WIDTH) / 2).coerceAtLeast(0.dp)
        CompositionLocalProvider(LocalPageInset provides inset, content = content)
    }
}

/** Padding for a list that is as wide as the page. */
@Composable
@ReadOnlyComposable
fun pagePadding(bottom: Dp): PaddingValues = PaddingValues(start = pageInset, end = pageInset, bottom = bottom)

/** Space below a list for the floating toolbar, which isn't there next to a rail. */
val toolbarClearance: Dp
    @Composable @ReadOnlyComposable
    get() = if (LocalAppLayout.current.rail) Space.xxl else Space.toolbarClearance

/** As many columns of at least [minSize] as fit, but never fewer than [atLeast]. */
internal data class ColumnsThatFit(val minSize: Dp, val atLeast: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = ((availableSize + spacing) / (minSize.roundToPx() + spacing)).coerceAtLeast(atLeast)
        val space = availableSize - spacing * (count - 1)
        return List(count) { space / count + if (it < space % count) 1 else 0 }
    }
}

/** All of the window, or the upright half of a device standing half open. For pages that fill the window. */
@Composable
fun Modifier.aboveFold(): Modifier {
    val fold = LocalAppLayout.current.tabletop ?: return fillMaxSize()
    return fillMaxWidth().height(with(LocalDensity.current) { fold.top.toDp() })
}

/** On a device standing half open, all of the half that lies flat. No effect otherwise. */
@Composable
fun Modifier.belowFold(): Modifier {
    val fold = LocalAppLayout.current.tabletop ?: return this
    val window = LocalWindowInfo.current.containerDpSize
    return height(window.height - with(LocalDensity.current) { fold.bottom.toDp() })
}
