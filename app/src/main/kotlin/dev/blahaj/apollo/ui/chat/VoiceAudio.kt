package dev.blahaj.apollo.ui.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import androidx.annotation.OptIn
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import dev.blahaj.apollo.client.MAX_VOICE_SECONDS
import java.io.File
import java.util.UUID
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Records one voice message. */
interface VoiceRecorder {
    suspend fun start(): Boolean

    /** How loud it is right now, 0 to 1. */
    fun level(): Float

    /** Ends the recording and returns it as an M4A file, or null when there is nothing usable. */
    suspend fun stop(): ByteArray?

    /** Throws the recording away, whatever it is doing. */
    fun cancel()
}

/** Plays one voice message at a time. Used from the main thread only. */
interface VoicePlayer {
    interface Listener {
        fun onReady(durationMs: Long)
        fun onPlaying(playing: Boolean)
        fun onEnded()
        fun onFailed()
    }

    var listener: Listener?
    val positionMs: Long
    fun open(audio: ByteArray)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun release()
}

/** The phone's microphone and speaker; tests bring their own. */
interface VoiceTools {
    fun recorder(context: Context): VoiceRecorder
    fun player(context: Context): VoicePlayer
    fun mayRecord(context: Context): Boolean
}

val LocalVoiceTools = staticCompositionLocalOf<VoiceTools> { PhoneVoiceTools }

private object PhoneVoiceTools : VoiceTools {
    override fun recorder(context: Context): VoiceRecorder = PhoneVoiceRecorder(context.applicationContext)
    override fun player(context: Context): VoicePlayer = PhoneVoicePlayer(context.applicationContext)
    override fun mayRecord(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
}

/** Records the way the iPhone app does: AAC, 24 kHz, mono, 48 kbit/s. */
private class PhoneVoiceRecorder(private val context: Context) : VoiceRecorder {
    private val file = File(context.cacheDir, "voice-${UUID.randomUUID()}.m4a")
    private val audio = context.getSystemService(AudioManager::class.java)
    // Music stops while the microphone is on.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE).build()
    private val lock = Mutex()

    @Volatile private var recorder: MediaRecorder? = null
    private var over = false

    override suspend fun start(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            if (over) return@withLock false
            audio.requestAudioFocus(focus)
            val new = MediaRecorder(context)
            recorder = new
            val started = runCatching {
                new.setAudioSource(MediaRecorder.AudioSource.MIC)
                new.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                new.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                new.setAudioSamplingRate(24_000)
                new.setAudioChannels(1)
                new.setAudioEncodingBitRate(48_000)
                // The chat stops it first; the server takes no more than a little over a minute.
                new.setMaxDuration(MAX_VOICE_SECONDS * 1000 + 400)
                new.setOutputFile(file)
                new.prepare()
                new.start()
            }.isSuccess
            if (!started) discard()
            started
        }
    }

    override fun level(): Float {
        val loudest = runCatching { recorder?.maxAmplitude }.getOrNull() ?: 0
        return sqrt(loudest / 32_767f).coerceIn(0f, 1f)
    }

    override suspend fun stop(): ByteArray? = withContext(Dispatchers.IO) {
        lock.withLock {
            // Stopping throws when nothing was recorded yet.
            val bytes = recorder?.let { r -> runCatching { r.stop(); file.readBytes() }.getOrNull() }
            discard()
            bytes?.takeIf { it.isNotEmpty() }
        }
    }

    override fun cancel() {
        CoroutineScope(Dispatchers.IO).launch { lock.withLock { discard() } }
    }

    private fun discard() {
        over = true
        recorder?.release()
        recorder = null
        audio.abandonAudioFocusRequest(focus)
        file.delete()
    }
}

/** ExoPlayer, because it already pauses for calls, other apps and unplugged headphones. */
@OptIn(UnstableApi::class)
private class PhoneVoicePlayer(context: Context) : VoicePlayer {
    override var listener: VoicePlayer.Listener? = null
    private var ready = false
    private val player = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY && !ready) {
                        ready = true
                        listener?.onReady(duration.coerceAtLeast(0))
                    }
                    if (playbackState == Player.STATE_ENDED) listener?.onEnded()
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    listener?.onPlaying(isPlaying)
                }

                override fun onPlayerError(error: PlaybackException) {
                    listener?.onFailed()
                }
            })
        }

    override val positionMs: Long get() = player.currentPosition.coerceAtLeast(0)

    override fun open(audio: ByteArray) {
        ready = false
        val source = ProgressiveMediaSource.Factory { ByteArrayDataSource(audio) }.createMediaSource(MediaItem.fromUri("voice:message"))
        player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = true
    }

    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    override fun release() = player.release()
}
