package dev.blahaj.apollo.ui.compose_story

import dev.blahaj.apollo.ui.theme.textScale
import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.material3.toShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.blahaj.apollo.R
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.blahaj.apollo.client.MAX_COLLABORATORS
import dev.blahaj.apollo.ui.events.FriendPickerSheet
import dev.blahaj.apollo.ui.nav.LocalZoomOrigins
import dev.blahaj.apollo.ui.nav.PageBackHandler
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.MediaIconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clipToBounds
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.blahaj.apollo.client.MAX_STORY_VIDEO_SECONDS
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import dev.blahaj.apollo.ui.video.LocalVideoTools
import dev.blahaj.apollo.ui.video.TrimBar
import dev.blahaj.apollo.ui.video.VideoClip
import dev.blahaj.apollo.ui.components.SwipeAway
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.Tab
import dev.blahaj.apollo.ui.theme.LayoutBackgrounds
import dev.blahaj.apollo.ui.theme.MediaColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun backgroundBitmapKey(path: String, rotation: Int, mirrored: Boolean): String = "$path|$rotation|$mirrored"

data class EditorState(
    val draft: StoryDraft,
    val selectedId: String? = null,
    val posting: Boolean = false,
    val posted: Boolean = false,
    val postError: String? = null,
    val canUndo: Boolean = false,
    val isDemo: Boolean = false,
    val previewBitmaps: Map<String, ImageBitmap> = emptyMap(),
    val compact: Boolean = false,
    /** Text is being typed over the story, so the tools and the layer it came from are hidden. */
    val typing: Boolean = false,
    val typingLayerId: String? = null,
    /** The part of the video is being chosen, so the tools are hidden. */
    val trimming: Boolean = false,
    val playing: Boolean = false,
)

class EditorCallbacks(
    val onBack: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onCollaborators: () -> Unit = {},
    val onAddText: () -> Unit = {},
    val onAddPhoto: () -> Unit = {},
    val onOpenLayout: () -> Unit = {},
    val onOpenPoll: () -> Unit = {},
    val onOpenMusic: () -> Unit = {},
    val onOpenMention: () -> Unit = {},
    val onOpenMore: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onPost: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onAudienceChange: (Boolean) -> Unit = {},
    val onSelect: (String?) -> Unit = {},
    val onTapText: (String) -> Unit = {},
    val onTransformStart: () -> Unit = {},
    val onTransformLayer: (String, Double, Double, Double, Double) -> Unit = { _, _, _, _, _ -> },
    val onTransformPoll: (Double, Double, Double, Double) -> Unit = { _, _, _, _ -> },
    val onTransformEnd: (String, Boolean) -> Unit = { _, _ -> },
    val onEditSelected: () -> Unit = {},
    val onBringForward: () -> Unit = {},
    val onDeleteSelected: () -> Unit = {},
    val onPollAspect: (Double) -> Unit = {},
    val onTrim: () -> Unit = {},
    val onBackground: (StoryBackground) -> Unit = {},
    val onMute: () -> Unit = {},
)

@Composable
fun PhotoEditorScreen(draftId: String) {
    val nav = LocalNavigator.current
    val repo = LocalRepo.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val zoomOrigins = LocalZoomOrigins.current
    val config = LocalConfiguration.current
    val compact = config.screenHeightDp < 700
    val store = remember(context) { StoryDraftStore(File(context.filesDir, "story_drafts")) }
    val prefs = remember(context) { context.getSharedPreferences("story_prefs", Context.MODE_PRIVATE) }
    val audience = remember(prefs) { SharedStoryAudiencePreference(prefs) }
    val appState by repo.state.collectAsStateWithLifecycle()

    var draft by remember(draftId) { mutableStateOf(store.load(draftId)) }
    var undoStack by remember(draftId) { mutableStateOf<List<StoryDraft>>(emptyList()) }
    var selectedId by remember(draftId) { mutableStateOf<String?>(null) }
    val post = remember(draftId) { StoryPosts.of(draftId) }
    val posting = post.posting
    val posted = post.posted
    var previewBitmaps by remember(draftId) { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    var showDiscard by remember { mutableStateOf(false) }
    // The cross leaves the story behind; back returns to the camera or the text it came from.
    var closing by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showPollSheet by remember { mutableStateOf(false) }
    var pollBeforeEdit by remember { mutableStateOf<DraftPoll?>(null) }
    var showLayoutSheet by remember { mutableStateOf(false) }
    var layoutEdit by remember { mutableStateOf<DraftLayout?>(null) }
    var showMusicSheet by remember { mutableStateOf(false) }
    var showMentionSheet by remember { mutableStateOf(false) }
    var typing by remember(draftId) { mutableStateOf<StoryTextState?>(null) }
    val videoTools = LocalVideoTools.current
    // A video longer than a story may be starts with choosing its best part.
    var trim by remember(draftId) {
        mutableStateOf(draft?.video?.takeIf { it.durationMs > MAX_STORY_VIDEO_SECONDS * 1000L + 500 && !it.trimmed }?.let { it.startMs to it.endMs })
    }
    var visible by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { visible = true }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { visible = false }

    val bgPath = draft?.backgroundImagePath
    val bgRotation = draft?.backgroundExifRotation ?: 0
    val bgMirrored = draft?.backgroundMirrored == true
    val currentBitmaps = rememberUpdatedState(previewBitmaps)
    DisposableEffect(Unit) {
        onDispose {
            currentBitmaps.value.values.forEach { image ->
                runCatching { image.asAndroidBitmap().recycle() }
            }
        }
    }
    LaunchedEffect(bgPath, bgRotation, bgMirrored) {
        if (bgPath != null) {
            val key = backgroundBitmapKey(bgPath, bgRotation, bgMirrored)
            if (key !in previewBitmaps) {
                val bitmap = StoryBakery.decodeDraftPhoto(context, bgPath, bgMirrored, Photos.SCREEN_EDGE)
                if (bitmap != null) {
                    previewBitmaps = previewBitmaps + (key to bitmap.asImageBitmap())
                } else {
                    post.error = StoryBakery.UNREADABLE_PHOTO
                }
            }
        }
    }
    val layerPaths = draft?.layers.orEmpty().mapNotNull { it.imagePath }.distinct()
    LaunchedEffect(layerPaths) {
        for (path in layerPaths) {
            if (path !in previewBitmaps) {
                val bitmap = StoryBakery.decodeDraftPhoto(context, path, false, Photos.SCREEN_EDGE)
                if (bitmap != null) {
                    previewBitmaps = previewBitmaps + (path to bitmap.asImageBitmap())
                } else {
                    post.error = StoryBakery.UNREADABLE_PHOTO
                }
            }
        }
    }

    fun updateDraft(recordUndo: Boolean, transform: (StoryDraft) -> StoryDraft) {
        val current = draft ?: return
        if (recordUndo) undoStack = (undoStack + current).takeLast(30)
        val next = transform(current)
        draft = next
        store.save(next)
    }

    var showCollaborators by remember { mutableStateOf(false) }

    fun canPostDraft(value: StoryDraft): Boolean =
        value.backgroundImagePath != null ||
            value.layout != null ||
            value.poll != null ||
            value.song != null ||
            value.layers.any { (it.kind == LAYER_TEXT && !it.text.isNullOrBlank()) || it.kind == LAYER_PHOTO }

    fun pollValid(poll: DraftPoll?): Boolean =
        poll != null && poll.question.trim().isNotEmpty() && poll.options.count { it.isNotBlank() } >= 2

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val extension = if (context.contentResolver.getType(uri)?.contains("png") == true) "png" else "jpg"
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(uri) ?: error("Couldn't read that photo.")
                    store.copyToMedia(input, extension)
                }.getOrNull()
            }
            if (copied == null) {
                snackbar.show("Couldn't open that photo.")
                return@launch
            }
            val layer = StoryLayer(
                id = "photo-${store.newId().take(8)}",
                kind = LAYER_PHOTO,
                imagePath = copied.absolutePath,
                x = 0.5,
                y = 0.5,
                scale = 1.0,
                rotation = 0.0,
            )
            updateDraft(true) { it.copy(layers = it.layers + layer) }
            selectedId = layer.id
        }
    }

    fun applyReframe(action: ReframeAction) {
        updateDraft(true) { current ->
            when (action) {
                ReframeAction.ZoomOut -> current.copy(backgroundZoom = (current.backgroundZoom / 1.25).coerceAtLeast(0.5))
                ReframeAction.ZoomIn -> current.copy(backgroundZoom = (current.backgroundZoom * 1.25).coerceAtMost(4.0))
                ReframeAction.Center -> current.copy(backgroundOffsetX = 0.0, backgroundOffsetY = 0.0)
                ReframeAction.FillFrame -> current.copy(backgroundFit = BACKGROUND_FILL)
                ReframeAction.FitToFrame -> current.copy(backgroundFit = BACKGROUND_FIT)
            }
        }
    }

    fun moveLayer(id: String, delta: Int) {
        if (id == POLL_SELECTION_ID) return
        updateDraft(true) { current ->
            val index = current.layers.indexOfFirst { it.id == id }
            val target = index + delta
            if (index < 0 || target !in current.layers.indices) {
                current
            } else {
                val mutable = current.layers.toMutableList()
                val item = mutable.removeAt(index)
                mutable.add(target, item)
                current.copy(layers = mutable)
            }
        }
    }

    fun deleteLayer(id: String) {
        if (id == POLL_SELECTION_ID) {
            updateDraft(true) { it.copy(poll = null) }
        } else {
            updateDraft(true) { current -> current.copy(layers = current.layers.filterNot { it.id == id }) }
        }
        if (selectedId == id) selectedId = null
    }

    fun editSelected() {
        val id = selectedId ?: return
        val current = draft ?: return
        if (id == POLL_SELECTION_ID) {
            menuOpen = false
            pollBeforeEdit = current.poll
            undoStack = (undoStack + current).takeLast(30)
            showPollSheet = true
            return
        }
        val layer = current.layers.firstOrNull { it.id == id } ?: return
        if (layer.kind == LAYER_TEXT) {
            typing = StoryTextState(layer.text.orEmpty(), layer.font, layer.align, layer.ink, layer.backdrop, layer.id)
        }
    }

    fun doPost() {
        val current = draft ?: return
        if (posting || posted) return
        if (!canPostDraft(current)) {
            snackbar.show("Add something to your story first.")
            return
        }
        if (current.poll != null && !pollValid(current.poll)) {
            pollBeforeEdit = current.poll
            showPollSheet = true
            snackbar.show("Finish your poll before posting.")
            return
        }
        StoryPosts.start(context, repo, store, audience, videoTools, current, onNotice = { snackbar.show(it) })
    }

    LaunchedEffect(post.posted) {
        if (!post.posted) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        delay(POSTED_MOMENT_MS)
        // It flies into your own ring on the home screen.
        zoomOrigins?.landing = repo.me.value?.let { "story-${it.id}" }
        nav.replaceWith(Route.Main)
        nav.selectTab(Tab.Chats)
    }
    // Only a failure that happens now, not one from before this screen was opened again.
    var wasPosting by remember(draftId) { mutableStateOf(false) }
    LaunchedEffect(posting) {
        if (wasPosting && !posting && post.error != null) haptics.performHapticFeedback(HapticFeedbackType.Reject)
        wasPosting = posting
    }
    DisposableEffect(draftId) { onDispose { StoryPosts.forget(draftId) } }

    val loaded = draft
    if (loaded == null) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "This draft isn't available",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = Color.White,
                )
                Spacer(Modifier.height(16.dp))
                Button(shapes = ButtonDefaults.shapes(), onClick = { nav.back() }) { Text("Go back") }
            }
        }
        return
    }

    fun askToDiscard(close: Boolean) {
        closing = close
        showDiscard = true
    }

    PageBackHandler {
        when {
            posted -> Unit
            // It goes on by itself; the home screen says how it ended.
            posting -> nav.backToTabs()
            else -> askToDiscard(close = false)
        }
    }

    if (showCollaborators) {
        val friends = repo.state.collectAsStateWithLifecycle().value?.friends.orEmpty()
        FriendPickerSheet(
            title = "Invite collaborators",
            friends = friends,
            initialSelected = loaded.collaborators,
            confirmLabel = "Done",
            allowEmpty = true,
            maxSelected = MAX_COLLABORATORS,
            note = "Pick up to $MAX_COLLABORATORS friends for this story. They'll get a private invitation when you post and can show it on " +
                "their profile. An @mention only links to a profile.",
            onDismiss = { showCollaborators = false },
            onConfirm = { ids ->
                showCollaborators = false
                updateDraft(true) { it.copy(collaborators = ids) }
            },
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PhotoEditorContent(
            state = EditorState(
                draft = trim?.let { (start, end) -> loaded.copy(video = loaded.video?.copy(startMs = start, endMs = end)) } ?: loaded,
                trimming = trim != null,
                playing = visible && LocalPageOnTop.current && !posting && !posted,
                selectedId = selectedId,
                posting = posting,
                posted = posted,
                postError = post.error,
                canUndo = undoStack.isNotEmpty() && !posting && !posted,
                isDemo = repo.isDemo,
                previewBitmaps = previewBitmaps,
                compact = compact,
                typing = typing != null,
                typingLayerId = typing?.layerId,
            ),
            callbacks = EditorCallbacks(
                onBack = { askToDiscard(close = false) },
                onTrim = {
                    selectedId = null
                    trim = loaded.video?.let { it.startMs to it.endMs }
                },
                onBackground = { chosen ->
                    if (chosen.name != loaded.background) updateDraft(true) { it.copy(background = chosen.name) }
                },
                onMute = {
                    updateDraft(true) { it.copy(video = it.video?.copy(muted = !it.video.muted)) }
                },
                onClose = { askToDiscard(close = true) },
                onCollaborators = { showCollaborators = true },
                onAddText = {
                    typing = StoryTextState()
                },
                onAddPhoto = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onOpenLayout = {
                    layoutEdit = loaded.layout ?: DraftLayout(
                        background = 0,
                        caption = loaded.layers.firstOrNull { it.kind == LAYER_TEXT }?.text.orEmpty(),
                        option = 0,
                    )
                    showLayoutSheet = true
                },
                onOpenPoll = {
                    menuOpen = false
                    pollBeforeEdit = loaded.poll
                    if (loaded.poll == null) {
                        val defaultPoll = DraftPoll(question = "", options = listOf("", ""))
                        updateDraft(false) { it.copy(poll = defaultPoll) }
                    } else {
                        undoStack = (undoStack + loaded).takeLast(30)
                    }
                    showPollSheet = true
                },
                onOpenMusic = {
                    menuOpen = false
                    showMusicSheet = true
                },
                onOpenMention = {
                    menuOpen = false
                    showMentionSheet = true
                },
                onOpenMore = { menuOpen = true },
                onUndo = {
                    val previous = undoStack.lastOrNull() ?: return@EditorCallbacks
                    undoStack = undoStack.dropLast(1)
                    draft = previous
                    store.save(previous)
                },
                onPost = { doPost() },
                onDismissError = { post.error = null },
                onAudienceChange = { isPublic ->
                    updateDraft(false) { it.copy(isPublic = isPublic) }
                    audience.lastPublic = isPublic
                },
                onSelect = { selectedId = it },
                onTapText = { id ->
                    selectedId = id
                    editSelected()
                },
                onTransformStart = {
                    val current = draft
                    if (current != null) undoStack = (undoStack + current).takeLast(30)
                },
                onTransformLayer = { id, x, y, scale, rotation ->
                    updateDraft(false) { current ->
                        current.copy(
                            layers = current.layers.map { layer ->
                                if (layer.id == id) layer.copy(x = x, y = y, scale = scale, rotation = rotation) else layer
                            },
                        )
                    }
                },
                onTransformPoll = { x, y, scale, rotation ->
                    updateDraft(false) { current ->
                        val poll = current.poll ?: return@updateDraft current
                        current.copy(poll = poll.copy(x = x, y = y, scale = scale, rotation = rotation))
                    }
                },
                onTransformEnd = { id, nearDelete ->
                    if (nearDelete) {
                        deleteLayer(id)
                    }
                },
                onEditSelected = { editSelected() },
                onBringForward = {
                    val id = selectedId ?: return@EditorCallbacks
                    moveLayer(id, 1)
                },
                onDeleteSelected = {
                    val id = selectedId ?: return@EditorCallbacks
                    deleteLayer(id)
                },
                onPollAspect = { aspect ->
                    val current = draft ?: return@EditorCallbacks
                    val poll = current.poll ?: return@EditorCallbacks
                    val clamped = aspect.coerceIn(0.25, 4.0)
                    if (kotlin.math.abs(clamped - poll.aspect) > 0.02) {
                        updateDraft(false) { it.copy(poll = poll.copy(aspect = clamped)) }
                    }
                },
            ),
            menu = {
                DropdownMenuPopup(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    properties = androidx.compose.material3.MenuDefaults.DefaultMenuProperties,
                ) {
                    EditorOverflowMenu(
                        layers = loaded.layers,
                        hasPoll = loaded.poll != null,
                        compact = compact,
                        video = loaded.video != null,
                        onReframe = { applyReframe(it) },
                        onSelectLayer = { id ->
                            selectedId = id
                            menuOpen = false
                        },
                        onMoveLayer = { id, delta -> moveLayer(id, delta) },
                        onDeleteLayer = { id -> deleteLayer(id) },
                        onScreenshotLayout = {
                            menuOpen = false
                            layoutEdit = loaded.layout ?: DraftLayout(
                                background = 0,
                                caption = loaded.layers.firstOrNull { it.kind == LAYER_TEXT }?.text.orEmpty(),
                                option = 0,
                            )
                            showLayoutSheet = true
                        },
                        onMention = {
                            menuOpen = false
                            showMentionSheet = true
                        },
                    )
                }
            },
        )

        if (showPollSheet) {
            ApolloSheet(
                title = "Poll",
                onDismiss = {
                    if (!pollValid(draft?.poll)) {
                        updateDraft(false) { it.copy(poll = pollBeforeEdit) }
                    }
                    showPollSheet = false
                },
                fullHeight = false,
                action = {
                    Button(
                        onClick = {
                            if (pollValid(draft?.poll)) {
                                showPollSheet = false
                            }
                        },
                        enabled = pollValid(draft?.poll),
                        shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(50)),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        modifier = Modifier.padding(end = 8.dp).height(40.dp),
                    ) { Text("Done") }
                },
            ) {
                val poll = draft?.poll
                if (poll != null) {
                    PollSheetContent(
                        question = poll.question,
                        options = poll.options,
                        onQuestionChange = { value ->
                            updateDraft(false) { current ->
                                val existing = current.poll ?: return@updateDraft current
                                current.copy(poll = existing.copy(question = value))
                            }
                        },
                        onOptionsChange = { values ->
                            updateDraft(false) { current ->
                                val existing = current.poll ?: return@updateDraft current
                                current.copy(poll = existing.copy(options = values))
                            }
                        },
                    )
                }
            }
        }

        if (showLayoutSheet) {
            val layout = layoutEdit ?: DraftLayout()
            val backgroundBitmap = if (loaded.backgroundImagePath != null) {
                previewBitmaps[backgroundBitmapKey(loaded.backgroundImagePath, loaded.backgroundExifRotation, loaded.backgroundMirrored)]
            } else {
                null
            }
            ApolloSheet(
                title = "Screenshot layout",
                onDismiss = { showLayoutSheet = false },
                fullHeight = true,
                action = {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = {
                            val applied = layoutEdit
                            if (applied != null) {
                                updateDraft(true) { current ->
                                    current.copy(
                                        layout = applied,
                                        layers = current.layers.filterNot { it.kind == LAYER_TEXT && it.id == "text-base" },
                                    )
                                }
                            }
                            showLayoutSheet = false
                        },
                    ) { Text("Apply") }
                },
            ) {
                ScreenshotLayoutSheetContent(
                    layout = layout,
                    backgroundBitmap = backgroundBitmap,
                    onLayoutChange = { layoutEdit = it },
                )
            }
        }

        if (showMusicSheet) {
            ApolloSheet(
                title = "Music",
                onDismiss = { showMusicSheet = false },
                fullHeight = true,
                action = {
                    Button(
                        onClick = { showMusicSheet = false },
                        shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(50)),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        modifier = Modifier.padding(end = 8.dp).height(40.dp),
                    ) { Text("Done") }
                },
            ) {
                MusicSheetContent(
                    selectedSong = loaded.song,
                    onSongChange = { song ->
                        updateDraft(true) { it.copy(song = song) }
                    },
                )
            }
        }

        if (showMentionSheet) {
            val friends = appState?.friends.orEmpty()
            ApolloSheet(title = "Mention someone", onDismiss = { showMentionSheet = false }) {
                MentionSheetContent(
                    friends = friends,
                    onSelect = { person ->
                        val layer = StoryLayer(
                            id = "text-${store.newId().take(8)}",
                            kind = LAYER_TEXT,
                            text = "@${person.username} ",
                            x = 0.5,
                            y = 0.6,
                            scale = 1.0,
                            rotation = 0.0,
                        )
                        updateDraft(true) { it.copy(layers = it.layers + layer) }
                        selectedId = layer.id
                        showMentionSheet = false
                    },
                )
            }
        }

        val part = trim
        val video = loaded.video
        if (part != null && video != null) {
            PageBackHandler { trim = null }
            StoryTrimPanel(
                video = video,
                startMs = part.first,
                endMs = part.second,
                onChange = { start, end -> trim = start to end },
                onDone = {
                    updateDraft(part != video.startMs to video.endMs) {
                        it.copy(video = video.copy(startMs = part.first, endMs = part.second, trimmed = true))
                    }
                    trim = null
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        typing?.let { text ->
            fun finish() {
                val current = draft
                val next = current?.withText(text) { "text-${store.newId().take(8)}" }
                if (next != null && next != current) {
                    updateDraft(true) { next }
                    selectedId = null
                }
                typing = null
            }
            // Going back keeps what was typed; the close button drops it.
            PageBackHandler { finish() }
            key(text) {
                StoryTextEditor(
                    text = text,
                    friends = appState?.friends.orEmpty(),
                    onClose = { typing = null },
                    onDone = { finish() },
                    onPhoto = true,
                )
            }
        }

        if (showDiscard) {
            ConfirmDialog(
                title = "Discard story?",
                body = if (loaded.video != null) "This video and everything on it will be deleted." else "This draft and its photos will be deleted.",
                confirm = "Discard",
                onConfirm = {
                    showDiscard = false
                    val current = draft
                    if (current != null) store.delete(current)
                    if (closing) nav.backToTabs() else nav.back()
                },
                onDismiss = { showDiscard = false },
                destructive = true,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PhotoEditorContent(
    state: EditorState,
    callbacks: EditorCallbacks = EditorCallbacks(),
    modifier: Modifier = Modifier,
    menu: (@Composable () -> Unit)? = null,
) {
    val draft = state.draft
    val density = LocalDensity.current
    var guideX by remember { mutableStateOf(false) }
    var guideY by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf(false) }
    var dragProximity by remember { mutableStateOf(ToolbarProximity()) }
    val topBarAlpha by animateFloatAsState(
        targetValue = if (dragProximity.nearTop) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "editorTopBarAlpha",
    )
    val rightRailAlpha by animateFloatAsState(
        targetValue = if (dragProximity.nearRight) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "editorRightRailAlpha",
    )
    val bottomBarAlpha by animateFloatAsState(
        targetValue = if (dragProximity.nearBottom) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "editorBottomBarAlpha",
    )
    val selectedLayer = draft.layers.firstOrNull { it.id == state.selectedId }
    val selectedPoll = state.selectedId == POLL_SELECTION_ID && draft.poll != null

    val canvasScale by animateFloatAsState(if (state.posted) 0.88f else 1f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "postedCanvas")
    val toolsAlpha by animateFloatAsState(if (state.posted) 0f else 1f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "postedTools")

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(Color.Black)) {
        val canvasW = minOf(maxWidth, maxHeight * 9f / 16f)
        val canvasH = canvasW * 16f / 9f
        val canvasPxW = with(density) { canvasW.toPx() }
        val canvasPxH = with(density) { canvasH.toPx() }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(canvasW, canvasH)
                .graphicsLayer {
                    scaleX = canvasScale
                    scaleY = canvasScale
                }
                .clip(RoundedCornerShape(28.dp))
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures { callbacks.onSelect(null) }
                },
        ) {
            when {
                draft.layout != null -> EditorLayoutScene(
                    layout = draft.layout,
                    bitmap = draft.backgroundImagePath?.let {
                        state.previewBitmaps[backgroundBitmapKey(it, draft.backgroundExifRotation, draft.backgroundMirrored)]
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                draft.backgroundImagePath != null -> {
                    val key = backgroundBitmapKey(draft.backgroundImagePath, draft.backgroundExifRotation, draft.backgroundMirrored)
                    val bitmap = state.previewBitmaps[key]
                    val bgModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = draft.backgroundZoom.toFloat()
                            scaleY = draft.backgroundZoom.toFloat()
                            translationX = draft.backgroundOffsetX.toFloat() * canvasPxW
                            translationY = draft.backgroundOffsetY.toFloat() * canvasPxH
                        }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = null,
                            contentScale = if (draft.backgroundFit == BACKGROUND_FIT) ContentScale.Fit else ContentScale.Crop,
                            modifier = bgModifier,
                        )
                    } else {
                        AsyncImage(
                            model = File(draft.backgroundImagePath),
                            contentDescription = null,
                            contentScale = if (draft.backgroundFit == BACKGROUND_FIT) ContentScale.Fit else ContentScale.Crop,
                            modifier = bgModifier,
                        )
                    }
                    draft.video?.let { video ->
                        LocalVideoTools.current.Player(
                            clip = VideoClip(video.source, video.startMs, video.endMs),
                            playing = state.playing,
                            muted = video.muted,
                            contentScale = if (draft.backgroundFit == BACKGROUND_FIT) ContentScale.Fit else ContentScale.Crop,
                            modifier = bgModifier.clipToBounds(),
                            onReady = {},
                        )
                    }
                }
                else -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind { drawStoryBackground(StoryBackground.named(draft.background)) },
                )
            }

            draft.layers.filterNot { it.id == state.typingLayerId }.forEach { layer ->
                EditorLayerItem(
                    layer = layer,
                    selected = state.selectedId == layer.id,
                    canvasW = canvasW,
                    canvasH = canvasH,
                    canvasPxW = canvasPxW,
                    canvasPxH = canvasPxH,
                    bitmaps = state.previewBitmaps,
                    callbacks = callbacks,
                    onGuides = { gx, gy, del ->
                        guideX = gx
                        guideY = gy
                        deleteTarget = del
                    },
                    onToolbarProximity = { dragProximity = it },
                )
            }
            if (draft.poll != null) {
                EditorPollItem(
                    poll = draft.poll!!,
                    selected = selectedPoll,
                    canvasW = canvasW,
                    canvasPxW = canvasPxW,
                    canvasPxH = canvasPxH,
                    callbacks = callbacks,
                    onGuides = { gx, gy, del ->
                        guideX = gx
                        guideY = gy
                        deleteTarget = del
                    },
                    onToolbarProximity = { dragProximity = it },
                )
            }
            if (guideX) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(Color.White.copy(alpha = 0.7f)),
                )
            }
            if (guideY) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.7f)),
                )
            }
        }

        if (state.typing || state.trimming) return@BoxWithConstraints

        if (state.posted) {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.45f * (1f - toolsAlpha)) })
            PostedMoment(
                label = when {
                    state.isDemo -> "Story posted (demo)"
                    draft.isPublic -> "Posted publicly"
                    else -> "Posted to friends"
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (toolsAlpha == 0f) return@BoxWithConstraints
        Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = toolsAlpha }) {
            if (deleteTarget) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 120.dp)
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MediaColors.danger),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = "Drop here to delete",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .graphicsLayer { alpha = topBarAlpha }
                    .statusBarsPadding()
                    .padding(horizontal = EDITOR_MARGIN, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MediaIconButton(
                    icon = R.drawable.ic_arrow_back,
                    label = "Back",
                    onClick = callbacks.onBack,
                    enabled = !state.posting && !state.posted,
                )
                if (state.isDemo) DemoChip(media = true)
                MediaIconButton(
                    icon = R.drawable.ic_group_add,
                    label = when (val count = state.draft.collaborators.size) {
                        0 -> "Invite collaborators"
                        1 -> "Collaborators, 1 chosen"
                        else -> "Collaborators, $count chosen"
                    },
                    onClick = callbacks.onCollaborators,
                    enabled = !state.posting && !state.posted,
                )
                if (state.draft.collaborators.isNotEmpty()) {
                    Text(
                        text = "+${state.draft.collaborators.size}",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = Color.White,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MediaColors.control)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clearAndSetSemantics { },
                    )
                }
                Spacer(Modifier.weight(1f))
                MediaIconButton(
                    icon = R.drawable.ic_close,
                    label = "Close editor",
                    onClick = callbacks.onClose,
                    enabled = !state.posting && !state.posted,
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .graphicsLayer { alpha = rightRailAlpha }
                    .padding(end = EDITOR_MARGIN),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VerticalFloatingToolbar(
                    expanded = true,
                    colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                        toolbarContainerColor = MediaColors.control,
                        toolbarContentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.width(48.dp),
                ) {
                    RailButton(R.drawable.ic_text_fields, "Add text", !state.posting && !state.posted, callbacks.onAddText)
                    RailButton(R.drawable.ic_add_photo_alternate, "Add photo", !state.posting && !state.posted, callbacks.onAddPhoto)
                    val video = draft.video
                    if (video != null) {
                        RailButton(R.drawable.ic_content_cut, "Trim video", !state.posting && !state.posted, callbacks.onTrim)
                        RailButton(
                            if (video.muted) R.drawable.ic_volume_off else R.drawable.ic_volume_up,
                            if (video.muted) "Turn sound on" else "Turn sound off",
                            !state.posting && !state.posted,
                            callbacks.onMute,
                        )
                    } else if (!state.compact) {
                        RailButton(R.drawable.ic_dashboard_customize, "Screenshot layout", !state.posting && !state.posted, callbacks.onOpenLayout)
                    }
                    RailButton(R.drawable.ic_bar_chart, "Add poll", !state.posting && !state.posted, callbacks.onOpenPoll)
                    RailButton(R.drawable.ic_music_note, "Add music", !state.posting && !state.posted, callbacks.onOpenMusic)
                    if (!state.compact) {
                        RailButton(R.drawable.ic_alternate_email, "Mention someone", !state.posting && !state.posted, callbacks.onOpenMention)
                    }
                    Box {
                        RailButton(R.drawable.ic_more_horiz, "More options", !state.posting && !state.posted, callbacks.onOpenMore)
                        menu?.invoke()
                    }
                }
                if (state.canUndo) {
                    MediaIconButton(
                        icon = R.drawable.ic_undo,
                        label = "Undo",
                        onClick = callbacks.onUndo,
                        enabled = !state.posting && !state.posted,
                    )
                } else {
                    // Keeps the tools where they are when Undo appears.
                    Spacer(Modifier.size(48.dp))
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer { alpha = bottomBarAlpha }
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(EDITOR_MARGIN),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if ((selectedLayer != null || selectedPoll) && !state.posting && !state.posted) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .height(48.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MediaColors.control),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val canEdit = selectedPoll || selectedLayer?.kind == LAYER_TEXT
                        if (canEdit) {
                            PillAction(R.drawable.ic_edit, if (selectedPoll) "Edit poll" else "Edit text", callbacks.onEditSelected)
                        }
                        if (!selectedPoll) {
                            PillAction(R.drawable.ic_arrow_upward, "Bring forward", callbacks.onBringForward)
                        }
                        PillAction(R.drawable.ic_delete, "Delete layer", callbacks.onDeleteSelected)
                    }
                } else if (draft.showsBackground && state.postError == null && !state.posting && !state.posted) {
                    StoryBackgroundStrip(
                        selected = StoryBackground.named(draft.background),
                        onSelect = callbacks.onBackground,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                state.postError?.let { message ->
                    SwipeAway(onDismiss = callbacks.onDismissError) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(MediaColors.control)
                                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_error),
                                contentDescription = null,
                                tint = MediaColors.downvote,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = callbacks.onPost,
                                enabled = !state.posting,
                            ) {
                                Text("Try again", color = Color.White)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AudiencePill(
                        isPublic = draft.isPublic,
                        enabled = !state.posting && !state.posted,
                        onChange = callbacks.onAudienceChange,
                        modifier = Modifier.weight(1f),
                    )
                    PostStoryButton(
                        posting = state.posting,
                        posted = state.posted,
                        enabled = canPostEnabled(draft) && !state.posting && !state.posted,
                        onClick = callbacks.onPost,
                    )
                }
            }
        }
    }
}

/** Chooses the part of a video that goes into the story, which plays above it. */
@Composable
fun StoryTrimPanel(
    video: DraftVideo,
    startMs: Long,
    endMs: Long,
    onChange: (Long, Long) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxMs = MAX_STORY_VIDEO_SECONDS * 1000L
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(EDITOR_MARGIN)
            .clip(RoundedCornerShape(28.dp))
            .background(MediaColors.control)
            .padding(16.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Text(
                text = if (video.durationMs > maxMs) "Choose up to $MAX_STORY_VIDEO_SECONDS seconds" else "Trim",
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Spacer(Modifier.height(12.dp))
            TrimBar(
                source = video.source,
                durationMs = video.durationMs,
                startMs = startMs,
                endMs = endMs,
                maxMs = maxMs,
                frameColor = Color.White,
                onFrameColor = Color.Black,
                onChange = onChange,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onDone,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Done") }
        }
    }
}

/** One margin for everything around the story, so the controls line up. */
private val EDITOR_MARGIN = 16.dp

private fun canPostEnabled(draft: StoryDraft): Boolean =
    draft.backgroundImagePath != null ||
        draft.layout != null ||
        draft.poll != null ||
        draft.song != null ||
        draft.layers.any { (it.kind == LAYER_TEXT && !it.text.isNullOrBlank()) || it.kind == LAYER_PHOTO }

@Composable
private fun RailButton(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.38f),
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun PillAction(icon: Int, label: String, onClick: () -> Unit, tint: Color = Color.White) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Who sees the story. The same dark glass as the other tools; only the main action is solid white. */
@Composable
private fun AudiencePill(isPublic: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(CircleShape)
            .background(MediaColors.control)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        AudienceChoice("Friends", R.drawable.ic_group, R.drawable.ic_group_filled, !isPublic, enabled, Modifier.weight(1f)) { onChange(false) }
        AudienceChoice("Public", R.drawable.ic_public, R.drawable.ic_public, isPublic, enabled, Modifier.weight(1f)) { onChange(true) }
    }
}

@Composable
private fun AudienceChoice(
    label: String,
    icon: Int,
    selectedIcon: Int,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val fill by animateColorAsState(
        targetValue = if (selected) MediaColors.segmentSelected else Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "audienceFill",
    )
    val content = Color.White.copy(alpha = if (selected) 1f else 0.8f)
    Row(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .background(fill)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (textScale() < 1.5f) {
            Icon(painterResource(if (selected) selectedIcon else icon), contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PostStoryButton(posting: Boolean, posted: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(28.dp)),
        colors = ButtonDefaults.buttonColors(
            containerColor = MediaColors.controlSelected,
            contentColor = MediaColors.onControlSelected,
            disabledContainerColor = if (posting || posted) MediaColors.controlSelected else MediaColors.control,
            disabledContentColor = if (posting || posted) MediaColors.onControlSelected else MediaColors.onControl.copy(alpha = 0.5f),
        ),
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier
            .width(132.dp)
            .height(56.dp)
            .semantics {
                if (posting) stateDescription = "Posting"
            },
    ) {
        when {
            posted -> Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = "Posted",
                modifier = Modifier.size(24.dp),
            )
            posting -> {
                val transition = rememberInfiniteTransition(label = "postSpin")
                val rotation by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(900, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "postRotation",
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .graphicsLayer { rotationZ = rotation }
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(MediaColors.onControlSelected)
                        .semantics { contentDescription = "Posting" },
                )
            }
            else -> Text(
                text = "Post story",
                style = MaterialTheme.typography.labelLargeEmphasized,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun EditorLayoutScene(
    layout: DraftLayout,
    bitmap: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val palette = LayoutBackgrounds[layout.background.coerceIn(LayoutBackgrounds.indices)]
    val geometry = layoutGeometry(layout.option)
    BoxWithConstraints(
        modifier = modifier.background(Brush.verticalGradient(listOf(palette.top, palette.bottom))),
    ) {
        val w = maxWidth
        val h = maxHeight
        if (bitmap != null) {
            val imageWidth = w * geometry.imageWFraction
            val imageHeight = h * geometry.imageHFraction
            Box(
                modifier = Modifier
                    .size(imageWidth, imageHeight)
                    .offset(x = w * geometry.imageX - imageWidth / 2f, y = h * geometry.imageY - imageHeight / 2f)
                    .graphicsLayer { rotationZ = geometry.rotation }
                    .clip(RoundedCornerShape((w.value * 0.045f).dp)),
            ) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (layout.caption.isNotBlank()) {
            val density = LocalDensity.current
            Text(
                text = layout.caption,
                style = layoutCaptionStyle(palette.ink, with(density) { w.toPx() }, density),
                modifier = Modifier
                    .widthIn(max = w * LAYOUT_CAPTION_WIDTH)
                    .centerAt(w * geometry.captionX, h * geometry.captionY),
            )
        }
    }
}

@Composable
private fun EditorLayerItem(
    layer: StoryLayer,
    selected: Boolean,
    canvasW: Dp,
    canvasH: Dp,
    canvasPxW: Float,
    canvasPxH: Float,
    bitmaps: Map<String, ImageBitmap>,
    callbacks: EditorCallbacks,
    onGuides: (Boolean, Boolean, Boolean) -> Unit,
    onToolbarProximity: (ToolbarProximity) -> Unit = {},
) {
    val density = LocalDensity.current
    val gestureModifier = Modifier
        .placeCenter(layer.x.toFloat() * canvasPxW, layer.y.toFloat() * canvasPxH, mayOutgrowParent = true)
        .graphicsLayer {
            rotationZ = layer.rotation.toFloat()
            scaleX = layer.scale.toFloat()
            scaleY = layer.scale.toFloat()
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
        }
        .stickerGestures(
            key = layer.id,
            canvasWidth = canvasPxW,
            canvasHeight = canvasPxH,
            placement = Placement(layer.x, layer.y, layer.scale, layer.rotation),
            onTap = { if (layer.kind == LAYER_TEXT) callbacks.onTapText(layer.id) else callbacks.onSelect(layer.id) },
            onMoveStart = {
                callbacks.onSelect(layer.id)
                callbacks.onTransformStart()
            },
            onMove = { callbacks.onTransformLayer(layer.id, it.x, it.y, it.scale, it.rotation) },
            onMoveEnd = { callbacks.onTransformEnd(layer.id, it) },
            onGuides = onGuides,
            onToolbarProximity = onToolbarProximity,
        )
        .touchMargin(layer.scale, selected)
        .then(
            if (selected) {
                Modifier.drawWithContent {
                    drawContent()
                    drawRect(
                        color = Color.White,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            } else {
                Modifier
            },
        )

    if (layer.kind == LAYER_PHOTO) {
        val path = layer.imagePath
        if (path != null) {
            val bitmap = bitmaps[path]
            val aspect = remember(path) {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, options)
                if (options.outHeight > 0 && options.outWidth > 0) options.outWidth.toFloat() / options.outHeight else 1f
            }.let { if (bitmap != null && bitmap.height > 0) bitmap.width.toFloat() / bitmap.height else it }
            val baseWidth = canvasW * PHOTO_LAYER_WIDTH_FRACTION
            val baseHeight = baseWidth / aspect.coerceAtLeast(0.1f)
            Box(
                modifier = gestureModifier
                    .size(baseWidth, baseHeight)
                    .clip(RoundedCornerShape((canvasW.value * 0.03f).dp)),
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    AsyncImage(
                        model = File(path),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        return
    }

    val look = textLook(layer.ink, layer.backdrop)
    Box(
        modifier = gestureModifier
            .clip(RoundedCornerShape(canvasW * TEXT_CORNER))
            .background(look.plate ?: Color.Transparent)
            .padding(horizontal = canvasW * TEXT_PAD_X, vertical = canvasW * TEXT_PAD_Y),
    ) {
        Text(
            text = layer.text.orEmpty(),
            style = storyTextStyle(layer.font, layer.align, look, layerTextSizePx(canvasPxW, 1.0, layer.font), density),
            modifier = Modifier.layout { measurable, _ ->
                val longestWord = measurable.minIntrinsicWidth(Constraints.Infinity)
                val words = measurable.measure(Constraints(maxWidth = textWrapWidth(canvasPxW, layer.scale, longestWord)))
                layout(words.width, words.height) { words.place(0, 0) }
            },
        )
    }
}

@Composable
private fun EditorPollItem(
    poll: DraftPoll,
    selected: Boolean,
    canvasW: Dp,
    canvasPxW: Float,
    canvasPxH: Float,
    callbacks: EditorCallbacks,
    onGuides: (Boolean, Boolean, Boolean) -> Unit,
    onToolbarProximity: (ToolbarProximity) -> Unit = {},
) {
    val currentCallbacks = rememberUpdatedState(callbacks)
    val cardWidth = canvasW * POLL_WIDTH_FRACTION
    val gestureModifier = Modifier
        .placeCenter(poll.x.toFloat() * canvasPxW, poll.y.toFloat() * canvasPxH, mayOutgrowParent = true)
        .graphicsLayer {
            rotationZ = poll.rotation.toFloat()
            scaleX = poll.scale.toFloat()
            scaleY = poll.scale.toFloat()
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
        }
        .stickerGestures(
            key = POLL_SELECTION_ID,
            canvasWidth = canvasPxW,
            canvasHeight = canvasPxH,
            placement = Placement(poll.x, poll.y, poll.scale, poll.rotation),
            onTap = { callbacks.onSelect(POLL_SELECTION_ID) },
            onMoveStart = {
                callbacks.onSelect(POLL_SELECTION_ID)
                callbacks.onTransformStart()
            },
            onMove = { callbacks.onTransformPoll(it.x, it.y, it.scale, it.rotation) },
            onMoveEnd = { callbacks.onTransformEnd(POLL_SELECTION_ID, it) },
            onGuides = onGuides,
            onToolbarProximity = onToolbarProximity,
        )
        .touchMargin(poll.scale, selected)
        .width(cardWidth)
        .onGloballyPositioned { coords ->
            if (coords.size.width > 0) {
                currentCallbacks.value.onPollAspect(coords.size.height.toDouble() / coords.size.width)
            }
        }
        .then(
            if (selected) {
                Modifier.drawWithContent {
                    drawContent()
                    drawRect(
                        color = Color.White,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            } else {
                Modifier
            },
        )
    Box(modifier = gestureModifier) {
        PollCard(
            question = poll.question,
            options = poll.options,
            cardWidth = cardWidth,
        )
    }
}
