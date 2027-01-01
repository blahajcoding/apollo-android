package dev.blahaj.apollo.ui.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import kotlinx.coroutines.launch

private val REPLY_AT = 56.dp
private val FURTHEST = 80.dp

/** Lets a message be pulled towards the middle to answer it: to the left when it is [mine], else to the right. [onReply] is null for one that can't be answered. */
@Composable
internal fun SwipeToReply(mine: Boolean, onReply: (() -> Unit)?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val replyAt = with(LocalDensity.current) { REPLY_AT.toPx() }
    val furthest = with(LocalDensity.current) { FURTHEST.toPx() }
    val reply by rememberUpdatedState(onReply)
    val way by rememberUpdatedState(if (mine) -1f else 1f)
    val back = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val shift = remember { Animatable(0f) }
    var pulled by remember { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { delta ->
        val before = pulled
        pulled = (pulled + delta * way).coerceAtLeast(0f)
        if (before < replyAt && pulled >= replyAt) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        scope.launch { shift.snapTo(pulled.coerceAtMost(furthest)) }
    }
    Box(
        modifier = modifier.draggable(
            state = drag,
            orientation = Orientation.Horizontal,
            enabled = onReply != null,
            onDragStarted = { pulled = 0f },
            onDragStopped = {
                if (pulled >= replyAt) reply?.invoke()
                pulled = 0f
                shift.animateTo(0f, back)
            },
        ),
    ) {
        if (onReply != null) {
            Box(
                modifier = Modifier
                    .align(if (mine) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft)
                    .graphicsLayer {
                        val near = (shift.value / replyAt).coerceIn(0f, 1f)
                        alpha = near
                        scaleX = 0.6f + 0.4f * near
                        scaleY = scaleX
                    }
                    .size(36.dp)
                    .background(scheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_reply), contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
            }
        }
        Box(Modifier.graphicsLayer { translationX = shift.value * way }) { content() }
    }
}
