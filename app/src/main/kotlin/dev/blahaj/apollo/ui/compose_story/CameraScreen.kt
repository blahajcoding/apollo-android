package dev.blahaj.apollo.ui.compose_story

import android.Manifest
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
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
            provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
        } catch (e: Exception) {
            snackbar.show(e.message ?: "Couldn't open the camera.")
        }
        try {
            awaitCancellation()
        } finally {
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

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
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
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onShutter = { takePhoto() },
        onSwitchCamera = { front = !front },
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
) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (permission == CameraPermissionState.Granted) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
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
                MediaIconButton(icon = R.drawable.ic_close, label = "Close camera", onClick = onClose)
                if (isDemo) DemoChip(media = true)
                Spacer(Modifier.weight(1f))
                MediaIconButton(icon = flash.icon, label = flash.label, onClick = onFlash)
                MediaTextButton(text = "Aa", label = "Text story", onClick = onTextStory)
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Tap for photo",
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
                        onClick = onChoosePhoto,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                    ShutterButton(
                        capturing = capturing,
                        onClick = onShutter,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    CircleAction(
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
                        "Photos stay on your phone until you post."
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
                    Text("Choose a photo", color = Color.White)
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
        .semantics { contentDescription = "Choose a photo" }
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShutterButton(
    capturing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val progress by animateFloatAsState(
        targetValue = if (pressed || capturing) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "shutterMorph",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "shutterScale",
    )
    val spin = rememberInfiniteTransition(label = "shutterSpin")
    val rotation by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Restart),
        label = "shutterRotation",
    )
    Box(
        modifier = modifier
            .size(84.dp)
            .border(4.dp, Color.White, CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = !capturing,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = if (capturing) "Taking photo" else "Take photo" },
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
                .clip(MorphShape(morph) { progress })
                .background(Color.White),
        )
    }
}

