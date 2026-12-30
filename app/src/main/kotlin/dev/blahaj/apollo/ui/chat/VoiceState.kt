package dev.blahaj.apollo.ui.chat

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.blahaj.apollo.client.MAX_VOICE_SECONDS
import dev.blahaj.apollo.data.userMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class VoiceClip(val audio: ByteArray, val seconds: Double)

enum class RecordingPhase {
    Idle,

    /** The button is held: letting go sends. */
    Holding,

    /** Held, but pulled away: letting go throws it away. */
    Cancelling,

    /** Goes on without a finger on it, until it is sent or closed. */
    HandsFree,
}

private const val TICK_MS = 60L
private const val TAP_MS = 300L
private const val SHORTEST_MS = 500L
private const val LEVELS = 48

/** Recording a voice message, from pressing the button to handing over the clip. */
@Stable
class VoiceRecording(
    private val scope: CoroutineScope,
    private val newRecorder: () -> VoiceRecorder,
    private val onStart: () -> Unit = {},
    private val onProblem: (String) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
    private val onSend: suspend (VoiceClip) -> Unit,
) {
    private class Session(val recorder: VoiceRecorder, val pressedAt: Long) {
        var ticker: Job? = null
        var audio: Deferred<ByteArray?>? = null
    }

    var phase by mutableStateOf(RecordingPhase.Idle)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set

    /** The last few seconds of loudness, newest last. */
    val levels = mutableStateListOf<Float>()
    private var session: Session? = null

    fun press() {
        if (phase != RecordingPhase.Idle) return
        onStart()
        val new = Session(newRecorder(), now())
        session = new
        phase = RecordingPhase.Holding
        elapsedMs = 0
        levels.clear()
        new.ticker = scope.launch {
            if (!new.recorder.start()) {
                if (session === new) cancel()
                onProblem("The microphone can't be used right now.")
                return@launch
            }
            val startedAt = now()
            while (isActive && session === new && new.audio == null) {
                elapsedMs = (now() - startedAt).coerceAtMost(MAX_VOICE_SECONDS * 1000L)
                if (levels.size == LEVELS) levels.removeAt(0)
                levels.add(new.recorder.level())
                if (elapsedMs >= MAX_VOICE_SECONDS * 1000L) end(new)
                delay(TICK_MS)
            }
        }
    }

    fun drag(away: Boolean) {
        if (phase == RecordingPhase.Holding || phase == RecordingPhase.Cancelling) {
            phase = if (away) RecordingPhase.Cancelling else RecordingPhase.Holding
        }
    }

    /** The finger is gone. A short tap keeps recording. */
    fun release() {
        when (phase) {
            RecordingPhase.Cancelling -> cancel()
            RecordingPhase.Holding -> if (now() - (session?.pressedAt ?: 0) < TAP_MS) phase = RecordingPhase.HandsFree else send()
            else -> Unit
        }
    }

    fun handsFree() {
        if (phase != RecordingPhase.Idle) phase = RecordingPhase.HandsFree
    }

    /** The app goes out of sight, where the microphone is silent: what there is can still be sent. */
    fun interrupt() {
        session?.let {
            end(it)
            phase = RecordingPhase.HandsFree
        }
    }

    fun send() {
        val done = session ?: return
        val length = elapsedMs
        val audio = end(done)
        session = null
        phase = RecordingPhase.Idle
        scope.launchToTheEnd {
            val bytes = audio.await()
            when {
                length < SHORTEST_MS -> onProblem("That was too short. Hold to record, let go to send.")
                bytes == null -> onProblem("That recording didn't work. Try again.")
                else -> onSend(VoiceClip(bytes, length / 1000.0))
            }
        }
    }

    fun cancel() {
        val old = session ?: return
        session = null
        phase = RecordingPhase.Idle
        old.recorder.cancel()
    }

    // Not a child of the chat: leaving right after sending must not lose the end of the recording.
    private fun end(of: Session): Deferred<ByteArray?> =
        of.audio ?: scope.async(NonCancellable) { of.recorder.stop() }.also { of.audio = it }
}

/** Where a voice message's sound comes from: the server, or [local] while it is being sent. */
class VoiceSource(val key: String, val seq: Long?, val local: ByteArray? = null)

/** The one voice message that is playing in a chat. */
@Stable
class VoicePlayback(
    private val scope: CoroutineScope,
    private val newPlayer: () -> VoicePlayer,
    private val load: suspend (Long) -> Result<ByteArray>,
    private val onProblem: (String) -> Unit = {},
) : VoicePlayer.Listener {
    var key by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set

    private var player: VoicePlayer? = null
    private var loader: Job? = null
    private val heard = LinkedHashMap<Long, ByteArray>()

    fun progress(): Float = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    fun toggle(source: VoiceSource) {
        when {
            key != source.key -> open(source)
            loading -> stop()
            playing -> player?.pause()
            else -> player?.play()
        }
    }

    private fun open(source: VoiceSource) {
        stop()
        key = source.key
        loading = true
        loader = scope.launch {
            val audio = source.local ?: heard[source.seq] ?: source.seq?.let { seq ->
                load(seq).fold(
                    onSuccess = { bytes ->
                        heard[seq] = bytes
                        if (heard.size > 8) heard.remove(heard.keys.first())
                        bytes
                    },
                    onFailure = {
                        stop()
                        onProblem(it.userMessage())
                        return@launch
                    },
                )
            } ?: return@launch stop()
            val player = player ?: newPlayer().also {
                it.listener = this@VoicePlayback
                player = it
            }
            player.open(audio)
        }
    }

    fun seek(source: VoiceSource, fraction: Float) {
        if (key != source.key || loading || durationMs <= 0) return
        positionMs = (fraction.coerceIn(0f, 1f) * durationMs).toLong()
        player?.seekTo(positionMs)
    }

    fun pause() {
        if (loading) stop() else if (playing) player?.pause()
    }

    fun stop() {
        loader?.cancel()
        key = null
        loading = false
        positionMs = 0
        durationMs = 0
        player?.pause()
        playing = false
    }

    fun release() {
        loader?.cancel()
        player?.release()
        player = null
    }

    override fun onReady(durationMs: Long) {
        loading = false
        this.durationMs = durationMs
    }

    override fun onPlaying(playing: Boolean) {
        // Late news about a message that was already stopped.
        this.playing = playing && key != null
        if (!this.playing) return
        val current = key
        scope.launch {
            while (isActive && this@VoicePlayback.playing && key == current) {
                positionMs = player?.positionMs ?: 0
                delay(50)
            }
        }
    }

    override fun onEnded() = stop()

    override fun onFailed() {
        stop()
        onProblem("This voice message can't be played.")
    }
}

val LocalVoicePlayback = compositionLocalOf<VoicePlayback?> { null }
