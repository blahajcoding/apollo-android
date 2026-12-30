package dev.blahaj.apollo.ui.video

import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.chat.formatDuration
import dev.blahaj.apollo.ui.components.MediaIconButton
import dev.blahaj.apollo.ui.nav.LocalAppLayout
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import dev.blahaj.apollo.ui.nav.aboveFold
import dev.blahaj.apollo.ui.nav.belowFold
import dev.blahaj.apollo.ui.stories.apolloVideoPlayer
import dev.blahaj.apollo.ui.theme.MediaColors
import kotlinx.coroutines.delay

data class ChatVideoUi(
    val playing: Boolean = false,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
)

/** A chat video over the whole screen. */
@OptIn(UnstableApi::class)
@Composable
fun ChatVideoScreen(seq: Long) {
    val repo = LocalRepo.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val url = remember(seq) { repo.messageVideoUrl(seq) }
    if (url == null) {
        ChatVideoContent(ChatVideoUi(loading = false, failed = true), onClose = nav::back)
        return
    }
    // Turning or unfolding the device starts this screen over. The video goes on where it was, and stays paused if it was.
    var savedPosition by rememberSaveable(url) { mutableLongStateOf(0L) }
    var savedPlaying by rememberSaveable(url) { mutableStateOf(true) }
    var ui by remember(url) { mutableStateOf(ChatVideoUi()) }
    val player = remember(url) {
        apolloVideoPlayer(context, url).apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setHandleAudioBecomingNoisy(true)
            if (savedPosition > 0) seekTo(savedPosition)
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                ui = ui.copy(
                    playing = player.isPlaying,
                    loading = player.playbackState == Player.STATE_BUFFERING,
                    positionMs = player.currentPosition.coerceAtLeast(0),
                    durationMs = player.duration.coerceAtLeast(0),
                )
            }

            override fun onPlayerError(error: PlaybackException) {
                ui = ui.copy(failed = true, loading = false)
            }
        }
        player.addListener(listener)
        player.prepare()
        if (savedPlaying) player.play()
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, ui.playing) {
        while (ui.playing) {
            ui = ui.copy(positionMs = player.currentPosition.coerceAtLeast(0))
            savedPosition = ui.positionMs
            delay(50)
        }
    }
    val onTop = LocalPageOnTop.current
    LaunchedEffect(onTop) { if (!onTop) player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    val window = LocalActivity.current?.window
    DisposableEffect(window, ui.playing) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (ui.playing) window?.addFlags(flag)
        onDispose { window?.clearFlags(flag) }
    }
    ChatVideoContent(
        ui = ui,
        onClose = nav::back,
        onToggle = {
            savedPlaying = !player.isPlaying
            if (player.isPlaying) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                player.play()
            }
        },
        onSeek = {
            savedPosition = it
            player.seekTo(it)
        },
        onRetry = {
            ui = ChatVideoUi()
            player.prepare()
            player.play()
        },
    ) {
        VideoSurface(player)
    }
}

@kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChatVideoContent(
    ui: ChatVideoUi,
    onClose: () -> Unit = {},
    onToggle: () -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onRetry: () -> Unit = {},
    surface: @Composable () -> Unit = {},
) {
    var controls by remember { mutableStateOf(true) }
    LaunchedEffect(controls, ui.playing) {
        if (controls && ui.playing) {
            delay(2_500)
            controls = false
        }
    }
    // Nothing is in their way below the fold, so they stay.
    val shown = controls || !ui.playing || LocalAppLayout.current.tabletop != null
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { controls = !controls } }
            .semantics {
                contentDescription = "Video"
                onClick("Show controls") {
                    controls = true
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.align(Alignment.TopCenter).aboveFold(), contentAlignment = Alignment.Center) { surface() }
        if (ui.failed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Couldn't play this video.", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                Button(shapes = ButtonDefaults.shapes(), onClick = onRetry, modifier = Modifier.padding(start = 12.dp)) { Text("Try again") }
            }
        } else if (ui.loading) {
            LoadingIndicator(color = Color.White, modifier = Modifier.size(56.dp))
        }
        AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                MediaIconButton(
                    icon = R.drawable.ic_close,
                    label = "Close video",
                    onClick = onClose,
                    modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                )
                if (!ui.failed && ui.durationMs > 0) {
                    Box(Modifier.align(Alignment.BottomCenter).belowFold(), contentAlignment = Alignment.Center) {
                        VideoControls(ui, onToggle, onSeek, Modifier.widthIn(max = 640.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoControls(ui: ChatVideoUi, onToggle: () -> Unit, onSeek: (Long) -> Unit, modifier: Modifier) {
    var dragged by remember { mutableStateOf(false) }
    var target by remember { mutableFloatStateOf(0f) }
    val position = if (dragged) target.toLong() else ui.positionMs
    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MediaColors.control)
            .padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onToggle, modifier = Modifier.size(56.dp)) {
            Icon(
                painterResource(if (ui.playing) R.drawable.ic_pause_filled else R.drawable.ic_play_arrow_filled),
                contentDescription = if (ui.playing) "Pause" else "Play",
                tint = Color.White,
            )
        }
        Slider(
            value = position.toFloat().coerceIn(0f, ui.durationMs.toFloat()),
            onValueChange = {
                dragged = true
                target = it
            },
            onValueChangeFinished = {
                onSeek(target.toLong())
                dragged = false
            },
            valueRange = 0f..ui.durationMs.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = MediaColors.progressFill,
                inactiveTrackColor = MediaColors.progressTrack,
            ),
            modifier = Modifier.weight(1f).semantics {
                contentDescription = "Position"
                stateDescription = formatDuration(position / 1000.0)
            },
        )
        Text(
            text = formatDuration((ui.durationMs - position).coerceAtLeast(0) / 1000.0),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = Color.White,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
