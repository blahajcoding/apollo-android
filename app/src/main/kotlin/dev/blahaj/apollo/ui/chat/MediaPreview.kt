package dev.blahaj.apollo.ui.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.MAX_CHAT_VIDEO_BYTES
import dev.blahaj.apollo.client.MAX_CHAT_VIDEO_SECONDS
import dev.blahaj.apollo.data.Outgoing
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.data.PreparedVideo
import dev.blahaj.apollo.data.VideoSource
import dev.blahaj.apollo.data.VideoToSend
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.video.LocalVideoTools
import dev.blahaj.apollo.ui.video.TrimBar
import dev.blahaj.apollo.ui.video.VideoClip
import dev.blahaj.apollo.ui.video.VideoExport
import dev.blahaj.apollo.ui.video.VideoInfo
import dev.blahaj.apollo.ui.video.VideoTools
import dev.blahaj.apollo.ui.video.toJpeg
import java.util.UUID

const val MAX_CHAT_MEDIA = 10

/** A picked photo or video. [picture] is the photo itself, or a still of the video. */
@Stable
class MediaDraft(val picture: ByteArray, val video: Video? = null) {
    val id: String = UUID.randomUUID().toString()

    @Stable
    class Video(val source: String, val info: VideoInfo) {
        var startMs by mutableLongStateOf(0L)
        var endMs by mutableLongStateOf(minOf(info.durationMs, MAX_CHAT_VIDEO_SECONDS * 1000L))
        val clip get() = VideoClip(source, startMs, endMs)
    }
}

/** Null when it can't be read. */
internal suspend fun readMedia(context: Context, tools: VideoTools, uri: Uri): MediaDraft? {
    if (context.contentResolver.getType(uri)?.startsWith("video/") != true) return encodeChatPhoto(context, uri)?.let { MediaDraft(it) }
    // It is converted when its turn comes, which may be after this screen, or even the app, was closed.
    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    val source = uri.toString()
    val info = tools.info(context, source) ?: return null
    val still = tools.picture(context, source, 0, 1080, exact = true) ?: return null
    return MediaDraft(still.toJpeg(), MediaDraft.Video(source, info))
}

/**
 * What goes out, in order. Apollo takes one photo or video per message, so with several of them the caption is a message of its own,
 * at the very end; a single one carries it itself.
 */
internal fun outgoingMedia(context: Context, tools: VideoTools, media: List<MediaDraft>, caption: String, viewOnce: Boolean): List<Outgoing> {
    val words = caption.trim().ifEmpty { null }
    val alone = words.takeIf { media.size == 1 }
    val items = media.map { item ->
        val video = item.video ?: return@map Outgoing(text = alone, photoJpeg = item.picture, snap = viewOnce.takeIf { it })
        val source = VideoSource(video.source, video.startMs, video.endMs, video.info.durationMs, video.info.width, video.info.height)
        Outgoing(
            text = alone,
            video = VideoToSend((video.endMs - video.startMs) / 1000.0, item.picture, source) { exportChatVideo(context.applicationContext, tools, source) },
        )
    }
    return if (words != null && media.size > 1) items + Outgoing(text = words) else items
}

internal suspend fun exportChatVideo(context: Context, tools: VideoTools, source: VideoSource): PreparedVideo = tools.export(
    context,
    VideoExport(
        clip = VideoClip(source.uri, source.startMs, source.endMs),
        info = VideoInfo(source.durationMs, source.width, source.height),
        maxSeconds = MAX_CHAT_VIDEO_SECONDS,
        maxBytes = MAX_CHAT_VIDEO_BYTES,
    ),
)

/** Everything that was picked, before it is sent. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MediaPreviewSheet(
    media: List<MediaDraft>,
    loading: Boolean,
    onRemove: (MediaDraft) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
    onSend: (caption: String, viewOnce: Boolean) -> Unit,
) {
    val title = when {
        media.size > 1 -> "${media.size} items"
        media.singleOrNull()?.video != null -> "Video"
        else -> "Photo"
    }
    ApolloSheet(title = title, onDismiss = onDismiss, fullHeight = true, scrolls = false) {
        MediaPreviewContent(media, loading, onRemove, onAdd, onSend)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MediaPreviewContent(
    media: List<MediaDraft>,
    loading: Boolean,
    onRemove: (MediaDraft) -> Unit,
    onAdd: () -> Unit,
    onSend: (caption: String, viewOnce: Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var caption by rememberSaveable { mutableStateOf("") }
    var viewOnce by rememberSaveable { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<String?>(null) }
    val shown = media.firstOrNull { it.id == chosen } ?: media.firstOrNull()
    val photosOnly = media.none { it.video != null }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Above the keyboard there may be no room for a picture that fills the rest.
        val roomy = maxHeight >= 480.dp
        Column(if (roomy) Modifier.fillMaxSize() else Modifier.verticalScroll(rememberScrollState())) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (roomy) Modifier.weight(1f) else Modifier.height(160.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (shown != null) LargePreview(shown) else CenterLoading()
            }
            shown?.video?.let { video ->
                Spacer(Modifier.height(12.dp))
                TrimBar(
                    source = video.source,
                    durationMs = video.info.durationMs,
                    startMs = video.startMs,
                    endMs = video.endMs,
                    maxMs = MAX_CHAT_VIDEO_SECONDS * 1000L,
                    frameColor = scheme.primary,
                    onFrameColor = scheme.onPrimary,
                    onChange = { start, end ->
                        video.startMs = start
                        video.endMs = end
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                items(media, key = { it.id }) { item ->
                    Thumbnail(
                        item = item,
                        label = "${if (item.video != null) "Video" else "Photo"} ${media.indexOf(item) + 1} of ${media.size}",
                        chosen = item === shown && media.size > 1,
                        onChoose = { chosen = item.id },
                        onRemove = if (media.size > 1) ({ onRemove(item) }) else null,
                        modifier = Modifier.animateItem(),
                    )
                }
                if (loading) {
                    item(key = "loading") { Box(Modifier.size(THUMBNAIL), Alignment.Center) { LoadingIndicator(Modifier.size(36.dp)) } }
                } else if (media.size < MAX_CHAT_MEDIA) {
                    item(key = "add") {
                        Box(
                            modifier = Modifier
                                .size(THUMBNAIL)
                                .clip(RoundedCornerShape(16.dp))
                                .background(scheme.secondaryContainer)
                                .clickable(role = Role.Button, onClick = onAdd)
                                .semantics { contentDescription = "Add photos or videos" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = scheme.onSecondaryContainer)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            LabeledField(
                label = null,
                value = caption,
                onValueChange = { caption = it },
                placeholder = "Caption",
                singleLine = true,
            )
            if (photosOnly) {
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("View once", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (media.size > 1) "The photos disappear after they're opened." else "The photo disappears after it's opened.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = viewOnce, onCheckedChange = { viewOnce = it })
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                shapes = ButtonDefaults.shapes(),
                onClick = { onSend(caption, viewOnce && photosOnly) },
                enabled = media.isNotEmpty() && !loading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (media.size > 1) "Send ${media.size}" else "Send")
            }
        }
    }
}

private val THUMBNAIL: Dp = 72.dp

@Composable
private fun draftPicture(item: MediaDraft, edge: Int): ImageBitmap? {
    val picture by produceState<ImageBitmap?>(null, item) { value = Photos.decode(item.picture, edge)?.asImageBitmap() }
    return picture
}

@Composable
private fun LargePreview(item: MediaDraft) {
    draftPicture(item, 1080)?.let {
        Image(
            bitmap = it,
            contentDescription = if (item.video != null) "Selected video" else "Selected photo",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
    val video = item.video ?: return
    var playing by remember(item) { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(role = Role.Button, onClickLabel = if (playing) "Pause" else "Play") { playing = !playing },
        contentAlignment = Alignment.Center,
    ) {
        // Starts silent on the still picture, so nothing plays aloud unasked.
        LocalVideoTools.current.Player(video.clip, playing, muted = false, ContentScale.Fit, Modifier.fillMaxSize(), onReady = {})
        if (!playing) PlayBadge()
    }
}

/** The usual sign on a video that isn't playing. */
@Composable
internal fun PlayBadge(size: Dp = 56.dp) {
    Box(Modifier.size(size).background(MediaColors.control, CircleShape), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_play_arrow_filled),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(size / 2),
        )
    }
}

@Composable
private fun Thumbnail(
    item: MediaDraft,
    label: String,
    chosen: Boolean,
    onChoose: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.size(THUMBNAIL)) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(scheme.surfaceContainerHighest)
                .then(if (chosen) Modifier.border(3.dp, scheme.primary, shape) else Modifier)
                .clickable(role = Role.Button, onClick = onChoose)
                .semantics {
                    contentDescription = label
                    selected = chosen
                },
        ) {
            draftPicture(item, 240)?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().padding(if (chosen) 5.dp else 0.dp).clip(RoundedCornerShape(if (chosen) 11.dp else 16.dp)),
                )
            }
            item.video?.let {
                DurationChip((it.endMs - it.startMs) / 1000.0, Modifier.align(Alignment.BottomStart).padding(8.dp))
            }
        }
        if (onRemove != null) {
            // A larger area than it looks, for the finger.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(36.dp)
                    .clickable(role = Role.Button, onClick = onRemove)
                    .semantics { contentDescription = "Remove $label" },
                contentAlignment = Alignment.TopEnd,
            ) {
                Box(Modifier.padding(4.dp).size(22.dp).background(MediaColors.control, CircleShape), Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
internal fun DurationChip(seconds: Double, modifier: Modifier = Modifier) {
    Text(
        text = formatDuration(seconds),
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = Color.White,
        modifier = modifier.background(MediaColors.control, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
