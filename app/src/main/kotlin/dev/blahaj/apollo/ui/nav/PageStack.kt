package dev.blahaj.apollo.ui.nav

import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.blahaj.apollo.ui.theme.reducedMotion
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/** How a page arrives and leaves. */
enum class PageMotion {
    /** In from the side. */
    Slide,

    /** Up from the bottom, for pages with a close button. */
    Rise,

    /** Grows out of the thing that was tapped, or fades in when that isn't on screen. */
    Zoom,
}

/** False for a page that is under another one or on its way out. */
val LocalPageOnTop = compositionLocalOf { true }

/** A [BackHandler] that only acts while its page is the one in use, not while it slides away. */
@Composable
fun PageBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    BackHandler(enabled = enabled && LocalPageOnTop.current, onBack = onBack)
}

/** Where things that grow into a page are on screen, by key. */
class ZoomOrigins {
    internal val bounds = HashMap<String, Rect>()

    /** Set just before leaving a page to make it shrink into that place instead of sliding away. */
    var landing: String? = null
}

val LocalZoomOrigins = staticCompositionLocalOf<ZoomOrigins?> { null }

@Composable
fun Modifier.zoomOrigin(key: String): Modifier {
    val origins = LocalZoomOrigins.current ?: return this
    DisposableEffect(origins, key) { onDispose { origins.bounds.remove(key) } }
    return onGloballyPositioned { origins.bounds[key] = it.boundsInRoot() }
}

private val IndexedValue<Route>.id: String get() = "$index:$value"

/** The saved state of every open page. Shared by the stacks that draw them, so a page keeps its state when it moves from one to another. */
@Stable
internal class PageMemory(val holder: SaveableStateHolder) {
    internal val seen = HashSet<String>()
    internal val stacks = mutableListOf<PageStackState>()
    internal var open: Set<String> = emptySet()

    fun isInUse(id: String): Boolean = id in open || stacks.any { stack -> stack.pages.any { it.id == id } }

    fun forgetClosed() {
        val dropped = seen.filterNot(::isInUse)
        dropped.forEach(holder::removeState)
        seen.removeAll(dropped.toSet())
    }
}

/** [stack] is everything that is open, also what isn't drawn right now. */
@Composable
internal fun rememberPageMemory(stack: List<IndexedValue<Route>>): PageMemory {
    val holder = rememberSaveableStateHolder()
    val memory = remember(holder) { PageMemory(holder) }
    val open = stack.mapTo(HashSet()) { it.id }
    memory.open = open
    DisposableEffect(open) {
        // Pages dropped from the middle of the stack never get drawn again, so their saved state goes here.
        memory.forgetClosed()
        onDispose { }
    }
    return memory
}

@Stable
internal class Page(val id: String, val route: Route, shown: Float) {
    /** 0 = off screen, 1 = in place. */
    val shown = Animatable(shown)

    /** How far a back gesture has pulled this page, 0 to 1. Separate from [shown] so a gesture can start while the page is still arriving. */
    val back = Animatable(0f)

    /** 1 when the gesture pulls to the right, -1 to the left. */
    var direction by mutableFloatStateOf(1f)
    var dragY by mutableFloatStateOf(0f)
    var leaving by mutableStateOf(false)
    var landing by mutableStateOf<String?>(null)
}

@Stable
internal class PageStackState {
    /** Pages being drawn, lowest first: the one in use, the one under it during a movement, and any on their way out. */
    val pages = mutableStateListOf<Page>()
    private var ids: List<String> = emptyList()
    private var gesture = false

    val top: Page? get() = pages.lastOrNull { !it.leaving }

    fun sync(stack: List<IndexedValue<Route>>) {
        val newIds = stack.map { it.id }
        if (newIds == ids || stack.isEmpty()) return
        val grew = newIds.size >= ids.size
        ids = newIds
        val topId = newIds.last()
        val oldTop = top
        if (oldTop == null) {
            pages.add(Page(topId, stack.last().value, shown = 1f))
            return
        }
        if (oldTop.id == topId) return
        val existing = pages.firstOrNull { it.id == topId }
        if (grew) {
            if (existing != null) {
                pages.remove(existing)
                existing.leaving = false
                pages.add(existing)
            } else {
                pages.add(Page(topId, stack.last().value, shown = 0f))
            }
        } else {
            oldTop.leaving = true
            if (existing != null) {
                existing.leaving = false
            } else {
                pages.add(pages.indexOf(oldTop), Page(topId, stack.last().value, shown = 1f))
            }
            pages.removeAll { !it.leaving && it.id != topId }
        }
    }

    /** Puts the page a back gesture leads to under the current one. */
    fun startGesture(stack: List<IndexedValue<Route>>): Page? {
        gesture = true
        val top = top ?: return null
        if (stack.size < 2) return top
        val below = stack[stack.size - 2]
        val underId = below.id
        val under = pages.firstOrNull { it.id == underId }
        if (under == null) {
            pages.add(pages.indexOf(top), Page(underId, below.value, shown = 1f))
        } else {
            under.leaving = false
        }
        return top
    }

    fun endGesture() {
        gesture = false
    }

    /** Stops drawing whatever the page in use covers completely. */
    fun settle() {
        val top = top ?: return
        if (gesture || top.shown.value != 1f || top.back.value != 0f) return
        repeat(pages.indexOf(top)) { pages.removeAt(0) }
    }

    fun gone(page: Page) {
        if (page.leaving) pages.remove(page)
    }
}

private val BackEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
private const val SCRIM = 0.32f

/** How small a back gesture makes both the page it pulls and the one behind it. */
private const val PULLED_SCALE = 0.9f

/** How far to the side the page behind waits, as a part of the width. */
private const val BEHIND_SHIFT = 0.1f

/**
 * Shows the last page of [stack]. A back gesture pulls it aside to show the page below, and can start, stop or turn around at any moment,
 * also while a page is still moving.
 */
@Composable
internal fun PageStack(
    stack: List<IndexedValue<Route>>,
    motionFor: (Route) -> PageMotion,
    zoomKey: (Route) -> String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    memory: PageMemory = rememberPageMemory(stack),
    content: @Composable (Route) -> Unit,
) {
    val state = remember { PageStackState() }
    state.sync(stack)
    DisposableEffect(memory, state) {
        memory.stacks.add(state)
        onDispose { memory.stacks.remove(state) }
    }
    val scope = rememberCoroutineScope()
    // A stack inside a page is part of that page: covered with it, and a place things grow out of.
    val inUse = LocalPageOnTop.current
    val origins = LocalZoomOrigins.current ?: remember { ZoomOrigins() }
    val reduced = reducedMotion()
    val currentOnBack by rememberUpdatedState(onBack)
    val moveSpec: FiniteAnimationSpec<Float> =
        if (reduced) snap() else spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.001f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current
    val deviceCorner = remember(view, view.rootWindowInsets) {
        view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
    }

    // Registered before the pages, so a page's own back handling (discard dialogs, sheets) goes first.
    PredictiveBackHandler(enabled = stack.size > 1 && inUse) { events ->
        var page: Page? = null
        var startY = 0f
        try {
            events.collect { event ->
                val current = page ?: state.startGesture(stack)?.also {
                    page = it
                    startY = event.touchY
                    it.direction = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                }
                current?.dragY = event.touchY - startY
                val target = BackEasing.transform(event.progress.coerceIn(0f, 1f))
                scope.launch {
                    current?.back?.animateTo(target, if (reduced) snap() else spring(stiffness = Spring.StiffnessHigh))
                }
            }
            state.endGesture()
            currentOnBack()
        } catch (cancelled: CancellationException) {
            state.endGesture()
            page?.let { pulled ->
                scope.launch {
                    pulled.back.animateTo(0f, if (reduced) snap() else spring(stiffness = Spring.StiffnessMediumLow))
                    state.settle()
                }
            }
            throw cancelled
        }
    }

    CompositionLocalProvider(LocalZoomOrigins provides origins) {
        Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            val top = state.top
            val pages = state.pages.toList()
            pages.forEachIndexed { index, page ->
                val above = pages.getOrNull(index + 1)
                key(page.id) {
                    memory.seen.add(page.id)
                    val onTop = page === top
                    val keyboard = LocalSoftwareKeyboardController.current
                    LaunchedEffect(page, page.leaving, moveSpec) {
                        if (page.leaving) {
                            keyboard?.hide()
                            page.landing = origins.landing
                            origins.landing = null
                            // Slower when it lands somewhere, so the eye can follow it there.
                            page.shown.animateTo(0f, if (page.landing != null && !reduced) spring(dampingRatio = 1f, stiffness = 180f) else moveSpec)
                            state.gone(page)
                        } else {
                            page.shown.animateTo(1f, moveSpec)
                            state.settle()
                        }
                    }
                    DisposableEffect(page) {
                        onDispose {
                            if (!memory.isInUse(page.id)) memory.holder.removeState(page.id)
                        }
                    }
                    val motion = if (page.landing != null) PageMotion.Zoom else motionFor(page.route)
                    val aboveMotion = above?.let { if (it.landing != null) PageMotion.Zoom else motionFor(it.route) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawBehind {
                                val alpha = SCRIM * page.shown.value * (1f - 0.4f * page.back.value)
                                if (page.shown.value < 1f || page.back.value > 0f) drawRect(Color.Black, alpha = alpha.coerceIn(0f, 1f))
                            },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    movePage(page, above, motion, aboveMotion, deviceCorner, rtl, reduced, (page.landing ?: zoomKey(page.route))?.let { origins.bounds[it] })
                                }
                                .then(if (onTop) Modifier else Modifier.untouchable()),
                        ) {
                            CompositionLocalProvider(LocalPageOnTop provides (onTop && inUse)) {
                                memory.holder.SaveableStateProvider(page.id) { content(page.route) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.untouchable(): Modifier = this
    .clearAndSetSemantics { }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }

internal fun riseBackTranslationY(back: Float, away: Float, height: Float): Float =
    (back * 0.18f + away) * height

private fun GraphicsLayerScope.movePage(
    page: Page,
    above: Page?,
    motion: PageMotion,
    aboveMotion: PageMotion?,
    deviceCorner: Float,
    rtl: Boolean,
    reduced: Boolean,
    origin: Rect?,
) {
    val shown = page.shown.value
    val back = page.back.value
    // The page behind a pulled one shrinks along with it, then grows into place as that one leaves.
    val behind = if (above == null || reduced) 0f else (above.back.value * above.shown.value).coerceIn(0f, 1f)
    if (shown == 1f && back == 0f && behind == 0f) return
    val away = 1f - shown
    val pulled = lerp(1f, PULLED_SCALE, back) * lerp(1f, PULLED_SCALE, behind)
    val side = if (back > 0f) page.direction else if (rtl) -1f else 1f
    var corner = lerp(0f, deviceCorner.coerceAtLeast(28.dp.toPx()), ((back + away + behind) * 4f).coerceIn(0f, 1f))
    var visibleHeight = size.height
    var x = if (motion == PageMotion.Rise) 0f else side * back * size.width * 0.14f
    if (above != null && aboveMotion != PageMotion.Rise) {
        x -= above.direction * behind * size.width * BEHIND_SHIFT
    }
    var y = if (motion == PageMotion.Rise) {
        0f
    } else {
        back * (page.dragY / size.height).coerceIn(-1f, 1f) * size.height * 0.05f
    }
    var scale = if (motion == PageMotion.Rise) {
        lerp(1f, 0.94f, back) * lerp(1f, PULLED_SCALE, behind)
    } else {
        pulled
    }
    if (reduced) {
        alpha = shown
    } else {
        when (motion) {
            PageMotion.Slide -> x += side * away * size.width
            // Vertically-opening popups (Camera, TextStory, NewEvent, etc.) preview and dismiss downwards.
            PageMotion.Rise -> y = riseBackTranslationY(back, away, size.height)
            PageMotion.Zoom -> if (origin != null && origin.width > 0f) {
                scale = lerp(origin.width / size.width, pulled, shown)
                x = lerp(origin.center.x - size.width / 2f, x, shown)
                y = lerp(origin.center.y - size.height / 2f, y, shown)
                visibleHeight = lerp((origin.height / origin.width * size.width).coerceAtMost(size.height), size.height, shown)
                corner = lerp(size.width * 0.3f, corner, shown)
                alpha = (shown * 5f).coerceIn(0f, 1f)
            } else {
                scale = pulled * lerp(0.88f, 1f, shown)
                alpha = shown.coerceIn(0f, 1f)
            }
        }
    }
    translationX = x
    translationY = y
    scaleX = scale
    scaleY = scale
    clip = true
    shape = GenericShape { size, _ ->
        val top = (size.height - visibleHeight) / 2f
        addRoundRect(RoundRect(0f, top, size.width, top + visibleHeight, CornerRadius(corner)))
    }
}
