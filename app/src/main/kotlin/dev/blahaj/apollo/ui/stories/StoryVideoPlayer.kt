package dev.blahaj.apollo.ui.stories

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.compose.PlayerSurface
import dev.blahaj.apollo.client.DEFAULT_APOLLO_BASE_URL
import dev.blahaj.apollo.data.SessionStore
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient

/**
 * Authenticated ExoPlayer surface for story video. The Bearer header is attached only to requests
 * whose host matches the Apollo API host; the player releases on dispose and starts unmuted.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun StoryVideoPlayer(
    url: String,
    active: Boolean,
    paused: Boolean,
    muted: Boolean,
    modifier: Modifier = Modifier,
    onReady: () -> Unit = {},
    onDuration: (Long) -> Unit = {},
    onPosition: (Long) -> Unit = {},
    onEnded: () -> Unit = {},
    onError: (String) -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val currentMuted = rememberUpdatedState(muted)
    val currentOnReady = rememberUpdatedState(onReady)
    val currentOnDuration = rememberUpdatedState(onDuration)
    val currentOnPosition = rememberUpdatedState(onPosition)
    val currentOnEnded = rememberUpdatedState(onEnded)
    val currentOnError = rememberUpdatedState(onError)

    val player = remember(url) {
        apolloVideoPlayer(context, url)
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        currentOnReady.value()
                        currentOnDuration.value(player.duration.coerceAtLeast(0L))
                    }
                    Player.STATE_ENDED -> currentOnEnded.value()
                    else -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                currentOnError.value(error.message ?: "Couldn't play this video.")
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player, active, paused) {
        if (active) {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.playWhenReady = !paused
        } else {
            player.playWhenReady = false
            if (player.isPlaying) player.pause()
        }
    }

    LaunchedEffect(player, muted) {
        player.volume = if (muted) 0f else 1f
    }

    LaunchedEffect(player) {
        while (isActive) {
            if (player.playbackState == Player.STATE_READY) {
                currentOnPosition.value(player.currentPosition.coerceAtLeast(0L))
            }
            delay(50)
        }
    }

    PlayerSurface(player = player, modifier = modifier)
}

/** Not yet prepared. The session goes only to Apollo's own server. */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun apolloVideoPlayer(context: Context, url: String): ExoPlayer {
    val apiHost = runCatching { URI(DEFAULT_APOLLO_BASE_URL).host }.getOrNull()
    val token = runCatching { SessionStore(context.applicationContext).getToken() }.getOrNull()
    val http = OkHttpClient.Builder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            if (!token.isNullOrEmpty() && request.url.isHttps && request.url.host.equals(apiHost, ignoreCase = true)) {
                chain.proceed(request.newBuilder().header("Authorization", "Bearer $token").build())
            } else {
                chain.proceed(request)
            }
        }
        .build()
    return ExoPlayer.Builder(context.applicationContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(http)))
        .build()
        .apply {
            volume = 1f
            setMediaItem(MediaItem.fromUri(url))
        }
}
