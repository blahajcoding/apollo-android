package dev.blahaj.apollo.ui.chat

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.GroupPosition
import dev.blahaj.apollo.data.PendingMessage
import dev.blahaj.apollo.data.PendingStatus
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.data.daySeparator
import dev.blahaj.apollo.data.roomTitle
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.GroupAvatar
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.UnsupportedIcon
import dev.blahaj.apollo.ui.home.rememberNow
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.theme.Space
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatUiState(
    val input: String = "",
    val attachMenuOpen: Boolean = false,
    val selectedSeq: Long? = null,
    val replyToSeq: Long? = null,
    val unsendConfirmSeq: Long? = null,
    val highlightSeq: Long? = null,
    val showNewMessages: Boolean = false,
)

enum class ChatMenuAction { ViewProfile, NewEvent, Mute, Report, Block }

private data class PhotoDraft(val bytes: ByteArray)

private sealed interface ChatPhotoSource {
    data class Url(val url: String) : ChatPhotoSource
    data class Base64(val data: String) : ChatPhotoSource
    data class Bytes(val bytes: ByteArray) : ChatPhotoSource
}

private object ActiveChatRoom {
    private var current: String? = null

    fun activate(repo: ApolloRepository, roomId: String) {
        current = roomId
        repo.setActiveRoom(roomId)
    }

    fun release(repo: ApolloRepository, roomId: String) {
        if (current == roomId) {
            current = null
            repo.setActiveRoom(null)
        }
    }
}

internal suspend fun encodeChatPhoto(context: android.content.Context, uri: android.net.Uri): ByteArray? =
    Photos.jpeg(context, uri, maxEdge = Photos.UPLOAD_EDGE, quality = 85)

internal suspend fun decodeChatPhoto(bytes: ByteArray, maxEdge: Int = 1080): Bitmap? =
    Photos.decode(bytes, maxEdge = maxEdge)

internal suspend fun decodeChatBase64(value: String, maxEdge: Int = 1080): Bitmap? {
    val payload = value.substringAfter("base64,", value)
    val bytes = withContext(Dispatchers.IO) {
        runCatching { Base64.getDecoder().decode(payload) }.getOrNull()
    } ?: return null
    return Photos.decode(bytes, maxEdge = maxEdge)
}

private fun photoSourceFor(image: String?): ChatPhotoSource? {
    val value = image?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        value.startsWith("https://") || value.startsWith("http://") -> ChatPhotoSource.Url(value)
        isInlineImage(value) -> ChatPhotoSource.Base64(value)
        else -> null
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChatScreen(roomId: String, seq: Long? = null) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val unsupported = LocalUnsupported.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val me by repo.me.collectAsStateWithLifecycle()
    val state by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    val pendingMap by repo.pendingMessages.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val now = rememberNow()

    var input by rememberSaveable(roomId) { mutableStateOf("") }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var selectedSeq by remember { mutableStateOf<Long?>(null) }
    var replyToSeq by rememberSaveable(roomId) { mutableStateOf<Long?>(null) }
    var unsendConfirmSeq by remember { mutableStateOf<Long?>(null) }
    var highlightSeq by remember { mutableStateOf<Long?>(null) }
    var showNewMessages by remember { mutableStateOf(false) }
    var handledSeq by rememberSaveable(roomId) { mutableStateOf<Long?>(null) }
    var checked by remember(roomId) { mutableStateOf(false) }
    var loadingEarlier by remember(roomId) { mutableStateOf(false) }
    var historyError by remember(roomId) { mutableStateOf<String?>(null) }
    var photoDraft by remember { mutableStateOf<PhotoDraft?>(null) }
    var removeFriendDialog by remember { mutableStateOf(false) }
    val reactionOverrides = remember(roomId) { mutableStateMapOf<Long, List<MessageReaction>>() }
    var lastSeenCount by remember(roomId) { mutableStateOf(-1) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = encodeChatPhoto(context, uri)
                if (bytes != null) {
                    photoDraft = PhotoDraft(bytes)
                } else {
                    snackbar.show("Couldn't read that photo. Try another one.")
                }
            }
        }
    }

    LaunchedEffect(roomId) {
        ActiveChatRoom.activate(repo, roomId)
        repo.refresh()
        checked = true
    }
    DisposableEffect(roomId) {
        onDispose { ActiveChatRoom.release(repo, roomId) }
    }

    val room = state?.rooms?.firstOrNull { it.id == roomId }
    val pending = pendingMap[roomId].orEmpty()
    val messages = remember(room?.messages) {
        room?.messages.orEmpty().distinctBy { it.seq }.sortedBy { it.seq }
    }
    val hasEarlier = room?.hasEarlier ?: false
    val otherRef = room?.takeIf { it.group == null }?.members?.firstOrNull { it.id != me?.id }
    val otherProfile = otherRef?.let { ref ->
        ref.profile ?: state?.friends?.firstOrNull { it.id == ref.id }
    }
    val otherId = otherRef?.id

    LaunchedEffect(messages) {
        reactionOverrides.keys.toList().forEach { messageSeq ->
            val message = messages.firstOrNull { it.seq == messageSeq }
            val override = reactionOverrides[messageSeq]
            if (message != null && override != null && message.reactions == override) {
                reactionOverrides.remove(messageSeq)
            }
        }
    }
    LaunchedEffect(highlightSeq) {
        val target = highlightSeq ?: return@LaunchedEffect
        delay(600)
        if (highlightSeq == target) highlightSeq = null
    }
    LaunchedEffect(seq, messages.size, room?.id) {
        if (seq != null && handledSeq != seq && room != null && messages.any { it.seq == seq }) {
            handledSeq = seq
            highlightSeq = seq
        }
    }
    val visibleCount = messages.size + pending.size
    LaunchedEffect(visibleCount, room?.id) {
        if (lastSeenCount >= 0 && visibleCount > lastSeenCount && listState.firstVisibleItemIndex > 0) {
            showNewMessages = true
        }
        lastSeenCount = visibleCount
    }
    LaunchedEffect(listState.firstVisibleItemIndex) {
        if (listState.firstVisibleItemIndex == 0 && showNewMessages) showNewMessages = false
    }

    fun loadEarlier() {
        if (loadingEarlier) return
        val oldest = messages.minOfOrNull { it.seq } ?: return
        loadingEarlier = true
        historyError = null
        scope.launch {
            val result = repo.getRoomHistory(roomId, before = oldest)
            loadingEarlier = false
            result.fold(
                onSuccess = {},
                onFailure = { failure -> historyError = failure.userMessage() },
            )
        }
    }

    fun retryPendingMessage(clientId: String) {
        scope.launch {
            val result = repo.retryPending(roomId, clientId)
            if (result.isFailure) {
                val message = result.exceptionOrNull()?.userMessage() ?: "Message not sent."
                val stillPending = repo.pendingMessages.value[roomId]?.any { it.clientId == clientId } == true
                if (stillPending) {
                    snackbar.show(
                        message,
                        action = "Retry",
                        onAction = { retryPendingMessage(clientId) },
                    )
                } else {
                    snackbar.show(message)
                }
            }
        }
    }

    fun sendText() {
        val body = input.trim()
        if (body.isEmpty()) return
        val reply = replyToSeq?.let { targetSeq ->
            messages.firstOrNull { it.seq == targetSeq }?.let(::messageToQuote)
        }
        val clientId = UUID.randomUUID().toString()
        input = ""
        replyToSeq = null
        selectedSeq = null
        scope.launch {
            val result = repo.sendMessage(roomId, text = body, reply = reply, clientId = clientId)
            if (result.isFailure) {
                val message = result.exceptionOrNull()?.userMessage() ?: "Message not sent."
                val hasPending = repo.pendingMessages.value[roomId]?.any { it.clientId == clientId } == true
                if (hasPending) {
                    snackbar.show(message, action = "Retry", onAction = { retryPendingMessage(clientId) })
                } else {
                    snackbar.show(message)
                }
            }
        }
    }

    fun sendPhoto(draft: PhotoDraft, caption: String, snap: Boolean) {
        val clientId = UUID.randomUUID().toString()
        scope.launch {
            val result = repo.sendMessage(
                roomId = roomId,
                text = caption.trim().ifBlank { null },
                photoJpeg = draft.bytes,
                snap = snap.takeIf { it },
                clientId = clientId,
            )
            if (result.isFailure) {
                val message = result.exceptionOrNull()?.userMessage() ?: "Photo not sent."
                val hasPending = repo.pendingMessages.value[roomId]?.any { it.clientId == clientId } == true
                if (hasPending) {
                    snackbar.show(message, action = "Retry", onAction = { retryPendingMessage(clientId) })
                } else {
                    snackbar.show(message)
                }
            }
        }
    }

    fun react(messageSeq: Long, emoji: String) {
        val message = messages.firstOrNull { it.seq == messageSeq } ?: return
        val current = reactionOverrides[messageSeq] ?: message.reactions
        val target = reactionTarget(current, emoji)
        reactionOverrides[messageSeq] = applyReaction(current, target)
        selectedSeq = null
        scope.launch {
            val result = repo.reactMessage(messageSeq, target)
            result.fold(
                onSuccess = { reactionOverrides.remove(messageSeq) },
                onFailure = { failure ->
                    reactionOverrides.remove(messageSeq)
                    snackbar.show(failure.userMessage())
                },
            )
        }
    }

    if (me == null) return
    val currentMe = me ?: return

    if (state == null) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                OfflineBanner(sync = sync, onRetry = { scope.launch { repo.refresh() } })
                when {
                    sync is SyncStatus.Loading -> CenterLoading(Modifier.fillMaxSize())
                    else -> EmptyState(
                        icon = R.drawable.ic_chat_bubble,
                        shape = androidx.compose.material3.MaterialShapes.SoftBurst,
                        title = "Couldn't load chat",
                        body = when (val s = sync) {
                            is SyncStatus.Error -> s.message
                            is SyncStatus.Offline -> "Check your connection and try again."
                            else -> "Check your connection and try again."
                        },
                        button = "Try again",
                        onButton = { scope.launch { repo.refresh() } },
                        isError = true,
                    )
                }
            }
        }
        return
    }

    if (room == null) {
        // A chat that was just created may not be in the synced list yet.
        if (!checked) {
            Surface(modifier = Modifier.fillMaxSize()) { CenterLoading(Modifier.fillMaxSize()) }
            return
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            EmptyState(
                icon = R.drawable.ic_chat_bubble,
                shape = androidx.compose.material3.MaterialShapes.SoftBurst,
                title = "Chat not found",
                body = "This chat may no longer be available.",
                button = "Go back",
                onButton = { navigator.back() },
            )
        }
        return
    }

    val ui = ChatUiState(
        input = input,
        attachMenuOpen = attachMenuOpen,
        selectedSeq = selectedSeq,
        replyToSeq = replyToSeq,
        unsendConfirmSeq = unsendConfirmSeq,
        highlightSeq = highlightSeq,
        showNewMessages = showNewMessages,
    )

    ChatContent(
        room = room,
        me = currentMe,
        friends = state?.friends.orEmpty(),
        messages = messages,
        pending = pending,
        pendingReactionOverrides = reactionOverrides.toMap(),
        sync = sync,
        now = now,
        isDemo = repo.isDemo,
        hasEarlier = hasEarlier,
        loadingEarlier = loadingEarlier,
        historyError = historyError,
        ui = ui,
        listState = listState,
        onInputChange = { input = it },
        onSend = { sendText() },
        onVoiceUnsupported = {
            unsupported.show("Voice messages", "Voice messages can't be sent from Android yet.")
        },
        onAttachMenuOpenChange = { attachMenuOpen = it },
        onPickPhoto = {
            attachMenuOpen = false
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onGifUnsupported = {
            attachMenuOpen = false
            unsupported.show("GIF search", "GIF search isn't available on Android yet.")
        },
        onPlanEvent = {
            attachMenuOpen = false
            navigator.go(Route.NewEvent(invitee = otherId))
        },
        onBack = { navigator.back() },
        onOpenProfile = { id -> navigator.go(Route.Profile(id)) },
        onMoreMenuAction = { action ->
            when (action) {
                ChatMenuAction.ViewProfile -> otherId?.let { navigator.go(Route.Profile(it)) }
                ChatMenuAction.NewEvent -> navigator.go(Route.NewEvent(invitee = otherId))
                ChatMenuAction.Mute -> unsupported.show("Mute chats", "Muting chats isn't available on Android yet.")
                ChatMenuAction.Report -> unsupported.show(
                    "Report messages",
                    "Reports can't be sent from Android yet. To reach Apollo's review team, report this message in the iPhone app.",
                )
                ChatMenuAction.Block -> {
                    val isFriend = otherId != null && state?.friends?.any { it.id == otherId } == true
                    unsupported.show(
                        "Block",
                        "Blocking isn't available on Android yet. You can remove this friend now, and block them in the iPhone app.",
                        altLabel = if (isFriend) "Remove friend" else null,
                        onAlt = if (isFriend) ({ removeFriendDialog = true }) else null,
                    )
                }
            }
        },
        onLongPressMessage = { message -> selectedSeq = message.seq },
        onDismissSelection = { selectedSeq = null },
        onReact = { messageSeq, emoji -> react(messageSeq, emoji) },
        onReply = { message ->
            replyToSeq = message.seq
            selectedSeq = null
        },
        onCopy = { message ->
            message.text?.let { clipboard.setText(AnnotatedString(it)) }
            selectedSeq = null
            snackbar.show("Copied")
        },
        onUnsendRequest = { message ->
            selectedSeq = null
            unsendConfirmSeq = message.seq
        },
        onConfirmUnsend = { messageSeq ->
            unsendConfirmSeq = null
            scope.launch {
                val result = repo.unsendMessage(messageSeq)
                if (result.isSuccess) {
                    snackbar.show(if (repo.isDemo) "Message unsent (demo)" else "Message unsent")
                } else {
                    snackbar.show(result.exceptionOrNull()?.userMessage() ?: "Couldn't unsend that message.")
                }
            }
        },
        onDismissUnsend = { unsendConfirmSeq = null },
        onReport = {
            selectedSeq = null
            unsupported.show(
                "Report messages",
                "Reports can't be sent from Android yet. To reach Apollo's review team, report this message in the iPhone app.",
            )
        },
        onRetryPending = { clientId -> retryPendingMessage(clientId) },
        onDeletePending = { clientId -> repo.discardPending(roomId, clientId) },
        onQuoteClick = { messageSeq -> highlightSeq = messageSeq },
        onClearReply = { replyToSeq = null },
        onLoadEarlier = { loadEarlier() },
        onShowNewMessages = {
            showNewMessages = false
            scope.launch { listState.animateScrollToItem(0) }
        },
        onRetry = { scope.launch { repo.refresh() } },
    )

    photoDraft?.let { draft ->
        PhotoPreviewSheet(
            draft = draft,
            onDismiss = { photoDraft = null },
            onSend = { caption, snap ->
                val current = draft
                photoDraft = null
                sendPhoto(current, caption, snap)
            },
        )
    }
    if (removeFriendDialog) {
        val name = otherProfile?.name ?: "this person"
        ConfirmDialog(
            title = "Remove friend?",
            body = "This removes $name from your friends.",
            confirm = "Remove",
            onConfirm = {
                removeFriendDialog = false
                otherId?.let { id ->
                    scope.launch {
                        val result = repo.cancelFriend(id)
                        if (result.isSuccess) {
                            val suffix = if (repo.isDemo) " (demo)" else ""
                            snackbar.show("Removed $name$suffix")
                        } else {
                            snackbar.show(result.exceptionOrNull()?.userMessage() ?: "Couldn't remove friend.")
                        }
                    }
                }
            },
            onDismiss = { removeFriendDialog = false },
            destructive = true,
        )
    }
}

@Composable
private fun PhotoPreviewSheet(
    draft: PhotoDraft,
    onDismiss: () -> Unit,
    onSend: (caption: String, snap: Boolean) -> Unit,
) {
    var caption by rememberSaveable { mutableStateOf("") }
    var viewOnce by rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    var preview by remember(draft) { mutableStateOf<Bitmap?>(null) }
    var previewFailed by remember(draft) { mutableStateOf(false) }
    LaunchedEffect(draft) {
        val bitmap = decodeChatPhoto(draft.bytes, maxEdge = 1080)
        if (bitmap != null) {
            preview = bitmap
        } else {
            previewFailed = true
        }
    }
    ApolloSheet(
        title = "Photo",
        onDismiss = onDismiss,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(scheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            val image = preview
            when {
                image != null -> Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "Selected photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                previewFailed -> Text(
                    text = "Couldn't show this photo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.error,
                )
                else -> CenterLoading()
            }
        }
        Spacer(Modifier.height(12.dp))
        LabeledField(
            label = "Caption",
            value = caption,
            onValueChange = { caption = it },
            placeholder = "Add a caption",
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("View once", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "The photo disappears after it's opened.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Switch(checked = viewOnce, onCheckedChange = { viewOnce = it })
        }
        Spacer(Modifier.height(16.dp))
        Button(
            shapes = ButtonDefaults.shapes(),
            onClick = { onSend(caption, viewOnce) },
            enabled = preview != null && !previewFailed,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Send")
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChatContent(
    room: Room,
    me: UserProfile,
    friends: List<UserProfile>,
    messages: List<Message>,
    pending: List<PendingMessage>,
    pendingReactionOverrides: Map<Long, List<MessageReaction>> = emptyMap(),
    sync: SyncStatus = SyncStatus.Idle,
    now: Long,
    isDemo: Boolean = false,
    hasEarlier: Boolean = false,
    loadingEarlier: Boolean = false,
    historyError: String? = null,
    ui: ChatUiState = ChatUiState(),
    listState: LazyListState = rememberLazyListState(),
    onInputChange: (String) -> Unit = {},
    onSend: () -> Unit = {},
    onVoiceUnsupported: () -> Unit = {},
    onAttachMenuOpenChange: (Boolean) -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onGifUnsupported: () -> Unit = {},
    onPlanEvent: () -> Unit = {},
    onBack: () -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onMoreMenuAction: (ChatMenuAction) -> Unit = {},
    onLongPressMessage: (Message) -> Unit = {},
    onDismissSelection: () -> Unit = {},
    onReact: (Long, String) -> Unit = { _, _ -> },
    onReply: (Message) -> Unit = {},
    onCopy: (Message) -> Unit = {},
    onUnsendRequest: (Message) -> Unit = {},
    onConfirmUnsend: (Long) -> Unit = {},
    onDismissUnsend: () -> Unit = {},
    onReport: () -> Unit = {},
    onRetryPending: (String) -> Unit = {},
    onDeletePending: (String) -> Unit = {},
    onQuoteClick: (Long) -> Unit = {},
    onClearReply: () -> Unit = {},
    onLoadEarlier: () -> Unit = {},
    onShowNewMessages: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val isGroup = room.group != null || room.members.count { it.id != me.id } > 1
    val otherRef = room.members.firstOrNull { it.id != me.id }
    val otherProfile = otherRef?.let { ref ->
        ref.profile ?: friends.firstOrNull { it.id == ref.id }
    }
    val title = roomTitle(room, me, friends)
    val subtitle = when {
        room.typing.isNotEmpty() -> "typing..."
        isGroup -> "Group"
        otherProfile != null && isOnlineProfile(otherProfile, now) -> "Active now"
        otherProfile != null -> "@${otherProfile.username}"
        else -> ""
    }
    val items = remember(messages, pending, me.id, isGroup, now) {
        buildChatItems(messages, pending, me.id, isGroup, now)
    }
    val reversed = remember(items) { items.asReversed() }
    val visibleMax = listState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1
    val requestEarlier = shouldLoadEarlier(
        maxVisibleIndex = visibleMax,
        itemCount = listState.layoutInfo.totalItemsCount,
        hasEarlier = hasEarlier,
        loading = loadingEarlier || historyError != null,
    )
    LaunchedEffect(requestEarlier) {
        if (requestEarlier) onLoadEarlier()
    }
    LaunchedEffect(ui.highlightSeq, reversed) {
        val target = ui.highlightSeq ?: return@LaunchedEffect
        val index = reversed.indexOfFirst { it is ChatItem.MessageItem && it.message.seq == target }
        if (index >= 0) listState.animateScrollToItem(index)
    }
    val replyTarget = ui.replyToSeq?.let { targetSeq -> messages.firstOrNull { it.seq == targetSeq } }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = scheme.surface,
        topBar = {
            ChatTopBar(
                eyeMe = me,
                friendList = friends,
                room = room,
                isGroup = isGroup,
                otherProfile = otherProfile,
                title = title,
                subtitle = subtitle,
                subtitlePrimary = room.typing.isNotEmpty(),
                isDemo = isDemo,
                onBack = onBack,
                onOpenProfile = onOpenProfile,
                onMoreMenuAction = onMoreMenuAction,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            OfflineBanner(sync = sync, onRetry = onRetry)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (messages.isEmpty() && pending.isEmpty()) {
                    ChatEmptyState(
                        isGroup = isGroup,
                        otherProfile = otherProfile,
                        me = me,
                        room = room,
                        friends = friends,
                        title = title,
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        itemsIndexed(
                            items = reversed,
                            key = { index, item ->
                                when (item) {
                                    is ChatItem.Separator -> "sep-${item.day}-${item.time}-$index"
                                    is ChatItem.MessageItem -> "m-${item.message.seq}"
                                    is ChatItem.PendingItem -> "p-${item.pending.clientId}"
                                }
                            },
                        ) { revIndex, item ->
                            val nextOlder = reversed.getOrNull(revIndex + 1)
                            when (item) {
                                is ChatItem.Separator -> ChatSeparator(item)
                                is ChatItem.MessageItem -> {
                                    val message = item.message
                                    val reactions = pendingReactionOverrides[message.seq] ?: message.reactions
                                    val gapBefore = chatGapBefore(
                                        position = item.position,
                                        hasOlder = nextOlder is ChatItem.MessageItem || nextOlder is ChatItem.PendingItem,
                                    )
                                    ChatMessageRow(
                                        spec = bubbleSpecFor(message, reactions, photoUrl = LocalRepo.current.messagePhotoUrl(message.seq)).copy(
                                            replySenderName = message.reply?.let {
                                                resolveFullName(it.sender, me, friends, room)
                                            },
                                        ),
                                        mine = item.mine,
                                        position = item.position,
                                        senderName = resolveName(message.sender, me, friends, room),
                                        senderProfile = resolveProfile(message.sender, me, friends, room),
                                        showSender = isGroup && item.showSender,
                                        showAvatar = isGroup && item.showAvatar,
                                        groupRoom = isGroup,
                                        highlighted = ui.highlightSeq == message.seq,
                                        selected = ui.selectedSeq == message.seq,
                                        dimmed = ui.selectedSeq != null && ui.selectedSeq != message.seq,
                                        isLastOverall = revIndex == 0,
                                        status = if (item.mine && revIndex == 0) BubbleStatus.Sent else null,
                                        gapBefore = gapBefore,
                                        onLongPress = { onLongPressMessage(message) },
                                        onTap = { if (ui.selectedSeq != null) onDismissSelection() },
                                        onQuoteClick = onQuoteClick,
                                        onReactionClick = { emoji -> onReact(message.seq, emoji) },
                                        onReact = { emoji -> onReact(message.seq, emoji) },
                                        onReply = { onReply(message) },
                                        onCopy = { onCopy(message) },
                                        onUnsend = { onUnsendRequest(message) },
                                        onReport = onReport,
                                    )
                                }
                                is ChatItem.PendingItem -> {
                                    val pendingItem = item.pending
                                    val gapBefore = chatGapBefore(
                                        position = item.position,
                                        hasOlder = nextOlder is ChatItem.MessageItem || nextOlder is ChatItem.PendingItem,
                                    )
                                    ChatPendingRow(
                                        pending = pendingItem,
                                        spec = pendingBubbleSpecFor(pendingItem).copy(
                                            replySenderName = pendingItem.reply?.let {
                                                resolveFullName(it.sender, me, friends, room)
                                            },
                                        ),
                                        position = item.position,
                                        senderName = "You",
                                        senderProfile = me,
                                        showSender = isGroup && item.showSender,
                                        showAvatar = isGroup && item.showAvatar,
                                        groupRoom = isGroup,
                                        isLastOverall = revIndex == 0,
                                        gapBefore = gapBefore,
                                        onRetry = { onRetryPending(pendingItem.clientId) },
                                        onDelete = { onDeletePending(pendingItem.clientId) },
                                    )
                                }
                            }
                        }
                        if (loadingEarlier) {
                            item(key = "history-loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LoadingIndicator(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .semantics { contentDescription = "Loading earlier messages" },
                                    )
                                }
                            }
                        }
                        if (historyError != null) {
                            item(key = "history-error") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = historyError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.error,
                                    )
                                    TextButton(shapes = ButtonDefaults.shapes(), onClick = onLoadEarlier) { Text("Retry") }
                                }
                            }
                        }
                    }
                }
                if (ui.showNewMessages) {
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = onShowNewMessages,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_downward),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("New messages")
                    }
                }
            }
            if (!room.canSend) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "You can't message this person right now.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                ChatComposer(
                    input = ui.input,
                    attachMenuOpen = ui.attachMenuOpen,
                    replyTarget = replyTarget,
                    me = me,
                    friends = friends,
                    room = room,
                    onInputChange = onInputChange,
                    onSend = onSend,
                    onVoiceUnsupported = onVoiceUnsupported,
                    onAttachMenuOpenChange = onAttachMenuOpenChange,
                    onPickPhoto = onPickPhoto,
                    onGifUnsupported = onGifUnsupported,
                    onPlanEvent = onPlanEvent,
                    onClearReply = onClearReply,
                )
            }
        }
    }

    val unsendSeq = ui.unsendConfirmSeq
    if (unsendSeq != null) {
        ConfirmDialog(
            title = "Unsend this message?",
            body = "It disappears for everyone.",
            confirm = "Unsend",
            onConfirm = { onConfirmUnsend(unsendSeq) },
            onDismiss = onDismissUnsend,
            destructive = true,
        )
    }
}

private fun isOnlineProfile(profile: UserProfile, now: Long): Boolean {
    val seen = profile.lastSeen?.epochSeconds ?: return false
    val diff = now - seen
    return diff in -5..299
}

private fun resolveProfile(
    userId: String,
    me: UserProfile,
    friends: List<UserProfile>,
    room: Room,
): UserProfile? {
    if (userId == me.id) return me
    friends.firstOrNull { it.id == userId }?.let { return it }
    room.members.firstOrNull { it.id == userId }?.profile?.let { return it }
    return null
}

private fun resolveName(
    userId: String,
    me: UserProfile,
    friends: List<UserProfile>,
    room: Room,
): String {
    val profile = resolveProfile(userId, me, friends, room)
    return when {
        userId == me.id -> "You"
        profile != null -> profile.name.substringBefore(' ')
        else -> "Someone"
    }
}

private fun resolveFullName(
    userId: String,
    me: UserProfile,
    friends: List<UserProfile>,
    room: Room,
): String {
    val profile = resolveProfile(userId, me, friends, room)
    return when {
        userId == me.id -> "You"
        profile != null -> profile.name
        else -> "Someone"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTopBar(
    eyeMe: UserProfile,
    friendList: List<UserProfile>,
    room: Room,
    isGroup: Boolean,
    otherProfile: UserProfile?,
    title: String,
    subtitle: String,
    subtitlePrimary: Boolean,
    isDemo: Boolean,
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onMoreMenuAction: (ChatMenuAction) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var moreOpen by remember { mutableStateOf(false) }
    TopAppBar(
        navigationIcon = {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = "Back",
                )
            }
        },
        title = {
            Row(
                modifier = Modifier
                    .clickable(
                        enabled = !isGroup && otherProfile != null,
                        role = Role.Button,
                        onClick = { otherProfile?.let { onOpenProfile(it.id) } },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!isGroup && otherProfile != null) {
                    Avatar(
                        userId = otherProfile.id,
                        name = otherProfile.name,
                        size = 40.dp,
                        revision = otherProfile.revision,
                    )
                } else {
                    val people = room.members
                        .filter { it.id != eyeMe.id }
                        .mapNotNull { ref -> ref.profile ?: friendList.firstOrNull { it.id == ref.id } }
                    GroupAvatar(people = people, size = 40.dp)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (subtitlePrimary) scheme.primary else scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        actions = {
            if (isDemo) DemoChip()
            Box {
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { moreOpen = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = "More options",
                    )
                }
                DropdownMenuPopup(
                    expanded = moreOpen,
                    onDismissRequest = { moreOpen = false },
                    popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below),
                ) {
                    ChatOverflowMenu(
                        onAction = { action ->
                            moreOpen = false
                            onMoreMenuAction(action)
                        },
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = scheme.surface,
            scrolledContainerColor = scheme.surfaceContainer,
        ),
    )
}

@Composable
private fun ChatOverflowMenu(onAction: (ChatMenuAction) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val unsupportedColors = MenuDefaults.itemColors(
        textColor = scheme.onSurfaceVariant,
        leadingIconColor = scheme.onSurfaceVariant,
        trailingIconColor = scheme.onSurfaceVariant,
    )
    Column {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 3)) {
            DropdownMenuItem(
                onClick = { onAction(ChatMenuAction.ViewProfile) },
                text = { Text("View profile") },
                shape = MenuDefaults.itemShape(0, 2).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_person), contentDescription = null) },
            )
            DropdownMenuItem(
                onClick = { onAction(ChatMenuAction.NewEvent) },
                text = { Text("New event") },
                shape = MenuDefaults.itemShape(1, 2).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_calendar_add_on), contentDescription = null) },
            )
        }
        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 3)) {
            DropdownMenuItem(
                onClick = { onAction(ChatMenuAction.Mute) },
                text = { Text("Mute") },
                shape = MenuDefaults.itemShape(0, 2).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_volume_off), contentDescription = null) },
                trailingContent = { UnsupportedIcon() },
                colors = unsupportedColors,
            )
            DropdownMenuItem(
                onClick = { onAction(ChatMenuAction.Report) },
                text = { Text("Report") },
                shape = MenuDefaults.itemShape(1, 2).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_flag), contentDescription = null) },
                trailingContent = { UnsupportedIcon() },
                colors = unsupportedColors,
            )
        }
        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(2, 3)) {
            DropdownMenuItem(
                onClick = { onAction(ChatMenuAction.Block) },
                text = { Text("Block") },
                shape = MenuDefaults.itemShape(0, 1).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_block), contentDescription = null) },
                trailingContent = { UnsupportedIcon() },
                colors = unsupportedColors,
            )
        }
    }
}

@Composable
private fun ChatEmptyState(
    isGroup: Boolean,
    otherProfile: UserProfile?,
    me: UserProfile,
    room: Room,
    friends: List<UserProfile>,
    title: String,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (!isGroup && otherProfile != null) {
            Avatar(
                userId = otherProfile.id,
                name = otherProfile.name,
                size = 96.dp,
                revision = otherProfile.revision,
            )
        } else {
            val people = room.members
                .filter { it.id != me.id }
                .mapNotNull { ref -> ref.profile ?: friends.firstOrNull { it.id == ref.id } }
            GroupAvatar(people = people, size = 96.dp)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        val greeting = if (!isGroup && otherProfile != null) {
            "Say hi to ${otherProfile.name.substringBefore(' ')}."
        } else {
            "Say hi to everyone."
        }
        Text(
            text = greeting,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ChatSeparator(item: ChatItem.Separator) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(item.day) }
                append(" ")
                withStyle(SpanStyle(fontFeatureSettings = "tnum")) { append(item.time) }
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class BubbleSpec(
    val time: String? = null,
    val text: String? = null,
    val image: String? = null,
    val gifId: String? = null,
    val voiceDuration: Double? = null,
    val videoDuration: Double? = null,
    val snap: Boolean? = null,
    val expired: Boolean? = null,
    val blast: Boolean = false,
    val unsent: Boolean = false,
    val reply: MessageQuote? = null,
    val replySenderName: String? = null,
    val reactions: List<MessageReaction> = emptyList(),
    val photoSource: ChatPhotoSource? = null,
)

private fun bubbleSpecFor(message: Message, reactions: List<MessageReaction>, photoUrl: String? = null): BubbleSpec = BubbleSpec(
    time = chatTimeLabel(message.created.epochSeconds),
    text = message.text,
    image = message.image,
    gifId = message.gifID,
    voiceDuration = message.voiceDuration,
    videoDuration = message.videoDuration,
    snap = message.snap,
    expired = message.expired,
    blast = message.blast == true,
    unsent = message.unsent == true,
    reply = message.reply,
    reactions = reactions,
    // A snap is only for the person who opens it, so its photo is never downloaded here.
    photoSource = photoSourceFor(message.image)
        ?: photoUrl?.takeIf { message.image != null && message.snap != true }?.let { ChatPhotoSource.Url(it) },
)

private fun pendingBubbleSpecFor(pending: PendingMessage): BubbleSpec = BubbleSpec(
    time = chatTimeLabel(pending.createdAt),
    text = pending.text,
    gifId = pending.gifId,
    snap = pending.snap,
    reply = pending.reply,
    photoSource = pending.photoJpeg?.let { ChatPhotoSource.Bytes(it) },
)

private sealed interface BubbleStatus {
    data object Sending : BubbleStatus
    data object Sent : BubbleStatus
    data class Failed(val message: String) : BubbleStatus
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatMessageRow(
    spec: BubbleSpec,
    mine: Boolean,
    position: GroupPosition,
    senderName: String,
    senderProfile: UserProfile?,
    showSender: Boolean,
    showAvatar: Boolean,
    groupRoom: Boolean,
    highlighted: Boolean,
    selected: Boolean,
    dimmed: Boolean,
    isLastOverall: Boolean,
    status: BubbleStatus?,
    gapBefore: Dp,
    onLongPress: () -> Unit,
    onTap: () -> Unit,
    onQuoteClick: (Long) -> Unit,
    onReactionClick: (String) -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onUnsend: () -> Unit,
    onReport: () -> Unit,
) {
    if (spec.unsent) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = gapBefore, bottom = 4.dp)
                .graphicsLayer { alpha = if (dimmed) 0.4f else 1f },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$senderName unsent a message",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    ChatBubbleLayout(
        spec = spec,
        mine = mine,
        position = position,
        senderName = senderName,
        senderProfile = senderProfile,
        showSender = showSender,
        showAvatar = showAvatar,
        groupRoom = groupRoom,
        highlighted = highlighted,
        selected = selected,
        dimmed = dimmed,
        isLastOverall = isLastOverall,
        status = status,
        gapBefore = gapBefore,
        onLongPress = onLongPress,
        onTap = onTap,
        onQuoteClick = onQuoteClick,
        onReactionClick = onReactionClick,
        onReact = onReact,
        onReply = onReply,
        onCopy = onCopy,
        onUnsend = onUnsend,
        onReport = onReport,
        onDelete = null,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatPendingRow(
    pending: PendingMessage,
    spec: BubbleSpec,
    position: GroupPosition,
    senderName: String,
    senderProfile: UserProfile?,
    showSender: Boolean,
    showAvatar: Boolean,
    groupRoom: Boolean,
    isLastOverall: Boolean,
    gapBefore: Dp,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val failed = pending.state as? PendingStatus.Failed
    val status = when {
        failed != null -> BubbleStatus.Failed(failed.message)
        isLastOverall -> BubbleStatus.Sending
        else -> null
    }
    ChatBubbleLayout(
        spec = spec,
        mine = true,
        position = position,
        senderName = senderName,
        senderProfile = senderProfile,
        showSender = showSender,
        showAvatar = showAvatar,
        groupRoom = groupRoom,
        highlighted = false,
        selected = false,
        dimmed = false,
        isLastOverall = isLastOverall,
        status = status,
        gapBefore = gapBefore,
        onLongPress = null,
        onTap = {},
        onQuoteClick = {},
        onReactionClick = {},
        onReact = {},
        onReply = {},
        onCopy = {},
        onUnsend = {},
        onReport = {},
        onRetry = onRetry,
        onDelete = onDelete,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubbleLayout(
    spec: BubbleSpec,
    mine: Boolean,
    position: GroupPosition,
    senderName: String,
    senderProfile: UserProfile?,
    showSender: Boolean,
    showAvatar: Boolean,
    groupRoom: Boolean,
    highlighted: Boolean,
    selected: Boolean,
    dimmed: Boolean,
    isLastOverall: Boolean,
    status: BubbleStatus?,
    gapBefore: Dp,
    onLongPress: (() -> Unit)?,
    onTap: () -> Unit,
    onQuoteClick: (Long) -> Unit,
    onReactionClick: (String) -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onUnsend: () -> Unit,
    onReport: () -> Unit,
    onRetry: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.03f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "bubbleScale",
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = gapBefore)
            .graphicsLayer { alpha = if (dimmed) 0.4f else 1f },
    ) {
        val maxBubble = maxWidth * 0.78f
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom,
        ) {
            if (groupRoom && !mine) {
                if (showAvatar && senderProfile != null) {
                    Avatar(senderProfile.id, senderProfile.name, 28.dp, revision = senderProfile.revision)
                } else {
                    Spacer(Modifier.size(28.dp))
                }
                Spacer(Modifier.width(8.dp))
            }
            Column(
                modifier = Modifier.widthIn(max = maxBubble),
                horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
            ) {
                if (selected) {
                    ReactionPicker(onReact = onReact)
                    Spacer(Modifier.height(8.dp))
                }
                if (groupRoom && showSender) {
                    Text(
                        text = senderName,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                    )
                }
                val container = when {
                    highlighted -> scheme.secondaryContainer
                    mine -> scheme.primaryContainer
                    else -> scheme.surfaceContainerHigh
                }
                val contentColor = when {
                    highlighted -> scheme.onSecondaryContainer
                    mine -> scheme.onPrimaryContainer
                    else -> scheme.onSurface
                }
                Box {
                    Surface(
                        shape = bubbleShape(position, mine),
                        color = container,
                        contentColor = contentColor,
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .combinedClickable(
                                enabled = onLongPress != null,
                                onClickLabel = if (onLongPress != null) "Message actions" else null,
                                role = Role.Button,
                                onLongClickLabel = if (onLongPress != null) "Open message actions" else null,
                                onLongClick = onLongPress?.let {
                                    {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        it()
                                    }
                                },
                                onClick = onTap,
                            )
                            .semantics {
                                contentDescription = bubbleDescription(senderName, position, spec, mine)
                                if (onLongPress != null) {
                                    customActions = buildList {
                                        add(
                                            CustomAccessibilityAction("React") {
                                                onLongPress()
                                                true
                                            },
                                        )
                                        add(CustomAccessibilityAction("Reply") { onReply(); true })
                                        add(CustomAccessibilityAction("Copy") { onCopy(); true })
                                        if (mine) add(CustomAccessibilityAction("Unsend") { onUnsend(); true })
                                    }
                                }
                            },
                    ) {
                        BubbleContent(
                            spec = spec,
                            mine = mine,
                            highlighted = highlighted,
                            onQuoteClick = onQuoteClick,
                        )
                    }
                    if (spec.reactions.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .align(if (mine) Alignment.BottomStart else Alignment.BottomEnd)
                                .offset(y = 10.dp)
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            spec.reactions.forEach { reaction ->
                                ReactionChip(
                                    reaction = reaction,
                                    onClick = { onReactionClick(reaction.emoji) },
                                )
                            }
                        }
                    }
                }
                if (spec.reactions.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                }
                if (selected) {
                    Spacer(Modifier.height(8.dp))
                    MessageActionMenu(
                        mine = mine,
                        onReply = onReply,
                        onCopy = onCopy,
                        onUnsend = onUnsend,
                        onReport = onReport,
                    )
                } else if (status != null) {
                    BubbleStatusRow(status = status, mine = mine, onRetry = onRetry, onDelete = onDelete)
                }
            }
            if (groupRoom && mine) {
                Spacer(Modifier.width(8.dp))
                if (showAvatar && senderProfile != null) {
                    Avatar(senderProfile.id, senderProfile.name, 28.dp, revision = senderProfile.revision)
                } else {
                    Spacer(Modifier.size(28.dp))
                }
            }
        }
    }
}

private fun bubbleDescription(
    senderName: String,
    position: GroupPosition,
    spec: BubbleSpec,
    mine: Boolean,
): String {
    if (spec.unsent) return "$senderName unsent a message"
    val parts = mutableListOf(senderName)
    spec.time?.let { parts.add(it) }
    if (!spec.blast) Unit
    val body = spec.text?.trim()?.takeIf { it.isNotEmpty() } ?: run {
        val kind = mediaKindFor(
            image = spec.image,
            gifId = spec.gifId,
            voiceDuration = spec.voiceDuration,
            videoDuration = spec.videoDuration,
            snap = spec.snap,
            expired = spec.expired,
            localPhoto = spec.photoSource != null,
        )
        if (kind != null) mediaTileLabel(kind, spec.voiceDuration, spec.videoDuration, spec.expired, spec.snap) else null
    }
    if (body != null) parts.add(body)
    spec.reactions.forEach { reaction ->
        parts.add("${reaction.count} ${reaction.emoji}")
    }
    return parts.joinToString(", ")
}

@Composable
private fun BubbleContent(
    spec: BubbleSpec,
    mine: Boolean,
    highlighted: Boolean,
    onQuoteClick: (Long) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val contentColor = when {
        highlighted -> scheme.onSecondaryContainer
        mine -> scheme.onPrimaryContainer
        else -> scheme.onSurface
    }
    Column(
        modifier = Modifier.padding(
            start = 14.dp,
            end = 14.dp,
            top = 10.dp,
            bottom = if (spec.reactions.isNotEmpty()) 26.dp else 10.dp,
        ),
    ) {
        if (spec.blast) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_campaign),
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.78f),
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Blast to friends",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.78f),
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        spec.reply?.let { quote ->
            ReplyQuoteBox(
                quote = quote,
                senderName = spec.replySenderName ?: "Message",
                contentColor = contentColor,
                onClick = { onQuoteClick(quote.seq) },
            )
            Spacer(Modifier.height(6.dp))
        }
        val mediaKind = mediaKindFor(
            image = spec.image,
            gifId = spec.gifId,
            voiceDuration = spec.voiceDuration,
            videoDuration = spec.videoDuration,
            snap = spec.snap,
            expired = spec.expired,
            localPhoto = spec.photoSource != null,
        )
        if (mediaKind != null) {
            MediaTile(
                kind = mediaKind,
                label = mediaTileLabel(mediaKind, spec.voiceDuration, spec.videoDuration, spec.expired, spec.snap),
                photoSource = spec.photoSource,
            )
            if (!spec.text.isNullOrBlank()) Spacer(Modifier.height(6.dp))
        }
        if (!spec.text.isNullOrBlank()) {
            Text(
                text = spec.text,
                style = MaterialTheme.typography.bodyLarge,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun ReplyQuoteBox(
    quote: MessageQuote,
    senderName: String,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(contentColor.copy(alpha = 0.12f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = senderName,
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = contentColor,
        )
        Text(
            text = quotePreview(quote),
            style = MaterialTheme.typography.bodyMedium,
            color = contentColor.copy(alpha = 0.86f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MediaTile(
    kind: MediaKind,
    label: String,
    photoSource: ChatPhotoSource?,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    var decoded by remember(photoSource) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(photoSource) { mutableStateOf(false) }
    LaunchedEffect(photoSource) {
        val source = photoSource ?: return@LaunchedEffect
        if (source is ChatPhotoSource.Url) return@LaunchedEffect
        val bitmap = when (source) {
            is ChatPhotoSource.Base64 -> decodeChatBase64(source.data, maxEdge = 1080)
            is ChatPhotoSource.Bytes -> decodeChatPhoto(source.bytes, maxEdge = 1080)
            is ChatPhotoSource.Url -> null
        }
        if (bitmap != null) decoded = bitmap.asImageBitmap() else failed = true
    }
    Box(
        modifier = Modifier
            .size(width = 220.dp, height = 160.dp)
            .clip(shape)
            .background(scheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val local = decoded
        when {
            photoSource == null || failed -> MediaFallback(kind = kind, label = label)
            photoSource is ChatPhotoSource.Url -> {
                var urlFailed by remember(photoSource.url) { mutableStateOf(false) }
                if (urlFailed) {
                    MediaFallback(kind = kind, label = label)
                } else {
                    AsyncImage(
                        model = photoSource.url,
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        onError = { urlFailed = true },
                    )
                }
            }
            local != null -> Image(
                bitmap = local,
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            else -> CenterLoading()
        }
    }
}

@Composable
private fun MediaFallback(kind: MediaKind, label: String) {
    val scheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(12.dp),
    ) {
        val icon = when (kind) {
            MediaKind.Photo -> R.drawable.ic_image
            MediaKind.Gif -> R.drawable.ic_gif_box
            MediaKind.Voice -> R.drawable.ic_graphic_eq
            MediaKind.Video -> R.drawable.ic_movie
        }
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Open on iPhone to view",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReactionChip(
    reaction: MessageReaction,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val background = if (reaction.mine) scheme.secondaryContainer else scheme.surfaceContainerHighest
    val content = if (reaction.mine) scheme.onSecondaryContainer else scheme.onSurface
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(background)
            .border(2.dp, scheme.surface, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = reaction.emoji,
            fontSize = 16.sp,
            color = content,
        )
        if (reaction.count > 1) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = reaction.count.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = content,
            )
        }
    }
}

@Composable
private fun ReactionPicker(onReact: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .height(56.dp)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("👍", "❤️", "😂", "😮", "😢", "🔥").forEach { emoji ->
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { onReact(emoji) }
                    .semantics { contentDescription = "React with $emoji" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = emoji,
                    fontSize = 22.sp,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}

@Composable
private fun MessageActionMenu(
    mine: Boolean,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onUnsend: () -> Unit,
    onReport: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val unsupportedColors = MenuDefaults.itemColors(
        textColor = scheme.onSurfaceVariant,
        leadingIconColor = scheme.onSurfaceVariant,
        trailingIconColor = scheme.onSurfaceVariant,
    )
    val errorColors = MenuDefaults.itemColors(
        textColor = scheme.error,
        leadingIconColor = scheme.error,
        trailingIconColor = scheme.error,
    )
    val count = if (mine) 4 else 3
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainerHighest,
        shadowElevation = 2.dp,
    ) {
        Column(modifier = Modifier.widthIn(min = 180.dp)) {
            var index = 0
            DropdownMenuItem(
                onClick = onReply,
                text = { Text("Reply") },
                shape = MenuDefaults.itemShape(index, count).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_reply), contentDescription = null) },
            )
            index++
            DropdownMenuItem(
                onClick = onCopy,
                text = { Text("Copy") },
                shape = MenuDefaults.itemShape(index, count).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null) },
            )
            index++
            if (mine) {
                DropdownMenuItem(
                    onClick = onUnsend,
                    text = { Text("Unsend") },
                    shape = MenuDefaults.itemShape(index, count).shape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
                    colors = errorColors,
                )
                index++
            }
            DropdownMenuItem(
                onClick = onReport,
                text = { Text("Report") },
                shape = MenuDefaults.itemShape(index, count).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_flag), contentDescription = null) },
                trailingContent = { UnsupportedIcon() },
                colors = unsupportedColors,
            )
        }
    }
}

@Composable
private fun BubbleStatusRow(
    status: BubbleStatus,
    mine: Boolean,
    onRetry: (() -> Unit)?,
    onDelete: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (status) {
                BubbleStatus.Sending -> Text(
                    text = "Sending",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
                BubbleStatus.Sent -> Text(
                    text = "Sent",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
                is BubbleStatus.Failed -> {
                    Icon(
                        painter = painterResource(R.drawable.ic_error),
                        contentDescription = null,
                        tint = scheme.error,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Not sent",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.error,
                    )
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { onRetry?.invoke() }) { Text("Retry") }
                    if (onDelete != null) {
                        TextButton(shapes = ButtonDefaults.shapes(), onClick = onDelete) { Text("Delete") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatComposer(
    input: String,
    attachMenuOpen: Boolean,
    replyTarget: Message?,
    me: UserProfile,
    friends: List<UserProfile>,
    room: Room,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onVoiceUnsupported: () -> Unit,
    onAttachMenuOpenChange: (Boolean) -> Unit,
    onPickPhoto: () -> Unit,
    onGifUnsupported: () -> Unit,
    onPlanEvent: () -> Unit,
    onClearReply: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val rotation by animateFloatAsState(
        targetValue = if (attachMenuOpen) 45f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "attachRotation",
    )
    val motion = MaterialTheme.motionScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surface)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        if (replyTarget != null) {
            val sender = resolveFullName(replyTarget.sender, me, friends, room)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainerHigh)
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Replying to $sender",
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = scheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = quotePreview(messageToQuote(replyTarget)),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = onClearReply) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Cancel reply",
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box {
                FilledIconButton(
                    onClick = { onAttachMenuOpenChange(!attachMenuOpen) },
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = scheme.primaryContainer,
                        contentColor = scheme.onPrimaryContainer,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = "Add attachment",
                        modifier = Modifier.rotate(rotation),
                    )
                }
                DropdownMenuPopup(
                    expanded = attachMenuOpen,
                    onDismissRequest = { onAttachMenuOpenChange(false) },
                    popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Above),
                ) {
                    ChatAttachMenuPanel(
                        onPhoto = onPickPhoto,
                        onGif = onGifUnsupported,
                        onPlanEvent = onPlanEvent,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            TextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                placeholder = {
                    Text(
                        text = "Message",
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    AnimatedContent(
                        targetState = input.isBlank(),
                        transitionSpec = {
                            (
                                scaleIn(initialScale = 0.8f, animationSpec = motion.fastSpatialSpec()) +
                                    fadeIn(animationSpec = motion.fastEffectsSpec())
                                ) togetherWith (
                                scaleOut(targetScale = 0.8f, animationSpec = motion.fastSpatialSpec()) +
                                    fadeOut(animationSpec = motion.fastEffectsSpec())
                                )
                        },
                        label = "sendVoiceSwap",
                    ) { empty ->
                        if (empty) {
                            IconButton(
                                shapes = IconButtonDefaults.shapes(),
                                onClick = onVoiceUnsupported,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_graphic_eq),
                                    contentDescription = "Voice message",
                                )
                            }
                        } else {
                            FilledIconButton(
                                onClick = onSend,
                                shapes = IconButtonDefaults.shapes(),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = scheme.primaryContainer,
                                    contentColor = scheme.onPrimaryContainer,
                                ),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_upward),
                                    contentDescription = "Send",
                                )
                            }
                        }
                    }
                },
                maxLines = 6,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = scheme.surfaceContainerHigh,
                    unfocusedContainerColor = scheme.surfaceContainerHigh,
                    disabledContainerColor = scheme.surfaceContainerHigh,
                    errorContainerColor = scheme.surfaceContainerHigh,
                    focusedTextColor = scheme.onSurface,
                    unfocusedTextColor = scheme.onSurface,
                    disabledTextColor = scheme.onSurface,
                    errorTextColor = scheme.onSurface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    errorIndicatorColor = Color.Transparent,
                    focusedPlaceholderColor = scheme.onSurfaceVariant,
                    unfocusedPlaceholderColor = scheme.onSurfaceVariant,
                    disabledPlaceholderColor = scheme.onSurfaceVariant,
                    errorPlaceholderColor = scheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
fun ChatAttachMenuPanel(
    onPhoto: () -> Unit,
    onGif: () -> Unit,
    onPlanEvent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val unsupportedColors = MenuDefaults.itemColors(
        textColor = scheme.onSurfaceVariant,
        leadingIconColor = scheme.onSurfaceVariant,
        trailingIconColor = scheme.onSurfaceVariant,
    )
    Box(modifier = modifier.widthIn(min = 200.dp, max = 260.dp)) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            DropdownMenuItem(
                onClick = onPhoto,
                text = { Text("Photo") },
                shape = MenuDefaults.itemShape(0, 3).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_image), contentDescription = null) },
            )
            DropdownMenuItem(
                onClick = onGif,
                text = { Text("GIF") },
                shape = MenuDefaults.itemShape(1, 3).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_gif_box), contentDescription = null) },
                trailingContent = { UnsupportedIcon() },
                colors = unsupportedColors,
            )
            DropdownMenuItem(
                onClick = onPlanEvent,
                text = { Text("Plan an event") },
                shape = MenuDefaults.itemShape(2, 3).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_calendar_add_on), contentDescription = null) },
            )
        }
    }
}
