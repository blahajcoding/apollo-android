package dev.blahaj.apollo.ui.nav

import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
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

private val TabBackEase = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
private const val TAB_PULLED_SCALE = 0.90f
private const val TAB_BEHIND_SHIFT = 0.04f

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

/**
 * Hosts the top-level tabs with predictive back animations when going back after switching tabs.
 * During a back gesture, the previous tab in [history] is revealed underneath while the current tab
 * scales, rounds its corners, and shifts with the gesture just like [PageStack].
 */
@Composable
fun TabBackHost(
    history: List<Tab>,
    enabled: Boolean,
    onPopTab: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Tab) -> Unit,
) {
    val currentTab = history.lastOrNull() ?: Tab.Chats
    val previousTab = if (history.size > 1) history[history.lastIndex - 1] else null
    val canGoBack = enabled && previousTab != null
    val reduced = reducedMotion()
    val motion = MaterialTheme.motionScheme
    val surface = MaterialTheme.colorScheme.surface
    val view = LocalView.current
    val deviceCorner = remember(view) {
        view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
    }

    val scope = rememberCoroutineScope()
    val backProgress = remember { Animatable(0f) }
    var direction by remember { mutableFloatStateOf(1f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var activeGesture by remember { mutableStateOf(false) }

    PredictiveBackHandler(enabled = canGoBack) { events ->
        activeGesture = true
        var startY = Float.NaN
        try {
            events.collect { event ->
                if (startY.isNaN()) startY = event.touchY
                direction = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                dragY = event.touchY - startY
                val target = TabBackEase.transform(event.progress.coerceIn(0f, 1f))
                backProgress.snapTo(target)
            }
            if (!reduced) {
                backProgress.animateTo(1f, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium))
            }
            onPopTab()
            backProgress.snapTo(0f)
        } catch (cancelled: CancellationException) {
            scope.launch {
                backProgress.animateTo(0f, if (reduced) snap() else spring(stiffness = Spring.StiffnessMediumLow))
            }
            throw cancelled
        } finally {
            activeGesture = false
            dragY = 0f
        }
    }

    val progress = backProgress.value
    val showingPeek = (activeGesture || progress > 0.001f) && previousTab != null

    Box(modifier = modifier.fillMaxSize()) {
        if (showingPeek) {
            // Previous tab revealed underneath during predictive back.
            key(previousTab) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(surface)
                        .graphicsLayer {
                            if (!reduced) {
                                val behind = (1f - progress).coerceIn(0f, 1f)
                                val scale = lerp(0.95f, 1f, progress)
                                scaleX = scale
                                scaleY = scale
                                translationX = -direction * behind * size.width * TAB_BEHIND_SHIFT
                            }
                        },
                ) {
                    content(previousTab)
                }
            }
            // Scrim that clears as the user pulls back.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(Color.Black.copy(alpha = ((1f - progress) * 0.14f).coerceIn(0f, 0.14f)))
                    },
            )
            // Current tab being pulled back.
            key(currentTab) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (reduced) {
                                alpha = (1f - progress).coerceIn(0f, 1f)
                            } else {
                                val scale = lerp(1f, TAB_PULLED_SCALE, progress)
                                val corner = lerp(
                                    0f,
                                    deviceCorner.coerceAtLeast(28.dp.toPx()),
                                    (progress * 4f).coerceIn(0f, 1f),
                                )
                                translationX = direction * progress * size.width * 0.18f
                                translationY = progress * (dragY / size.height).coerceIn(-1f, 1f) * size.height * 0.05f
                                scaleX = scale
                                scaleY = scale
                                alpha = lerp(1f, 0.85f, (progress - 0.6f).coerceAtLeast(0f) / 0.4f)
                                clip = true
                                shape = GenericShape { sz, _ ->
                                    addRoundRect(RoundRect(0f, 0f, sz.width, sz.height, CornerRadius(corner)))
                                }
                            }
                        }
                        .background(surface),
                ) {
                    content(currentTab)
                }
            }
        } else {
            Crossfade(
                targetState = currentTab,
                animationSpec = motion.defaultEffectsSpec(),
                label = "tabCrossfade",
            ) { tab ->
                Box(modifier = Modifier.fillMaxSize()) {
                    content(tab)
                }
            }
        }
    }
}
