package dev.blahaj.apollo.ui.video

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ui.chat.formatDuration
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNot

const val SHORTEST_CLIP_MS = 1_000L

/** Keeps at least [SHORTEST_CLIP_MS] and at most [maxMs]; the end that is being moved gives way. */
fun trimStart(start: Long, end: Long, maxMs: Long): Long =
    start.coerceIn((end - maxMs).coerceAtLeast(0), (end - SHORTEST_CLIP_MS).coerceAtLeast(0))

fun trimEnd(start: Long, end: Long, durationMs: Long, maxMs: Long): Long =
    end.coerceIn(minOf(start + SHORTEST_CLIP_MS, durationMs), minOf(start + maxMs, durationMs))

private val STRIP_HEIGHT = 56.dp
private val HANDLE = 24.dp

/**
 * Chooses the part of a video to use. The strip shows as much as is allowed; a longer video slides along under the frame, and the two
 * handles shorten what is inside it. [onChange] is called when a finger lets go.
 */
@Composable
fun TrimBar(
    source: String,
    durationMs: Long,
    startMs: Long,
    endMs: Long,
    maxMs: Long,
    frameColor: Color,
    onFrameColor: Color,
    onChange: (Long, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val report by rememberUpdatedState(onChange)
    var start by remember(source, startMs) { mutableLongStateOf(startMs) }
    var end by remember(source, endMs) { mutableLongStateOf(endMs) }
    Column(modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(STRIP_HEIGHT).systemGestureExclusion()) {
            val shownMs = minOf(durationMs, maxMs).coerceAtLeast(1)
            val stripWidth = maxWidth - HANDLE * 2
            val pxPerMs = with(density) { stripWidth.toPx() } / shownMs
            val tile = with(density) { 40.dp.toPx() }
            val total = durationMs * pxPerMs
            val tiles = ceil(total / tile).toInt().coerceAtLeast(1)
            val first = remember(source, pxPerMs) {
                (startMs * pxPerMs).coerceIn(0f, (total - shownMs * pxPerMs).coerceAtLeast(0f))
            }
            val list = rememberLazyListState((first / tile).toInt(), (first % tile).toInt())
            fun scrolledMs(): Long = ((list.firstVisibleItemIndex * tile + list.firstVisibleItemScrollOffset) / pxPerMs).toLong()
            // Sliding the strip moves the whole part, keeping its length.
            LaunchedEffect(list, source, pxPerMs) {
                var before = scrolledMs()
                snapshotFlow { scrolledMs() }.drop(1).collect { at ->
                    val length = end - start
                    start = (start + at - before).coerceIn(0, durationMs - length)
                    end = start + length
                    before = at
                }
            }
            LaunchedEffect(list, source) {
                snapshotFlow { list.isScrollInProgress }.drop(1).filterNot { it }.collect { report(start, end) }
            }
            LazyRow(
                state = list,
                modifier = Modifier.padding(horizontal = HANDLE).fillMaxSize(),
            ) {
                items(tiles) { index ->
                    val width = minOf(tile, total - index * tile).coerceAtLeast(1f)
                    StripPicture(source, atMs = ((index + 0.5f) * tile / pxPerMs).toLong().coerceAtMost(durationMs), with(density) { width.toDp() })
                }
            }
            fun x(ms: Long): Float = (ms - scrolledMs()) * pxPerMs
            val edge = with(density) { HANDLE.toPx() }
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    val left = edge + x(start)
                    val right = edge + x(end)
                    fun at(from: Float, width: Float) = if (rtl) size.width - from - width else from
                    val dim = Color.Black.copy(alpha = 0.6f)
                    if (left > edge) drawRect(dim, Offset(at(edge, left - edge), 0f), Size(left - edge, size.height))
                    if (right < size.width - edge) drawRect(dim, Offset(at(right, size.width - edge - right), 0f), Size(size.width - edge - right, size.height))
                    val line = 3.dp.toPx()
                    drawRect(frameColor, Offset(at(left, right - left), 0f), Size(right - left, line))
                    drawRect(frameColor, Offset(at(left, right - left), size.height - line), Size(right - left, line))
                },
            )
            TrimHandle(
                label = "Start",
                valueMs = start,
                range = trimStart(0, end, maxMs)..trimStart(Long.MAX_VALUE / 2, end, maxMs),
                leading = true,
                x = { x(start) },
                pxPerMs = pxPerMs,
                rtl = rtl,
                color = frameColor,
                grip = onFrameColor,
                onMove = { start = trimStart(it.coerceAtLeast(scrolledMs()), end, maxMs) },
                onDone = { report(start, end) },
            )
            TrimHandle(
                label = "End",
                valueMs = end,
                range = trimEnd(start, 0, durationMs, maxMs)..trimEnd(start, Long.MAX_VALUE / 2, durationMs, maxMs),
                leading = false,
                x = { edge + x(end) },
                pxPerMs = pxPerMs,
                rtl = rtl,
                color = frameColor,
                grip = onFrameColor,
                onMove = { end = trimEnd(start, it.coerceAtMost(scrolledMs() + shownMs), durationMs, maxMs) },
                onDone = { report(start, end) },
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
            val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            Text("${formatDuration(start / 1000.0)} to ${formatDuration(end / 1000.0)}", style = style)
            Spacer(Modifier.weight(1f))
            Text("${((end - start) / 1000.0).roundToInt()} s", style = style)
        }
    }
}

@Composable
private fun TrimHandle(
    label: String,
    valueMs: Long,
    range: LongRange,
    leading: Boolean,
    x: () -> Float,
    pxPerMs: Float,
    rtl: Boolean,
    color: Color,
    grip: Color,
    onMove: (Long) -> Unit,
    onDone: () -> Unit,
) {
    val value by rememberUpdatedState(valueMs)
    val move by rememberUpdatedState(onMove)
    val done by rememberUpdatedState(onDone)
    Box(
        modifier = Modifier
            .offset { androidx.compose.ui.unit.IntOffset(x().roundToInt(), 0) }
            .width(HANDLE)
            .fillMaxHeight()
            .pointerInput(pxPerMs, rtl) {
                var at = 0f
                detectHorizontalDragGestures(onDragStart = { at = value.toFloat() }, onDragEnd = { done() }, onDragCancel = { done() }) { change, by ->
                    change.consume()
                    at += (if (rtl) -by else by) / pxPerMs
                    move(at.toLong())
                }
            }
            .clip(if (leading) RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp) else RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp))
            .background(color)
            .semantics {
                contentDescription = label
                stateDescription = formatDuration(valueMs / 1000.0)
                progressBarRangeInfo = ProgressBarRangeInfo(valueMs.toFloat(), range.first.toFloat()..range.last.toFloat())
                setProgress {
                    move(it.toLong())
                    done()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(width = 4.dp, height = 20.dp).background(grip, CircleShape))
    }
}

@Composable
private fun StripPicture(source: String, atMs: Long, width: Dp) {
    val context = LocalContext.current
    val tools = LocalVideoTools.current
    val picture by produceState<Bitmap?>(null, source, atMs) { value = tools.picture(context, source, atMs, maxEdge = 200) }
    Box(Modifier.width(width).fillMaxHeight().background(Color.DarkGray)) {
        picture?.let {
            Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}
