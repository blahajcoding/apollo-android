package dev.blahaj.apollo.ui.compose_story

import android.Manifest
import android.annotation.SuppressLint
import androidx.camera.core.Camera
import androidx.camera.core.MirrorMode
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.blahaj.apollo.client.MAX_STORY_VIDEO_SECONDS
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.ui.chat.formatDuration
import dev.blahaj.apollo.ui.nav.PageBackHandler
import dev.blahaj.apollo.ui.nav.aboveFold
import dev.blahaj.apollo.ui.nav.belowFold
import dev.blahaj.apollo.ui.video.ClipPhase
import dev.blahaj.apollo.ui.video.ClipRecorder
import dev.blahaj.apollo.ui.video.ClipRecording
import dev.blahaj.apollo.ui.video.LocalVideoTools
import dev.blahaj.apollo.ui.video.slideZoom
import dev.blahaj.apollo.ui.video.toJpeg
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.takePicture
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import coil3.compose.AsyncImage
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.MediaIconButton
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.theme.MediaColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CameraPermissionState { Granted, NotGranted, PermanentlyDenied }

enum class CameraFlash(val icon: Int, val value: Int, val label: String) {
    Off(R.drawable.ic_flash_off, ImageCapture.FLASH_MODE_OFF, "Flash off"),
    Auto(R.drawable.ic_flash_auto, ImageCapture.FLASH_MODE_AUTO, "Flash auto"),
    On(R.drawable.ic_flash_on, ImageCapture.FLASH_MODE_ON, "Flash on");

    fun next(): CameraFlash = entries[(ordinal + 1) % entries.size]
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class MorphShape(private val morph: Morph, private val progress: () -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress = progress())
        val matrix = Matrix().apply { scale(size.width, size.height) }
        path.transform(matrix)
        return Outline.Generic(path)
    }
}

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val nav = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val repo = LocalRepo.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { StoryDraftStore(File(context.filesDir, "story_drafts")) }
    val prefs = remember(context) { context.getSharedPreferences("story_prefs", Context.MODE_PRIVATE) }
    val audience = remember(prefs) { SharedStoryAudiencePreference(prefs) }

    fun hasCameraPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var permission by remember {
        mutableStateOf(if (hasCameraPermission()) CameraPermissionState.Granted else CameraPermissionState.NotGranted)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permission = if (granted) {
            prefs.edit().putBoolean("camera_asked", true).apply()
            CameraPermissionState.Granted
        } else {
            prefs.edit().putBoolean("camera_asked", true).apply()
            val activity = context as? Activity
            val rationale = activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true
            if (rationale) CameraPermissionState.NotGranted else CameraPermissionState.PermanentlyDenied
        }
    }

    var flash by rememberSaveable { mutableStateOf(CameraFlash.Off) }
    var front by rememberSaveable { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var lastPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val videoTools = LocalVideoTools.current
    val videoCapture = remember {
        val recorder = Recorder.Builder()
            // As many pixels as a story can have.
            .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)))
            .build()
        VideoCapture.Builder(recorder).setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY).build()
    }
    var canRecord by remember { mutableStateOf(false) }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(flash) {
        imageCapture.flashMode = flash.value
    }

    LaunchedEffect(permission, front) {
        if (permission != CameraPermissionState.Granted) return@LaunchedEffect
        surfaceRequest = null
        val provider = ProcessCameraProvider.awaitInstance(context)
        val preview = Preview.Builder().build().apply {
            setSurfaceProvider { request -> surfaceRequest = request }
        }
        val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        try {
            provider.unbindAll()
            camera = try {
                provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture, videoCapture).also { canRecord = true }
            } catch (_: IllegalArgumentException) {
                // Some phones can't do all three at once; photos still work.
                canRecord = false
                provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            }
        } catch (e: Exception) {
            snackbar.show(e.message ?: "Couldn't open the camera.")
        }
        try {
            awaitCancellation()
        } finally {
            camera = null
            canRecord = false
            provider.unbindAll()
        }
    }

    fun openEditor(file: File, mirrored: Boolean) {
        val id = store.newId()
        val draft = StoryDraft(
            id = id,
            clientId = id,
            backgroundImagePath = file.absolutePath,
            backgroundExifRotation = StoryBakery.readExifRotation(file.absolutePath),
            backgroundMirrored = mirrored,
            isPublic = audience.lastPublic,
        )
        store.save(draft)
        lastPhotoPath = file.absolutePath
        nav.go(Route.PhotoEditor(id))
    }

    fun openVideo(source: String, file: File?) {
        capturing = true
        scope.launch {
            val info = videoTools.info(context, source)
            val still = info?.let { videoTools.picture(context, source, 0, Photos.UPLOAD_EDGE, exact = true) }
            capturing = false
            if (info == null || still == null) {
                file?.delete()
                snackbar.show("Couldn't open that video.")
                return@launch
            }
            val poster = store.newMediaFile("jpg")
            withContext(Dispatchers.IO) { poster.writeBytes(still.toJpeg()) }
            val id = store.newId()
            store.save(
                StoryDraft(
                    id = id,
                    clientId = id,
                    backgroundImagePath = poster.absolutePath,
                    video = DraftVideo(
                        source = source,
                        durationMs = info.durationMs,
                        width = info.width,
                        height = info.height,
                        endMs = minOf(info.durationMs, MAX_STORY_VIDEO_SECONDS * 1000L),
                    ),
                    isPublic = audience.lastPublic,
                ),
            )
            lastPhotoPath = poster.absolutePath
            nav.go(Route.PhotoEditor(id))
        }
    }

    var silent by remember { mutableStateOf(false) }
    fun mayHear() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        prefs.edit().putBoolean("microphone_asked", true).apply()
        snackbar.show(if (granted) "Hold the button to record" else "Hold the button to record without sound")
    }
    val clip = remember {
        ClipRecording(
            scope = scope,
            maxMs = MAX_STORY_VIDEO_SECONDS * 1000L,
            newRecorder = {
                when {
                    !canRecord -> null.also { snackbar.show("The camera can't record video right now.") }
                    // Asked once; without it videos have no sound.
                    !mayHear() && !prefs.getBoolean("microphone_asked", false) -> null.also { microphone.launch(Manifest.permission.RECORD_AUDIO) }
                    else -> {
                        silent = !mayHear()
                        CameraClipRecorder(context, videoCapture.output, store.newMediaFile("mp4"), sound = !silent) { on ->
                            camera?.cameraControl?.enableTorch(on && flash == CameraFlash.On)
                        }
                    }
                }
            },
            onProblem = { snackbar.show(it) },
            onClip = { file -> openVideo(Uri.fromFile(file).toString(), file) },
        )
    }
    DisposableEffect(clip) { onDispose { clip.drop() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { clip.stop() }
    PageBackHandler(enabled = clip.recording) { clip.drop() }
    var zoomFrom by remember { mutableFloatStateOf(1f) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (context.contentResolver.getType(uri)?.startsWith("video/") == true) {
            // Read where it is: a copy of a long video could fill the phone.
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            openVideo(uri.toString(), null)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val extension = if (context.contentResolver.getType(uri)?.contains("png") == true) "png" else "jpg"
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error("Couldn't read that photo.")
                    store.copyToMedia(input, extension)
                }.getOrNull()
            }
            if (copied == null) {
                snackbar.show("Couldn't open that photo.")
                return@launch
            }
            openEditor(copied, mirrored = false)
        }
    }

    fun takePhoto() {
        if (capturing) return
        capturing = true
        val file = store.newMediaFile("jpg")
        scope.launch {
            try {
                val options = ImageCapture.OutputFileOptions.Builder(file).build()
                imageCapture.takePicture(options)
                capturing = false
                openEditor(file, mirrored = front)
            } catch (e: Exception) {
                file.delete()
                capturing = false
                snackbar.show(e.message ?: "Couldn't take that photo.")
            }
        }
    }

    fun openSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        runCatching { context.startActivity(intent) }
    }

    CameraContent(
        permission = permission,
        flash = flash,
        capturing = capturing,
        isDemo = repo.isDemo,
        lastPhotoPath = lastPhotoPath,
        viewfinder = {
            val request = surfaceRequest
            if (request != null) {
                CameraXViewfinder(
                    surfaceRequest = request,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    isTapToFocusEnabled = true,
                    isPinchToZoomEnabled = true,
                )
            }
        },
        onClose = { nav.back() },
        onFlash = { flash = flash.next() },
        onTextStory = { nav.go(Route.TextStory) },
        onAllowCamera = {
            if (permission == CameraPermissionState.PermanentlyDenied) openSettings()
            else permissionLauncher.launch(Manifest.permission.CAMERA)
        },
        onOpenSettings = { openSettings() },
        onChoosePhoto = {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        },
        onShutter = { takePhoto() },
        onSwitchCamera = { front = !front },
        clip = clip,
        silent = silent,
        zoom = { camera?.cameraInfo?.zoomState?.value?.zoomRatio ?: 1f },
        onHold = {
            zoomFrom = camera?.cameraInfo?.zoomState?.value?.zoomRatio ?: 1f
            clip.press()
        },
        onSlide = { up ->
            camera?.let {
                val range = it.cameraInfo.zoomState.value
                it.cameraControl.setZoomRatio(slideZoom(zoomFrom, up, range?.minZoomRatio ?: 1f, minOf(range?.maxZoomRatio ?: 1f, MOST_ZOOM)))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CameraContent(
    permission: CameraPermissionState,
    flash: CameraFlash,
    capturing: Boolean,
    isDemo: Boolean,
    lastPhotoPath: String? = null,
    viewfinder: @Composable () -> Unit = {},
    onClose: () -> Unit = {},
    onFlash: () -> Unit = {},
    onTextStory: () -> Unit = {},
    onAllowCamera: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onChoosePhoto: () -> Unit = {},
    onShutter: () -> Unit = {},
    onSwitchCamera: () -> Unit = {},
    clip: ClipRecording? = null,
    /** The clip has no sound, because the microphone isn't allowed. */
    silent: Boolean = false,
    zoom: () -> Float = { 1f },
    onHold: () -> Unit = {},
    /** How far the finger slid up from where recording began, as a share of the way to the most zoom. */
    onSlide: (Float) -> Unit = {},
) {
    val phase = clip?.phase ?: ClipPhase.Idle
    val recording = phase == ClipPhase.Holding || phase == ClipPhase.HandsFree
    val tools by animateFloatAsState(if (recording) 0f else 1f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "cameraTools")
    val scheme = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (permission == CameraPermissionState.Granted) {
            Box(
                modifier = Modifier
                    .aboveFold()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(9f / 16f)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color.Black),
                ) {
                    viewfinder()
                }
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (phase == ClipPhase.HandsFree) {
                    MediaIconButton(icon = R.drawable.ic_close, label = "Throw this video away", onClick = { clip?.drop() })
                } else if (!recording) {
                    MediaIconButton(icon = R.drawable.ic_close, label = "Close camera", onClick = onClose)
                    if (isDemo) DemoChip(media = true)
                    Spacer(Modifier.weight(1f))
                    MediaIconButton(icon = flash.icon, label = flash.label, onClick = onFlash)
                    MediaTextButton(text = "Aa", label = "Text story", onClick = onTextStory)
                }
            }
            if (recording && clip != null) {
                ClipStatus(clip, silent, zoom, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp))
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .belowFold()
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = when (phase) {
                        ClipPhase.Idle -> if (clip != null) "Tap for photo, hold for video" else "Tap for photo"
                        ClipPhase.Holding -> "Slide up to zoom, or onto the lock"
                        ClipPhase.HandsFree -> "Tap to finish"
                        ClipPhase.Finishing -> ""
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .padding(horizontal = 24.dp),
                ) {
                    GalleryButton(
                        lastPhotoPath = lastPhotoPath,
                        onClick = { if (!recording) onChoosePhoto() },
                        modifier = Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = tools },
                    )
                    if (phase == ClipPhase.Holding) LockTarget(Modifier.align(Alignment.CenterEnd))
                    ShutterButton(
                        capturing = capturing || phase == ClipPhase.Finishing,
                        clip = clip,
                        onClick = onShutter,
                        onHold = onHold,
                        onSlide = onSlide,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    if (!recording) CircleAction(
                        icon = R.drawable.ic_cameraswitch,
                        label = "Switch camera",
                        size = 56.dp,
                        onClick = onSwitchCamera,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MediaIconButton(icon = R.drawable.ic_close, label = "Close camera", onClick = onClose)
                if (isDemo) DemoChip(media = true)
            }
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 280.dp)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .clip(MaterialShapes.Cookie4Sided.toShape())
                        .background(scheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_photo_camera),
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(40.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = if (permission == CameraPermissionState.PermanentlyDenied) {
                        "Camera access is off"
                    } else {
                        "Let Apollo use your camera"
                    },
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (permission == CameraPermissionState.PermanentlyDenied) {
                        "Turn on camera access in Android settings, or pick a photo or write something instead."
                    } else {
                        "Photos and videos stay on your phone until you post."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = if (permission == CameraPermissionState.PermanentlyDenied) onOpenSettings else onAllowCamera,
                    shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(28.dp)),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Text(if (permission == CameraPermissionState.PermanentlyDenied) "Open settings" else "Allow camera")
                }
                Spacer(Modifier.height(8.dp))
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onChoosePhoto, modifier = Modifier.height(48.dp)) {
                    Text("Choose a photo or video", color = Color.White)
                }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onTextStory, modifier = Modifier.height(48.dp)) {
                    Text("Write something", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun MediaTextButton(text: String, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MediaColors.control)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = Color.White,
        )
    }
}

@Composable
private fun CircleAction(
    icon: Int,
    label: String,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MediaColors.control)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun GalleryButton(
    lastPhotoPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val base = modifier
        .size(56.dp)
        .clip(CircleShape)
        .background(MediaColors.control)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = "Choose a photo or video" }
    if (lastPhotoPath != null) {
        Box(modifier = base) {
            AsyncImage(
                model = File(lastPhotoPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        }
    } else {
        Box(modifier = base, contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_photo_library),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** How long a recording has been going, and what is special about it. */
@Composable
private fun ClipStatus(clip: ClipRecording, silent: Boolean, zoom: () -> Float, modifier: Modifier = Modifier) {
    // Read while the clock ticks, so a slide shows at once.
    val ratio = clip.elapsedMs.let { zoom() }
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(MediaColors.control)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(10.dp).background(MediaColors.downvote, CircleShape))
        val style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
        Text(
            text = formatDuration(clip.elapsedMs / 1000.0),
            style = style,
            color = Color.White,
            modifier = Modifier.semantics { contentDescription = "Recording" },
        )
        if (abs(ratio - 1f) > 0.05f) Text(String.format(Locale.UK, "%.1f×", ratio), style = style, color = Color.White)
        if (silent) {
            Icon(
                painterResource(R.drawable.ic_mic_off),
                contentDescription = "No sound",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Sliding onto it keeps recording without a finger. */
@Composable
private fun LockTarget(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(56.dp).clip(CircleShape).background(MediaColors.control),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_lock), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

private const val MOST_ZOOM = 10f
private const val HOLD_MS = 300L
private val SLIDE_TO_ZOOM = 280.dp
private val SLIDE_TO_LOCK = 88.dp

/**
 * Tap for a photo. Held, it records: a ring shows how much time is left, sliding up zooms, sliding to the lock lets go, and letting go
 * ends the clip. Nothing here throws it away: the clip opens in the editor, where back does that.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShutterButton(
    capturing: Boolean,
    clip: ClipRecording?,
    onClick: () -> Unit,
    onHold: () -> Unit,
    onSlide: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var pressed by remember { mutableStateOf(false) }
    val phase = clip?.phase ?: ClipPhase.Idle
    val recording = phase == ClipPhase.Holding || phase == ClipPhase.HandsFree
    val busy by rememberUpdatedState(capturing)
    val click by rememberUpdatedState(onClick)
    val hold by rememberUpdatedState(onHold)
    val slide by rememberUpdatedState(onSlide)
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val stopMorph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Square) }
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val progress by animateFloatAsState(if ((pressed || capturing) && !recording) 1f else 0f, spec, label = "shutterMorph")
    val scale by animateFloatAsState(
        targetValue = when {
            phase == ClipPhase.HandsFree -> 0.45f
            recording -> 0.6f
            pressed -> 0.88f
            else -> 1f
        },
        animationSpec = spec,
        label = "shutterScale",
    )
    val square by animateFloatAsState(if (phase == ClipPhase.HandsFree) 1f else 0f, spec, label = "shutterSquare")
    val ring by animateFloatAsState(if (recording) 1.24f else 1f, spec, label = "shutterRing")
    val color by animateColorAsState(if (recording) MediaColors.downvote else Color.White, MaterialTheme.motionScheme.fastEffectsSpec(), label = "shutterColor")
    val spin = rememberInfiniteTransition(label = "shutterSpin")
    val rotation by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Restart),
        label = "shutterRotation",
    )
    LaunchedEffect(clip) {
        if (clip == null) return@LaunchedEffect
        var before = clip.phase
        snapshotFlow { clip.phase }.collect {
            when (it) {
                ClipPhase.HandsFree -> haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                ClipPhase.Finishing -> haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                ClipPhase.Holding -> if (before == ClipPhase.Idle) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                ClipPhase.Idle -> Unit
            }
            before = it
        }
    }
    val gesture = Modifier.pointerInput(clip, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            if (busy) return@awaitEachGesture
            if (clip?.phase == ClipPhase.HandsFree) {
                if (waitForUpOrCancellation() != null) clip.stop()
                return@awaitEachGesture
            }
            pressed = true
            try {
                var tapped = false
                val early = withTimeoutOrNull(if (clip == null) Long.MAX_VALUE / 2 else HOLD_MS) {
                    tapped = waitForUpOrCancellation() != null
                    true
                }
                if (early != null) {
                    if (tapped) click()
                    return@awaitEachGesture
                }
                val recorder = clip ?: return@awaitEachGesture
                hold()
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    val aside = (change.position.x - down.position.x) * if (rtl) -1 else 1
                    if (recorder.phase == ClipPhase.Holding && aside > SLIDE_TO_LOCK.toPx()) recorder.handsFree()
                    val up = down.position.y - change.position.y
                    if (recorder.recording && abs(up) > viewConfiguration.touchSlop) slide(up / SLIDE_TO_ZOOM.toPx())
                }
                recorder.release()
            } catch (e: CancellationException) {
                // The touch was taken away, not let go.
                clip?.release()
                throw e
            } finally {
                pressed = false
            }
        }
    }
    Box(
        modifier = modifier
            .size(84.dp)
            .drawBehind {
                val line = 4.dp.toPx()
                val radius = (size.minDimension / 2 - line / 2) * ring
                drawCircle(Color.White.copy(alpha = if (recording) 0.35f else 1f), radius, style = Stroke(line))
                if (recording && clip != null) {
                    drawArc(
                        color = MediaColors.downvote,
                        startAngle = -90f,
                        sweepAngle = 360f * clip.elapsedMs / clip.maxMs,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(line * 1.5f, cap = StrokeCap.Round),
                    )
                }
            }
            .then(gesture)
            .semantics {
                role = Role.Button
                contentDescription = when {
                    phase == ClipPhase.HandsFree -> "Finish video"
                    capturing -> "Working"
                    else -> "Take photo"
                }
                onClick {
                    if (phase == ClipPhase.HandsFree) clip?.stop() else if (!capturing) onClick()
                    true
                }
                if (clip != null && phase == ClipPhase.Idle && !capturing) {
                    onLongClick("Record a video") {
                        onHold()
                        clip.handsFree()
                        true
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    rotationZ = if (capturing) rotation else 0f
                }
                .clip(if (square > 0f) MorphShape(stopMorph) { square } else MorphShape(morph) { progress })
                .background(color),
        )
    }
}

/** Writes one clip to [file]. [torch] lights it when the flash is on. */
private class CameraClipRecorder(
    private val context: Context,
    private val recorder: Recorder,
    private val file: File,
    private val sound: Boolean,
    private val torch: (Boolean) -> Unit,
) : ClipRecorder {
    private var recording: Recording? = null

    // Only created with sound when the permission is there.
    @SuppressLint("MissingPermission")
    override fun start(onStarted: () -> Unit, onFinished: (File?) -> Unit) {
        torch(true)
        val prepared = recorder.prepareRecording(context, FileOutputOptions.Builder(file).build())
        if (sound) prepared.withAudioEnabled()
        recording = prepared.start(context.mainExecutor) { event ->
            when (event) {
                // The first pictures are in the file now, not just asked for.
                is VideoRecordEvent.Status -> if (event.recordingStats.recordedDurationNanos > 0) onStarted()
                is VideoRecordEvent.Finalize -> {
                    torch(false)
                    val usable = when (event.error) {
                        VideoRecordEvent.Finalize.ERROR_NONE, VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE -> file.length() > 0
                        else -> false
                    }
                    if (!usable) file.delete()
                    onFinished(file.takeIf { usable })
                }
                else -> Unit
            }
        }
    }

    override fun stop() {
        recording?.stop()
    }
}
