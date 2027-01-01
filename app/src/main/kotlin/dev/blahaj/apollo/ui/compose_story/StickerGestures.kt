package dev.blahaj.apollo.ui.compose_story

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.cos
import kotlin.math.sin

data class Placement(val x: Double, val y: Double, val scale: Double, val rotation: Double)

/** Dropping a sticker lower than this deletes it. */
const val DELETE_ZONE_TOP = 0.86

/** Which editor overlay toolbars a dragged object is currently close to. */
data class ToolbarProximity(
    val nearTop: Boolean = false,
    val nearRight: Boolean = false,
    val nearBottom: Boolean = false,
)

internal fun toolbarProximityFor(x: Double, y: Double): ToolbarProximity = ToolbarProximity(
    nearTop = y < 0.18,
    nearRight = x > 0.70 && y in 0.12..0.88,
    nearBottom = y > 0.74,
)

/** Turns a movement measured inside a scaled and rotated layer into one on the screen. */
internal fun Offset.toScreen(scale: Double, rotationDegrees: Double): Offset {
    val angle = Math.toRadians(rotationDegrees)
    val c = cos(angle)
    val s = sin(angle)
    return Offset(((x * c - y * s) * scale).toFloat(), ((x * s + y * c) * scale).toFloat())
}

/** A turn that is nearly upright or on its side becomes exactly that. */
internal fun snapToRightAngle(degrees: Double, tolerance: Double = 6.0): Pair<Double, Boolean> {
    val straight = (degrees / 90.0).roundToInt() * 90.0
    return if (abs(degrees - straight) <= tolerance) straight to true else degrees to false
}

private val TOUCH_MARGIN = 24.dp
private val SMALLEST_TOUCH = 120.dp
private val SMALLEST_TOUCH_SELECTED = 200.dp

/** Room around a sticker that belongs to it for touches, so two fingers fit on a small one. In screen sizes, whatever its [scale]. */
internal fun Modifier.touchMargin(scale: Double, selected: Boolean): Modifier = layout { measurable, constraints ->
    val content = measurable.measure(constraints)
    val margin = TOUCH_MARGIN.toPx() / scale
    val smallest = (if (selected) SMALLEST_TOUCH_SELECTED else SMALLEST_TOUCH).toPx() / scale
    // The same whole number on both sides, or the sticker would sit a pixel off from where it is posted.
    val beside = maxOf(margin, (smallest - content.width) / 2).roundToInt()
    val above = maxOf(margin, (smallest - content.height) / 2).roundToInt()
    layout(content.width + 2 * beside, content.height + 2 * above) { content.place(beside, above) }
}

/** Move, pinch and turn for text, photos and polls. A touch that never moves past the slop is a tap. */
@Composable
internal fun Modifier.stickerGestures(
    key: Any,
    canvasWidth: Float,
    canvasHeight: Float,
    placement: Placement,
    onTap: () -> Unit,
    onMoveStart: () -> Unit,
    onMove: (Placement) -> Unit,
    onMoveEnd: (inDeleteZone: Boolean) -> Unit,
    onGuides: (x: Boolean, y: Boolean, delete: Boolean) -> Unit,
    onToolbarProximity: (ToolbarProximity) -> Unit = {},
): Modifier {
    val current by rememberUpdatedState(placement)
    val tap by rememberUpdatedState(onTap)
    val moveStart by rememberUpdatedState(onMoveStart)
    val move by rememberUpdatedState(onMove)
    val moveEnd by rememberUpdatedState(onMoveEnd)
    val guides by rememberUpdatedState(onGuides)
    val proximity by rememberUpdatedState(onToolbarProximity)
    val haptics = LocalHapticFeedback.current
    return pointerInput(key, canvasWidth, canvasHeight) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false).consume()
            var (x, y, scale, rotation) = current
            var shownRotation = rotation
            var wasStraight = snapToRightAngle(rotation).second
            var slop = Offset.Zero
            var moving = false
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.all { !it.pressed }) break
                val pan = event.calculatePan().toScreen(scale, shownRotation)
                val zoom = event.calculateZoom()
                val turn = event.calculateRotation()
                if (!moving) {
                    slop += pan
                    if (event.changes.count { it.pressed } > 1 || slop.getDistance() > viewConfiguration.touchSlop) {
                        moving = true
                        moveStart()
                    }
                }
                if (moving) {
                    // x and y stay unsnapped, so a slow drag can still leave the centre line.
                    x = (x + pan.x / canvasWidth).coerceIn(0.02, 0.98)
                    y = (y + pan.y / canvasHeight).coerceIn(0.02, 0.98)
                    scale = (scale * zoom).coerceIn(0.5, 4.0)
                    rotation += turn
                    val (snappedRotation, straight) = snapToRightAngle(rotation)
                    if (straight && !wasStraight) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    wasStraight = straight
                    shownRotation = snappedRotation
                    val (snappedX, onX) = snapToCenter(x)
                    val (snappedY, onY) = snapToCenter(y)
                    move(Placement(snappedX, snappedY, scale, snappedRotation))
                    guides(onX, onY, y > DELETE_ZONE_TOP)
                    proximity(toolbarProximityFor(x, y))
                }
                event.changes.forEach { if (it.pressed) it.consume() }
            }
            guides(false, false, false)
            proximity(ToolbarProximity())
            if (moving) moveEnd(y > DELETE_ZONE_TOP) else tap()
        }
    }
}
