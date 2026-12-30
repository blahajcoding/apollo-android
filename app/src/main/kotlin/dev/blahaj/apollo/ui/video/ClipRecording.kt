package dev.blahaj.apollo.ui.video

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Records one clip from the camera. */
interface ClipRecorder {
    /** [onStarted] is called once pictures arrive; [onFinished] once, at the end, with the file or null when nothing usable came out. */
    fun start(onStarted: () -> Unit, onFinished: (File?) -> Unit)
    fun stop()
}

enum class ClipPhase {
    Idle,

    /** The shutter is held: letting go ends the clip. */
    Holding,

    /** Goes on without a finger on it, until the shutter is tapped. */
    HandsFree,

    /** Ended; the file is being closed. */
    Finishing,
}

private const val TICK_MS = 33L
private const val SHORTEST_MS = 500L

/** Recording a clip, from holding the shutter to handing over the file. */
@Stable
class ClipRecording(
    private val scope: CoroutineScope,
    val maxMs: Long,
    private val newRecorder: () -> ClipRecorder?,
    private val onProblem: (String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
    private val onClip: (File) -> Unit,
) {
    private class Session(val recorder: ClipRecorder) {
        var startedAt: Long? = null
        var lengthMs = 0L
        var dropped = false
        var stopped = false
    }

    var phase by mutableStateOf(ClipPhase.Idle)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set
    val recording: Boolean get() = phase == ClipPhase.Holding || phase == ClipPhase.HandsFree
    private var session: Session? = null
    private var ticker: Job? = null

    fun press() {
        if (phase != ClipPhase.Idle) return
        val recorder = newRecorder() ?: return
        val new = Session(recorder)
        session = new
        elapsedMs = 0
        phase = ClipPhase.Holding
        recorder.start(
            onStarted = {
                if (session !== new || new.startedAt != null || new.stopped) return@start
                new.startedAt = now()
                ticker = scope.launch {
                    while (isActive && recording) {
                        elapsedMs = (now() - new.startedAt!!).coerceAtMost(maxMs)
                        if (elapsedMs >= maxMs) stop()
                        delay(TICK_MS)
                    }
                }
            },
            onFinished = { file -> finished(new, file) },
        )
    }

    /** The finger is gone. */
    fun release() {
        if (phase == ClipPhase.Holding) stop()
    }

    fun handsFree() {
        if (phase == ClipPhase.Holding) phase = ClipPhase.HandsFree
    }

    fun stop() {
        if (!recording) return
        val current = session ?: return
        current.stopped = true
        current.lengthMs = current.startedAt?.let { now() - it } ?: 0
        phase = ClipPhase.Finishing
        ticker?.cancel()
        current.recorder.stop()
    }

    /** Ends the clip and throws it away. */
    fun drop() {
        session?.dropped = true
        stop()
    }

    private fun finished(of: Session, file: File?) {
        if (session !== of) return
        // The camera may end a clip by itself, for example when the app goes out of sight.
        val length = if (of.stopped) of.lengthMs else of.startedAt?.let { now() - it } ?: 0
        session = null
        ticker?.cancel()
        phase = ClipPhase.Idle
        when {
            of.dropped -> file?.delete()
            length < SHORTEST_MS -> {
                file?.delete()
                onProblem("Hold the button a little longer to record a video")
            }
            file == null -> onProblem("That video didn't work. Try again.")
            else -> onClip(file)
        }
    }
}

/** Sliding a finger [up] by this share of the way zooms from [from] towards [max], or back out towards [min]. */
fun slideZoom(from: Float, up: Float, min: Float, max: Float): Float {
    val end = if (up >= 0) max else min
    if (from <= 0f || end <= 0f) return from
    return (from * (end / from).pow(kotlin.math.abs(up).coerceAtMost(1f))).coerceIn(minOf(min, max), maxOf(min, max))
}
