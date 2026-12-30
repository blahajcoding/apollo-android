package dev.blahaj.apollo.ui.nav

import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.ui.draw.drawBehind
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

/** How far past the pulled position the leaving tab slides while it fades out, as a fraction of the width. */
private const val TAB_EXIT_SHIFT = 0.12f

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

/** The tab a committed back leaves behind, drawn on top of the tab it returns to while it slides away. */
private class TabExit(val leaving: Tab, val revealed: Tab, val direction: Float, val dragY: Float)

/**
 * Hosts the top-level tabs with predictive back animations when going back after switching tabs.
 * Tabs stay in a single keyed container backed by a [rememberSaveableStateHolder] so starting,
 * cancelling, or committing a back gesture never resets the active tab's scroll or input state.
 *
 * When a back is committed (gesture released, or a back button press), the pulled tab keeps moving
 * from wherever the gesture left it: it finishes the pull, the history pops, and then it slides a
 * little further and fades out over the tab it returns to. Nothing jumps or cuts.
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
    val backProgress = remember { Animatable(0f) }
    val exitProgress = remember { Animatable(0f) }
    val switchAlpha = remember { Animatable(1f) }
    var lastTab by remember { mutableStateOf(currentTab) }
    var direction by remember { mutableFloatStateOf(1f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var activeGesture by remember { mutableStateOf(false) }
    var exit by remember { mutableStateOf<TabExit?>(null) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    // Runs on the host's own scope, so it keeps going even if the back handler is torn down after the commit.
    fun commitBack(outgoing: Tab, incoming: Tab) {
        if (settleJob?.isActive == true) return
        settleJob = scope.launch {
            try {
                if (!reduced) {
                    backProgress.animateTo(1f, motion.defaultSpatialSpec())
                } else {
                    backProgress.snapTo(1f)
                }
                exit = TabExit(leaving = outgoing, revealed = incoming, direction = direction, dragY = dragY)
                exitProgress.snapTo(0f)
                currentOnPopTab()
                exitProgress.animateTo(1f, if (reduced) motion.defaultEffectsSpec() else motion.defaultSpatialSpec())
            } finally {
                exit = null
                backProgress.snapTo(0f)
                exitProgress.snapTo(0f)
                activeGesture = false
                dragY = 0f
            }
        }
    }

    LaunchedEffect(currentTab) {
        val changedByBack = lastTab != currentTab && (exit != null || backProgress.value > 0.5f)
        lastTab = currentTab
        if (changedByBack || reduced) {
            switchAlpha.snapTo(1f)
        } else {
            switchAlpha.snapTo(0.86f)
            switchAlpha.animateTo(1f, motion.fastEffectsSpec())
        }
    }

    // Stays enabled while a committed back settles, so a back press then doesn't fall through and close the app.
    val canGoBack = enabled && (previousTab != null || exit != null)

    PredictiveBackHandler(enabled = canGoBack) { events ->
        // A cancelled gesture may still be springing back; finish that before following the new one.
        if (exit != null || settleJob?.isActive == true) {
            events.collect { }
            return@PredictiveBackHandler
        }
        activeGesture = true
        val outgoing = currentTab
        val incoming = previousTab
        var startY = Float.NaN
        try {
            events.collect { event ->
                if (startY.isNaN()) startY = event.touchY
                direction = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                dragY = event.touchY - startY
                val target = TabBackEase.transform(event.progress.coerceIn(0f, 1f))
                backProgress.snapTo(target)
            }
            if (incoming != null) commitBack(outgoing, incoming)
        } catch (cancelled: CancellationException) {
            settleJob = scope.launch {
                backProgress.animateTo(0f, if (reduced) snap() else motion.defaultSpatialSpec())
                activeGesture = false
                dragY = 0f
            }
            throw cancelled
        }
    }

    val progress = backProgress.value
    val leaving = exit
    val showingPeek = leaving == null && (activeGesture || progress > 0.001f) && previousTab != null
    val underTab: Tab? = when {
        leaving != null -> currentTab
        showingPeek -> previousTab
        else -> null
    }
    val topTab: Tab = leaving?.leaving ?: currentTab
    val visibleTabs = if (underTab != null && underTab != topTab) listOf(underTab, topTab) else listOf(topTab)

    Box(modifier = modifier.fillMaxSize().background(surface)) {
        visibleTabs.forEach { tab ->
            val isUnder = underTab != null && tab == underTab && tab != topTab
            val isTop = tab == topTab
            key(tab) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(surface)
                        .graphicsLayer {
                            if (isUnder) {
                                if (!reduced) {
                                    val behind = (1f - progress).coerceIn(0f, 1f)
                                    val scale = lerp(0.95f, 1f, progress)
                                    scaleX = scale
                                    scaleY = scale
                                    val dir = leaving?.direction ?: direction
                                    translationX = -dir * behind * size.width * TAB_BEHIND_SHIFT
                                }
                            } else if (isTop && (showingPeek || leaving != null)) {
                                val exitAmount = if (leaving != null) exitProgress.value else 0f
                                val dir = leaving?.direction ?: direction
                                val pullY = leaving?.dragY ?: dragY
                                if (reduced) {
                                    alpha = (1f - exitAmount).coerceIn(0f, 1f)
                                } else {
                                    val scale = lerp(1f, TAB_PULLED_SCALE, progress)
                                    val corner = lerp(
                                        0f,
                                        deviceCorner.coerceAtLeast(28.dp.toPx()),
                                        (progress * 4f).coerceIn(0f, 1f),
                                    )
                                    translationX = dir * (progress * TAB_PULLED_SHIFT + exitAmount * TAB_EXIT_SHIFT) * size.width
                                    translationY = progress * (pullY / size.height).coerceIn(-1f, 1f) * size.height * 0.05f
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = (1f - exitAmount).coerceIn(0f, 1f)
                                    clip = true
                                    shape = GenericShape { sz, _ ->
                                        addRoundRect(RoundRect(0f, 0f, sz.width, sz.height, CornerRadius(corner)))
                                    }
                                }
                            } else if (isTop) {
                                alpha = switchAlpha.value
                            }
                        }
                        .then(
                            if (isUnder) {
                                Modifier.drawBehind {
                                    val scrim = if (leaving != null) {
                                        (1f - exitProgress.value) * 0.14f
                                    } else {
                                        (1f - progress) * 0.14f
                                    }
                                    drawRect(Color.Black.copy(alpha = scrim.coerceIn(0f, 0.14f)))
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
