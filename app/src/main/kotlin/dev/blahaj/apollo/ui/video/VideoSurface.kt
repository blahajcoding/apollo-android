package dev.blahaj.apollo.ui.video

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale

/** The picture of [player] in its own shape. A bare [PlayerSurface] stretches it over all the space it gets, so every video goes through here. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(player: Player, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit) {
    var size by remember(player) { mutableStateOf(player.videoSize.shape()) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoSize.shape()?.let { size = it }
            }
        }
        player.addListener(listener)
        player.videoSize.shape()?.let { size = it }
        onDispose { player.removeListener(listener) }
    }
    PlayerSurface(
        player = player,
        // Unlike a SurfaceView this one follows clipping, zooming and page animations.
        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
        modifier = modifier.fillMaxSize().resizeWithContentScale(contentScale, size).alpha(if (size == null) 0f else 1f),
    )
}

@OptIn(UnstableApi::class)
private fun VideoSize.shape(): Size? = if (width > 0 && height > 0) Size(width * pixelWidthHeightRatio, height.toFloat()) else null
