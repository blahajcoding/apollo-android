package dev.blahaj.apollo.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import java.util.concurrent.CancellationException

/** What the composer needs to record: [ask] is for the microphone permission. */
@Stable
class VoiceInput(val recording: VoiceRecording, val allowed: () -> Boolean, val ask: () -> Unit)

private val PULL_TO_CANCEL = 96.dp

/** Hold to record and let go to send, pull away to cancel; a tap records without holding. */
@Composable
internal fun VoiceButton(voice: VoiceInput?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val current by rememberUpdatedState(voice)
    val hold = Modifier.pointerInput(rtl) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val input = current ?: return@awaitEachGesture
            down.consume()
            if (!input.allowed()) {
                if (waitForUpOrCancellation() != null) input.ask()
                return@awaitEachGesture
            }
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val recording = input.recording
            recording.press()
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    change?.consume()
                    if (change == null || !change.pressed) break
                    val pulled = (down.position.x - change.position.x) * if (rtl) -1 else 1
                    val before = recording.phase
                    recording.drag(away = pulled > PULL_TO_CANCEL.toPx())
                    if (recording.phase != before) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
                recording.release()
            } catch (e: CancellationException) {
                // The touch was taken away, not let go: nothing is sent without being asked.
                recording.handsFree()
                throw e
            }
        }
    }
    Box(
        // Pulling to the side from here must not turn into the system's back gesture.
        modifier = modifier
            .size(48.dp)
            .systemGestureExclusion()
            .then(hold)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "Record a voice message"
                onClick("Record") {
                    val input = current ?: return@onClick false
                    if (input.allowed()) {
                        input.recording.press()
                        input.recording.handsFree()
                    } else {
                        input.ask()
                    }
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        VoiceCircle(scheme.primaryContainer, scheme.onPrimaryContainer)
    }
}

@Composable
private fun VoiceCircle(container: Color, content: Color) {
    Box(Modifier.size(40.dp).background(container, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_graphic_eq), contentDescription = null, tint = content)
    }
}

/** Lies over the text field while recording. */
@Composable
internal fun VoiceRecordingBar(recording: VoiceRecording, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Surface(shape = RoundedCornerShape(28.dp), color = scheme.surfaceContainerHigh, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            when (recording.phase) {
                RecordingPhase.Cancelling -> {
                    Icon(
                        painterResource(R.drawable.ic_delete),
                        contentDescription = null,
                        tint = scheme.error,
                        modifier = Modifier.padding(start = 14.dp, end = 10.dp).size(20.dp),
                    )
                    Text("Release to cancel", style = MaterialTheme.typography.titleSmall, color = scheme.error, modifier = Modifier.weight(1f))
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { VoiceCircle(scheme.error, scheme.onError) }
                }
                RecordingPhase.HandsFree -> {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = recording::cancel) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Cancel recording")
                    }
                    Levels(recording.levels, scheme.onSurface, Modifier.weight(1f).height(28.dp))
                    ElapsedTime(recording.elapsedMs)
                    FilledIconButton(
                        onClick = recording::send,
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledIconButtonColors(scheme.primaryContainer, scheme.onPrimaryContainer),
                    ) {
                        Icon(painterResource(R.drawable.ic_arrow_upward), contentDescription = "Send voice message")
                    }
                }
                else -> {
                    Icon(
                        painterResource(R.drawable.ic_chevron_left),
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp).size(20.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Release to send", style = MaterialTheme.typography.labelMedium, color = scheme.onSurface, maxLines = 1)
                        Levels(recording.levels, scheme.onSurface, Modifier.fillMaxWidth().height(18.dp))
                    }
                    ElapsedTime(recording.elapsedMs)
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { VoiceCircle(scheme.primaryContainer, scheme.onPrimaryContainer) }
                }
            }
        }
    }
}

@Composable
private fun ElapsedTime(ms: Long) {
    Text(
        text = formatDuration(ms / 1000.0),
        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}

/** The newest level is at the end; what isn't recorded yet is a row of dots. */
@Composable
private fun Levels(levels: List<Float>, color: Color, modifier: Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier) {
        val step = 5.dp.toPx()
        val width = 2.5.dp.toPx()
        repeat((size.width / step).toInt()) { back ->
            val level = levels.getOrNull(levels.size - 1 - back)
            val height = (level ?: 0f) * (size.height - width) + width
            val fromStart = size.width - back * step - width
            drawRoundRect(
                color = color.copy(alpha = if (level == null) 0.4f else 1f),
                topLeft = Offset(if (rtl) size.width - fromStart - width else fromStart, (size.height - height) / 2),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 2),
            )
        }
    }
}

/** A voice message in its bubble: play, where it is, how long it is. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VoiceMessage(source: VoiceSource, seconds: Double, content: Color, container: Color, onLongPress: (() -> Unit)?) {
    val playback = LocalVoicePlayback.current
    val mine = playback?.key == source.key
    val playing = mine && playback?.playing == true
    val loading = mine && playback?.loading == true
    val longPress by rememberUpdatedState(onLongPress)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        modifier = Modifier.width(220.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FilledIconButton(
            onClick = { playback?.toggle(source) },
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = content, contentColor = container),
        ) {
            when {
                loading -> LoadingIndicator(
                    modifier = Modifier.size(28.dp).semantics { contentDescription = "Loading voice message" },
                    color = container,
                )
                playing -> Icon(painterResource(R.drawable.ic_pause_filled), contentDescription = "Pause voice message")
                else -> Icon(painterResource(R.drawable.ic_play_arrow_filled), contentDescription = "Play voice message")
            }
        }
        LinearWavyProgressIndicator(
            progress = { if (mine) playback!!.progress() else 0f },
            color = content,
            trackColor = content.copy(alpha = 0.3f),
            amplitude = { if (playing) 1f else 0f },
            modifier = Modifier
                .weight(1f)
                .semantics {
                    contentDescription = "Position"
                    setProgress { playback?.seek(source, it); mine }
                }
                .pointerInput(source.key, rtl) {
                    detectTapGestures(onLongPress = { longPress?.invoke() }) { at ->
                        val fraction = at.x / size.width
                        if (playback?.key == source.key) playback.seek(source, if (rtl) 1 - fraction else fraction) else playback?.toggle(source)
                    }
                }
                .pointerInput(source.key, rtl) {
                    detectHorizontalDragGestures { change, _ ->
                        val fraction = change.position.x / size.width
                        playback?.seek(source, if (rtl) 1 - fraction else fraction)
                    }
                }
                // Easier to hit than the line itself.
                .padding(vertical = 14.dp),
        )
        Text(
            text = formatDuration(if (mine && !loading) playback!!.positionMs / 1000.0 else seconds),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = content,
        )
    }
}
