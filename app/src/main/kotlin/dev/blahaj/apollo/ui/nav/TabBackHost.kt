package dev.blahaj.apollo.ui.nav

import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.blahaj.apollo.ui.theme.reducedMotion
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val TabBackEase = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
private const val TAB_PULLED_SCALE = 0.90f
private const val TAB_BEHIND_SHIFT = 0.04f

/** Where the pulled tab sits, as a fraction of the width, once the back gesture is complete. */
private const val TAB_PULLED_SHIFT = 0.18f

/** Updates [history] when switching to [tab]. [Tab.Chats] is the root tab. */
fun pushTabHistory(history: List<Tab>, tab: Tab): List<Tab> {
    if (tab == Tab.Chats) return listOf(Tab.Chats)
    val base = if (history.isEmpty()) listOf(Tab.Chats) else history
    if (base.last() == tab) return base
    return base.filterNot { it == tab } + tab
}

/** Pops the top tab from [history], never dropping below [Tab.Chats]. */
fun popTabHistory(history: List<Tab>): List<Tab> =
    if (history.size > 1) history.dropLast(1) else listOf(Tab.Chats)

/** The tab a back leaves, still fading from where the gesture let go of it. [pull] is how far that was. */
private class TabExit(val leaving: Tab, val pull: Float, val direction: Float, val dragY: Float)

/**
 * Hosts the top-level tabs with predictive back animations when going back after switching tabs.
 * Tabs stay in a single keyed container backed by a [rememberSaveableStateHolder] so starting,
 * cancelling, or committing a back gesture never resets the active tab's scroll or input state.
 *
 * The gesture pulls the tab aside and shows the one behind it. Letting go, or pressing back, switches
 * right away: nothing waits for an animation, the tab that was left only fades out quickly.
 */
@Composable
fun TabBackHost(
    history: List<Tab>,
    enabled: Boolean,
    onPopTab: () -> Unit,
    modifier: Modifier = Modifier,
    stateHolder: SaveableStateHolder = rememberSaveableStateHolder(),
    content: @Composable (Tab) -> Unit,
) {
    val currentTab = history.lastOrNull() ?: Tab.Chats
    val previousTab = if (history.size > 1) history[history.lastIndex - 1] else null
    val reduced = reducedMotion()
    val motion = MaterialTheme.motionScheme
    val surface = MaterialTheme.colorScheme.surface
    val view = LocalView.current
    val deviceCorner = remember(view) {
        view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
    }

    val scope = rememberCoroutineScope()
    val currentOnPopTab by rememberUpdatedState(onPopTab)
    val switchAlpha = remember { Animatable(1f) }
    var lastTab by remember { mutableStateOf(currentTab) }
    var pull by remember { mutableFloatStateOf(0f) }
    var direction by remember { mutableFloatStateOf(1f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var activeGesture by remember { mutableStateOf(false) }
    var exit by remember { mutableStateOf<TabExit?>(null) }
    var exitProgress by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    fun commitBack(outgoing: Tab) {
        val left = TabExit(leaving = outgoing, pull = pull, direction = direction, dragY = dragY)
        exitProgress = 0f
        exit = left
        pull = 0f
        activeGesture = false
        currentOnPopTab()
        // On the host's own scope, so it keeps going even if the back handler is torn down after the switch.
        settleJob = scope.launch {
            try {
                animate(0f, 1f, animationSpec = motion.fastEffectsSpec()) { value, _ -> exitProgress = value }
            } finally {
                if (exit === left) exit = null
            }
        }
    }

    LaunchedEffect(currentTab) {
        val changedByBack = lastTab != currentTab && exit != null
        lastTab = currentTab
        if (changedByBack || reduced) {
            switchAlpha.snapTo(1f)
        } else {
            switchAlpha.snapTo(0.86f)
            switchAlpha.animateTo(1f, motion.fastEffectsSpec())
        }
    }

    // Stays enabled while the left tab fades, so a hasty second back press doesn't fall through and close the app.
    val canGoBack = enabled && (previousTab != null || exit != null)

    PredictiveBackHandler(enabled = canGoBack) { events ->
        if (previousTab == null) {
            events.collect { }
            return@PredictiveBackHandler
        }
        // A new gesture takes over from whatever the last one left moving.
        settleJob?.cancel()
        exit = null
        activeGesture = true
        val outgoing = currentTab
        val from = pull
        var startY = Float.NaN
        try {
            events.collect { event ->
                if (startY.isNaN()) startY = event.touchY
                direction = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                dragY = event.touchY - startY
                pull = lerp(from, 1f, TabBackEase.transform(event.progress.coerceIn(0f, 1f)))
            }
            commitBack(outgoing)
        } catch (cancelled: CancellationException) {
            settleJob = scope.launch {
                animate(pull, 0f, animationSpec = if (reduced) snap() else motion.defaultSpatialSpec()) { value, _ -> pull = value }
                activeGesture = false
                dragY = 0f
            }
            throw cancelled
        }
    }

    // Tapping the tab that is still fading brings it back at once.
    val leaving = exit?.takeIf { it.leaving != currentTab }
    val showingPeek = leaving == null && previousTab != null && (activeGesture || pull > 0.001f)
    val underTab: Tab? = when {
        leaving != null -> currentTab
        showingPeek -> previousTab
        else -> null
    }
    val topTab: Tab = leaving?.leaving ?: currentTab

    /** 0 while the tab behind is as far back as it goes, 1 once it is in place. */
    fun arrived(): Float = (if (leaving != null) lerp(leaving.pull, 1f, exitProgress) else pull).coerceIn(0f, 1f)

    Box(modifier = modifier.fillMaxSize().background(surface)) {
        listOfNotNull(underTab, topTab).forEach { tab ->
            val isUnder = tab != topTab
            key(tab) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (isUnder) {
                                if (!reduced) {
                                    val scale = lerp(0.95f, 1f, arrived())
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = -(leaving?.direction ?: direction) * (1f - arrived()) * size.width * TAB_BEHIND_SHIFT
                                }
                            } else if (leaving != null || showingPeek) {
                                if (leaving != null) alpha = (1f - exitProgress).coerceIn(0f, 1f)
                                if (!reduced) {
                                    val pulled = leaving?.pull ?: pull
                                    val scale = lerp(1f, TAB_PULLED_SCALE, pulled)
                                    val corner = lerp(
                                        0f,
                                        deviceCorner.coerceAtLeast(28.dp.toPx()),
                                        (pulled * 4f).coerceIn(0f, 1f),
                                    )
                                    translationX = (leaving?.direction ?: direction) * pulled * TAB_PULLED_SHIFT * size.width
                                    translationY = pulled * ((leaving?.dragY ?: dragY) / size.height).coerceIn(-1f, 1f) * size.height * 0.05f
                                    scaleX = scale
                                    scaleY = scale
                                    clip = true
                                    shape = GenericShape { sz, _ ->
                                        addRoundRect(RoundRect(0f, 0f, sz.width, sz.height, CornerRadius(corner)))
                                    }
                                }
                            } else {
                                alpha = switchAlpha.value
                            }
                        }
                        // Inside the layer: it has to move with the tab, or it hides the one behind.
                        .background(surface)
                        .then(
                            if (isUnder) {
                                Modifier.drawWithContent {
                                    drawContent()
                                    drawRect(Color.Black, alpha = (1f - arrived()) * 0.14f)
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    stateHolder.SaveableStateProvider(tab) {
                        content(tab)
                    }
                }
            }
        }
    }
}
