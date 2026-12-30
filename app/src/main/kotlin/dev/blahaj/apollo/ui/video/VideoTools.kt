package dev.blahaj.apollo.ui.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
import android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import dev.blahaj.apollo.data.PreparedVideo
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Size as shown, so a phone held upright gives a tall video. */
data class VideoInfo(val durationMs: Long, val width: Int, val height: Int)

/** Part of a video on the phone; [source] is a file or picker address. */
data class VideoClip(val source: String, val startMs: Long, val endMs: Long)

/** How a story frames its video, and the layers drawn over it. */
class StoryFrame(val fill: Boolean, val zoom: Float, val offsetX: Float, val offsetY: Float, val overlay: Bitmap)

class VideoExport(
    val clip: VideoClip,
    val info: VideoInfo,
    val maxSeconds: Int,
    val maxBytes: Int,
    val muted: Boolean = false,
    val frame: StoryFrame? = null,
)

/** Reads, plays and converts videos; tests bring their own. */
interface VideoTools {
    /** Null when the file isn't a video this phone can read. */
    suspend fun info(context: Context, source: String): VideoInfo?
    suspend fun picture(context: Context, source: String, atMs: Long, maxEdge: Int, exact: Boolean = false): Bitmap?
    suspend fun export(context: Context, export: VideoExport): PreparedVideo

    /** Plays [clip] over and over. */
    @Composable
    fun Player(clip: VideoClip, playing: Boolean, muted: Boolean, contentScale: ContentScale, modifier: Modifier, onReady: () -> Unit)
}

val LocalVideoTools = staticCompositionLocalOf<VideoTools> { PhoneVideoTools }

/** What fits in [maxBytes], leaving room for the sound and for an encoder that overshoots. */
internal fun videoBitrate(seconds: Double, maxBytes: Int): Int =
    (maxBytes * 8.0 * 0.85 / seconds.coerceAtLeast(1.0) - AUDIO_BITRATE).toInt().coerceIn(250_000, 5_000_000)

private val SIZES = listOf(1280 to 720, 960 to 540, 640 to 360, 480 to 270)

/**
 * Apollo takes up to 1280 x 720. A long video gets fewer pixels, which look better than blocks. Every new [attempt] goes a size down:
 * a busy picture has a lowest rate for its size, however little is asked for.
 */
internal fun videoSize(width: Int, height: Int, bitrate: Int, attempt: Int = 0): Pair<Int, Int> {
    val (long, short) = SIZES[((if (bitrate >= 1_500_000) 0 else 1) + attempt).coerceAtMost(SIZES.lastIndex)]
    val scale = minOf(1.0, long.toDouble() / maxOf(width, height), short.toDouble() / minOf(width, height))
    fun even(value: Int) = ((value * scale) / 2).toInt().coerceAtLeast(8) * 2
    return even(width) to even(height)
}

internal const val STORY_VIDEO_WIDTH = 720
internal const val STORY_VIDEO_HEIGHT = 1280
private const val AUDIO_BITRATE = 96_000
private const val TRIES = 3

@OptIn(UnstableApi::class)
internal object PhoneVideoTools : VideoTools {
    private val reading = Dispatchers.IO.limitedParallelism(2)

    private suspend fun <T> read(context: Context, source: String, block: MediaMetadataRetriever.() -> T?): T? = withContext(reading) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(source))
            retriever.block()
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    override suspend fun info(context: Context, source: String): VideoInfo? = read(context, source) {
        fun number(key: Int) = extractMetadata(key)?.toLongOrNull()
        val duration = number(MediaMetadataRetriever.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: return@read null
        val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: return@read null
        val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: return@read null
        val sideways = (number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) ?: 0) % 180 != 0L
        if (sideways) VideoInfo(duration, height, width) else VideoInfo(duration, width, height)
    }

    override suspend fun picture(context: Context, source: String, atMs: Long, maxEdge: Int, exact: Boolean): Bitmap? = read(context, source) {
        val option = if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        getScaledFrameAtTime(atMs * 1000, option, maxEdge, maxEdge)
    }

    override suspend fun export(context: Context, export: VideoExport): PreparedVideo {
        // A little under the limit: the sound's last block may run past the end.
        val endMs = minOf(export.clip.endMs, export.clip.startMs + export.maxSeconds * 1000L - 100)
        var bitrate = videoBitrate((endMs - export.clip.startMs) / 1000.0, export.maxBytes)
        repeat(TRIES) { attempt ->
            val file = File(context.cacheDir, "video-${UUID.randomUUID()}.mp4")
            try {
                convert(context, export, endMs, bitrate, attempt, file)
                val size = file.length()
                if (size <= export.maxBytes) {
                    val still = picture(context, Uri.fromFile(file).toString(), 0, 1280, exact = true) ?: error("Couldn't read this video.")
                    return withContext(Dispatchers.IO) { PreparedVideo(file.readBytes(), still.toJpeg()) }
                }
                bitrate = (bitrate * 0.9 * export.maxBytes / size).toInt()
            } finally {
                file.delete()
            }
        }
        error("This video is too large. Make it shorter and try again.")
    }

    private suspend fun convert(context: Context, export: VideoExport, endMs: Long, bitrate: Int, attempt: Int, file: File) = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { waiting ->
            val transformer = Transformer.Builder(context.applicationContext)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(
                    DefaultEncoderFactory.Builder(context.applicationContext)
                        .setRequestedVideoEncoderSettings(
                            VideoEncoderSettings.Builder()
                                .setBitrate(bitrate)
                                // Normally Android spends more on a busy picture than it was asked to.
                                .setBitrateMode(if (attempt > 0 || bitrate < 2_000_000) BITRATE_MODE_CBR else BITRATE_MODE_VBR)
                                .build(),
                        )
                        .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(AUDIO_BITRATE).build())
                        .build(),
                )
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (waiting.isActive) waiting.resume(Unit)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (waiting.isActive) waiting.resumeWithException(IllegalStateException("Couldn't prepare this video.", exportException))
                    }
                })
                .build()
            val source = MediaItem.Builder()
                .setUri(export.clip.source)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder().setStartPositionMs(export.clip.startMs).setEndPositionMs(endMs).build(),
                )
                .build()
            val item = EditedMediaItem.Builder(source)
                .setRemoveAudio(export.muted)
                .setEffects(Effects(emptyList(), effects(export, bitrate, attempt)))
                .build()
            val composition = Composition.Builder(EditedMediaItemSequence.Builder(item).build())
                // iPhones and Pixels record HDR, which H.264 can't carry.
                .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                .build()
            transformer.start(composition, file.absolutePath)
            waiting.invokeOnCancellation { context.mainExecutor.execute { transformer.cancel() } }
        }
    }

    private fun effects(export: VideoExport, bitrate: Int, attempt: Int): List<Effect> = buildList {
        add(FrameDropEffect.createDefaultFrameDropEffect(30f))
        val frame = export.frame
        if (frame == null) {
            val (width, height) = videoSize(export.info.width, export.info.height, bitrate, attempt)
            add(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT))
        } else {
            val layout = if (frame.fill) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT
            add(Presentation.createForWidthAndHeight(STORY_VIDEO_WIDTH, STORY_VIDEO_HEIGHT, layout))
            // Positions run from -1 to 1 here, upwards.
            val placed = Matrix().apply {
                postScale(frame.zoom, frame.zoom)
                postTranslate(frame.offsetX * 2, -frame.offsetY * 2)
            }
            if (!placed.isIdentity) add(MatrixTransformation { placed })
            add(OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(frame.overlay))))
        }
    }

    @Composable
    override fun Player(
        clip: VideoClip,
        playing: Boolean,
        muted: Boolean,
        contentScale: ContentScale,
        modifier: Modifier,
        onReady: () -> Unit,
    ) {
        val context = LocalContext.current
        val ready by rememberUpdatedState(onReady)
        var size by remember(clip.source) { mutableStateOf<Size?>(null) }
        val player = remember(clip.source) {
            ExoPlayer.Builder(context.applicationContext)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .build()
                .apply { repeatMode = Player.REPEAT_MODE_ONE }
        }
        DisposableEffect(player) {
            val listener = object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0) size = Size(videoSize.width * videoSize.pixelWidthHeightRatio, videoSize.height.toFloat())
                }

                override fun onRenderedFirstFrame() = ready()

                // The still picture stays; converting it later says what is wrong.
                override fun onPlayerError(error: PlaybackException) = Unit
            }
            player.addListener(listener)
            onDispose {
                player.removeListener(listener)
                player.release()
            }
        }
        LaunchedEffect(player, clip.startMs, clip.endMs) {
            player.setMediaItem(
                MediaItem.Builder()
                    .setUri(clip.source)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder().setStartPositionMs(clip.startMs).setEndPositionMs(clip.endMs).build(),
                    )
                    .build(),
            )
            player.prepare()
        }
        LaunchedEffect(player, playing) { player.playWhenReady = playing }
        LaunchedEffect(player, muted) { player.volume = if (muted) 0f else 1f }
        PlayerSurface(
            player = player,
            // Unlike a SurfaceView this one follows clipping, zooming and page animations.
            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            modifier = modifier.resizeWithContentScale(contentScale, size),
        )
    }
}

internal fun Bitmap.toJpeg(quality: Int = 85): ByteArray = try {
    ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
} finally {
    recycle()
}
