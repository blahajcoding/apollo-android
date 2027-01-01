package dev.blahaj.apollo.ui.chat

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.AppSnackbarHost
import dev.blahaj.apollo.ui.components.CenterLoading
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen photo viewer modal. Shows the entire image at its true aspect ratio
 * ([ContentScale.Fit]), never cropped. When [viewOnce] is true, download and share
 * controls are hidden and screenshots are blocked. [busy] says what is being done with the photo, while it takes.
 */
@Composable
fun ChatPhotoViewerDialog(
    photoSource: ChatPhotoSource,
    viewOnce: Boolean = false,
    busy: String? = null,
    onClose: () -> Unit,
    onDownload: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = if (viewOnce) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
        ),
    ) {
        ChatPhotoViewerContent(
            photoSource = photoSource,
            viewOnce = viewOnce,
            busy = busy,
            onClose = onClose,
            onDownload = onDownload,
            onShare = onShare,
        )
    }
}

@Composable
fun ChatPhotoViewerContent(
    photoSource: ChatPhotoSource,
    viewOnce: Boolean = false,
    busy: String? = null,
    onClose: () -> Unit,
    onDownload: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var decoded by remember(photoSource) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(photoSource) { mutableStateOf(false) }

    LaunchedEffect(photoSource) {
        decoded = null
        failed = false
        if (photoSource is ChatPhotoSource.Url) return@LaunchedEffect
        val bitmap: Bitmap? = withContext(Dispatchers.Default) {
            when (photoSource) {
                is ChatPhotoSource.Bytes -> BitmapFactory.decodeByteArray(photoSource.bytes, 0, photoSource.bytes.size)
                is ChatPhotoSource.Base64 -> decodeChatBase64(photoSource.data, maxEdge = 2400)
                is ChatPhotoSource.Url -> null
            }
        }
        if (bitmap != null) decoded = bitmap.asImageBitmap() else failed = true
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when {
            failed -> Text(
                text = "Couldn't load photo",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White,
            )
            photoSource is ChatPhotoSource.Url -> {
                var urlFailed by remember(photoSource.url) { mutableStateOf(false) }
                if (urlFailed) {
                    Text(
                        text = "Couldn't load photo",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                    )
                } else {
                    AsyncImage(
                        model = photoSource.url,
                        contentDescription = if (viewOnce) "View-once photo" else "Full-screen photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                        onError = { urlFailed = true },
                    )
                }
            }
            decoded != null -> Image(
                bitmap = decoded!!,
                contentDescription = if (viewOnce) "View-once photo" else "Full-screen photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            else -> CenterLoading()
        }

        // Top overlaid circular controls matching the iOS viewer.
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ViewerOverlayButton(
                icon = R.drawable.ic_close,
                contentDescription = "Close photo",
                onClick = onClose,
            )
            if (viewOnce) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.55f),
                ) {
                    Text(
                        text = "View once",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onDownload != null) {
                        ViewerOverlayButton(
                            icon = R.drawable.ic_arrow_downward,
                            contentDescription = "Download photo",
                            enabled = busy == null,
                            onClick = onDownload,
                        )
                    }
                    if (onDownload != null && onShare != null) {
                        Spacer(Modifier.width(10.dp))
                    }
                    if (onShare != null) {
                        ViewerOverlayButton(
                            icon = R.drawable.ic_share,
                            contentDescription = "Share photo",
                            enabled = busy == null,
                            onClick = onShare,
                        )
                    }
                }
            }
        }

        // The dialog is a window of its own, over the one the app shows its messages in.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            LocalSnackbar.current.hostState?.let { AppSnackbarHost(it) }
            if (busy != null) BusyToast(busy)
        }
    }
}

@Composable
private fun BusyToast(text: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = scheme.inverseSurface,
        contentColor = scheme.inverseOnSurface,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(color = scheme.inversePrimary, strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ViewerOverlayButton(
    icon: Int,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.52f)),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Saves JPEG bytes into the device's Pictures/Apollo gallery folder. */
suspend fun saveChatPhotoToGallery(
    context: Context,
    bytes: ByteArray,
    contentType: String = "image/jpeg",
    fileName: String = "apollo_${System.currentTimeMillis()}.jpg",
): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, contentType)
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Apollo")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Couldn't create gallery file.")
        try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IOException("Couldn't write photo.")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            Unit
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}

/** Writes JPEG bytes into app cache and launches an Android share chooser. */
suspend fun shareChatPhoto(
    context: Context,
    bytes: ByteArray,
    seq: Long?,
): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(context.cacheDir, "shared_photos").apply { mkdirs() }
        val file = File(dir, "apollo_photo_${seq ?: System.currentTimeMillis()}.jpg")
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(
                Intent.createChooser(intent, "Share photo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
