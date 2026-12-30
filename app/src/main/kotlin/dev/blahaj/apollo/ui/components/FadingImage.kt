package dev.blahaj.apollo.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.asPainter
import coil3.memory.MemoryCache
import dev.blahaj.apollo.ui.theme.reducedMotion
import java.util.WeakHashMap

/** Image already in memory, so a tile that scrolls back into view can draw it on its first frame. */
internal fun cachedImage(context: Context, model: Any?): coil3.Image? {
    if (model !is String) return null
    return SingletonImageLoader.get(context).memoryCache?.get(MemoryCache.Key(model))?.image
}

private object DisplayedImages {
    val bitmaps = WeakHashMap<Bitmap, Boolean>()
    val missing = LruCache<String, Boolean>(256)

    fun bitmapShown(bitmap: Bitmap): Boolean = synchronized(this) { bitmaps.containsKey(bitmap) }
    fun markBitmap(bitmap: Bitmap) = synchronized(this) { bitmaps[bitmap] = true }

    fun isMissing(model: Any?): Boolean = model is String && synchronized(this) { missing.get(model) == true }

    fun setMissing(model: Any?, value: Boolean) {
        if (model !is String) return
        synchronized(this) {
            if (value) missing.put(model, true) else missing.remove(model)
        }
    }

    fun clear() = synchronized(this) {
        bitmaps.clear()
        missing.evictAll()
    }
}

internal fun clearDisplayedImages() = DisplayedImages.clear()

/** Starts at zero even when the image is already ready on the first composition. */
@Composable
internal fun rememberImageFade(ready: Boolean, key: Any?, instant: Boolean = false): State<Float> {
    val reduced = reducedMotion()
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val alpha = remember(key) { Animatable(if (ready && (instant || reduced)) 1f else 0f) }
    LaunchedEffect(alpha, ready, reduced) {
        when {
            !ready -> alpha.snapTo(0f)
            reduced || instant -> alpha.snapTo(1f)
            else -> alpha.animateTo(1f, spec)
        }
    }
    return alpha.asState()
}

private enum class LoadState { Loading, Loaded, Failed }

/**
 * An image over a neutral surface. Loading never shows the fallback art; [fallback] is only for
 * images that don't exist or couldn't be loaded. Images already in memory appear immediately.
 */
@Composable
internal fun FadingImage(
    model: Any?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    background: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    imageModifier: Modifier = Modifier,
    onSuccess: ((coil3.Image) -> Unit)? = null,
    fallback: (@Composable BoxScope.() -> Unit)? = null,
) {
    key(model) {
        val context = LocalContext.current
        val cached = remember { cachedImage(context, model) }
        val bitmap = model as? Bitmap
        val instant = remember {
            cached != null || (bitmap != null && DisplayedImages.bitmapShown(bitmap))
        }
        var load by remember {
            mutableStateOf(
                when {
                    model == null -> LoadState.Failed
                    bitmap != null -> LoadState.Loaded
                    cached != null -> LoadState.Loaded
                    DisplayedImages.isMissing(model) -> LoadState.Failed
                    else -> LoadState.Loading
                },
            )
        }
        val initiallyFailed = remember { load == LoadState.Failed }
        val alpha = rememberImageFade(ready = load == LoadState.Loaded, key = model, instant = instant)
        val fallbackAlpha = rememberImageFade(
            ready = load == LoadState.Failed,
            key = model,
            instant = initiallyFailed,
        )
        LaunchedEffect(bitmap) {
            if (bitmap != null) {
                DisplayedImages.markBitmap(bitmap)
                onSuccess?.invoke(bitmap.asImage())
            } else if (cached != null) {
                onSuccess?.invoke(cached)
            }
        }
        Box(modifier = modifier.background(background), contentAlignment = Alignment.Center) {
            if (load == LoadState.Failed && fallback != null) {
                Box(
                    modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = fallbackAlpha.value.coerceIn(0f, 1f) },
                    contentAlignment = Alignment.Center,
                    content = fallback,
                )
            }
            val imageLayer = Modifier
                .fillMaxSize()
                .then(imageModifier)
                .graphicsLayer { this.alpha = alpha.value.coerceIn(0f, 1f) }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = imageLayer,
                )
            } else if (model != null) {
                // Keep the memory-cached picture visible while Coil attaches its own request.
                if (cached != null && load != LoadState.Failed) {
                    val painter = remember(cached) { cached.asPainter(context) }
                    Image(
                        painter = painter,
                        contentDescription = null,
                        contentScale = contentScale,
                        modifier = imageLayer,
                    )
                }
                AsyncImage(
                    model = model,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    onSuccess = { success: AsyncImagePainter.State.Success ->
                        DisplayedImages.setMissing(model, false)
                        load = LoadState.Loaded
                        onSuccess?.invoke(success.result.image)
                    },
                    onError = {
                        if (cached == null) {
                            DisplayedImages.setMissing(model, true)
                            load = LoadState.Failed
                        }
                    },
                    modifier = imageLayer,
                )
            }
        }
    }
}
