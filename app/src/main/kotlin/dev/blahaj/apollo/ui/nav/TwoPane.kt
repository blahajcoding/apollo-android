package dev.blahaj.apollo.ui.nav

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.theme.reducedMotion
import kotlin.math.roundToInt

/** Pages that fill the window on every device: photos, videos and what makes them. */
internal val Route.fillsWindow: Boolean
    get() = when (this) {
        is Route.StoryViewer, Route.Camera, Route.TextStory, is Route.PhotoEditor, is Route.ChatVideo -> true
        else -> false
    }

/** A back stack divided over the window. Positions stay those in the whole stack, so a page keeps its state when it moves between the two. */
internal data class PaneStacks(
    /** Next to the tabs. */
    val pane: List<IndexedValue<Route>>,
    /** Over everything, the tabs first. */
    val window: List<IndexedValue<Route>>,
)

internal fun paneStacks(stack: List<Route>, twoPane: Boolean): PaneStacks {
    val all = stack.withIndex().toList()
    if (!twoPane || all.isEmpty()) return PaneStacks(emptyList(), all)
    val pane = all.drop(1).takeWhile { !it.value.fillsWindow }
    return PaneStacks(pane, all.take(1) + all.drop(1 + pane.size))
}

/** What a page opened from the tabs leaves of [stack]: it takes the place of the pages already open next to them. */
internal fun openBesideTabs(stack: List<Route>, route: Route): List<Route> = when {
    stack.lastOrNull() == route -> stack
    route.fillsWindow -> stack + route
    else -> stack.take(1) + route
}

/** Events are pictures and use the whole width until one is opened. The other tabs are lists and leave room for what they open. */
internal val Tab.alwaysSplit: Boolean get() = this != Tab.Events

/** The width of the list, unless a hinge decides. */
private val LIST_WIDTH = 360.dp
private val WIDE_LIST_WIDTH = 412.dp
private val WIDE_WINDOW = 1200.dp

/** [rail] if [hasRail], then [list], then [detail] while [split]. Both panes stay clear of [hinge]. */
@Composable
internal fun TwoPane(
    split: Boolean,
    hinge: Rect?,
    hasRail: Boolean,
    rail: @Composable () -> Unit,
    list: @Composable BoxScope.() -> Unit,
    detail: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val amount by animateFloatAsState(
        targetValue = if (split) 1f else 0f,
        animationSpec = if (reducedMotion()) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "split",
    )
    val shown = split || amount > 0f
    val line = MaterialTheme.colorScheme.outlineVariant
    // The camera cutout or the system buttons at one side only concern the pane that touches that side.
    val sides = WindowInsets.safeDrawing
    val listInsets = when {
        hasRail && shown -> sides.only(WindowInsetsSides.Horizontal)
        hasRail -> sides.only(WindowInsetsSides.Start)
        shown -> sides.only(WindowInsetsSides.End)
        else -> WindowInsets()
    }
    Layout(
        contents = listOf(
            { Box { rail() } },
            { Box(Modifier.clipToBounds().consumeWindowInsets(listInsets)) { list() } },
            { if (shown) Box(Modifier.background(line)) },
            { if (shown) Box(Modifier.clipToBounds().consumeWindowInsets(sides.only(WindowInsetsSides.Start))) { detail() } },
        ),
        modifier = modifier.fillMaxSize(),
    ) { (rails, lists, gaps, details), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val railPart = rails.first().measure(Constraints(maxWidth = width, minHeight = height, maxHeight = height))
        val rest = width - railPart.width
        val hingeStart = hinge?.let { if (layoutDirection == LayoutDirection.Rtl) width - it.right else it.left }
        val listWidth = (hingeStart?.roundToInt()?.minus(railPart.width) ?: (if (width.toDp() >= WIDE_WINDOW) WIDE_LIST_WIDTH else LIST_WIDTH).roundToPx())
            .coerceIn(0, rest)
        val gapWidth = maxOf(1.dp.roundToPx(), hinge?.width?.roundToInt() ?: 0)
        val shownListWidth = lerp(rest, listWidth, amount.coerceIn(0f, 1f))
        val listPart = lists.first().measure(Constraints.fixed(shownListWidth, height))
        val gapPart = gaps.firstOrNull()?.measure(Constraints.fixed(gapWidth, height))
        val detailPart = details.firstOrNull()?.measure(Constraints.fixed((rest - listWidth - gapWidth).coerceAtLeast(0), height))
        layout(width, height) {
            railPart.placeRelative(0, 0)
            listPart.placeRelative(railPart.width, 0)
            gapPart?.placeRelative(railPart.width + shownListWidth, 0)
            detailPart?.placeRelative(railPart.width + shownListWidth + gapWidth, 0)
        }
    }
}

/** Next to the tabs while nothing is open there. */
@Composable
internal fun NothingOpen(tab: Tab) {
    val scheme = MaterialTheme.colorScheme
    val (icon, text) = when (tab) {
        Tab.Chats -> R.drawable.ic_chat_bubble to "Pick a chat to read it here"
        Tab.Search -> R.drawable.ic_search to "Pick someone to see them here"
        Tab.You -> R.drawable.ic_person to "What you open from your profile shows up here"
        // Closes together with its last page.
        Tab.Events -> return
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
    }
}
