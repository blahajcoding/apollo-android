package dev.blahaj.apollo.ui.chat

import dev.blahaj.apollo.ui.theme.pageBackground
import androidx.compose.ui.unit.coerceAtMost
import dev.blahaj.apollo.ui.nav.LocalPaneBack
import dev.blahaj.apollo.ui.nav.PaneBack
import dev.blahaj.apollo.ui.theme.reducedMotion

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize

import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.CompositionLocalProvider
import android.provider.Settings
import android.net.Uri
import android.content.Intent
import android.Manifest
import dev.blahaj.apollo.ui.stories.StoryViewerSource
import dev.blahaj.apollo.ui.nav.PageBackHandler
import dev.blahaj.apollo.ui.components.SearchField
import dev.blahaj.apollo.ui.components.RoomAvatar
import dev.blahaj.apollo.data.groupSize
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.layout.statusBarsPadding
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import dev.blahaj.apollo.data.lastMessage
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.NOTO_EMOJI_GIFS
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.client.giphyMediaUrl
import dev.blahaj.apollo.client.notoGifUrl
import dev.blahaj.apollo.data.SettingsStore
import dev.blahaj.apollo.ui.components.ReportSheet
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.GroupPosition
import dev.blahaj.apollo.data.PendingMessage
import dev.blahaj.apollo.data.PendingStatus
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.data.roomTitle
import dev.blahaj.apollo.data.sendsReceipts
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.m3PressScale
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.UnsupportedIcon
import dev.blahaj.apollo.ui.home.rememberNow
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.video.LocalVideoTools
import dev.blahaj.apollo.ui.nav.Route
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    val search: ChatSearchUi? = null,
    /** The invitation whose answer is on its way. */
    val answeringSeq: Long? = null,
    /** My message that is being changed in the composer. */
    val editingSeq: Long? = null,
    val savingEdit: Boolean = false,
)

enum class ChatMenuAction { ViewProfile, GroupDetails, Search, NewEvent, Mute, Report, Block, LeaveGroup, ClearChat }

private const val SEARCH_PAGES = 5
private const val TYPING_REPEAT_MS = 4_000L
private const val TYPING_IDLE_MS = 5_000L

/** Plays the video of a message. */
private val LocalOpenVideo = staticCompositionLocalOf<(Long) -> Unit> { {} }
internal val LocalOpenPhoto = staticCompositionLocalOf<(Long?, ChatPhotoSource) -> Unit> { { _, _ -> } }
internal val LocalOpeningSnapSeq = staticCompositionLocalOf<Long?> { null }
internal val LocalOpenSnap = staticCompositionLocalOf<(Long) -> Unit> { {} }
internal val LocalOpenedSnapSeqs = staticCompositionLocalOf<Set<Long>> { emptySet() }

sealed interface ChatPhotoSource {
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
    var viewingPhoto by remember(roomId) { mutableStateOf<Pair<Long?, ChatPhotoSource>?>(null) }
    // Also keyed by the session, so nothing carries over to another account.
    val viewOnce = viewModel(key = "view-once-$roomId-${System.identityHashCode(repo)}") { ViewOncePhotos(repo) }
    /** What is being done with the open photo, while it takes. */
    var photoTask by remember(roomId) { mutableStateOf<String?>(null) }
    var showGifPicker by remember(roomId) { mutableStateOf(false) }
    var pickingReactionSeq by remember(roomId) { mutableStateOf<Long?>(null) }
    var receiptsSeq by rememberSaveable(roomId) { mutableStateOf<Long?>(null) }
    var reportingSeq by remember(roomId) { mutableStateOf<Long?>(null) }
    var sendingReport by remember(roomId) { mutableStateOf(false) }
    val settingsStore = remember(context) { (context.applicationContext as? dev.blahaj.apollo.ApolloApp)?.graph?.settings }
    val giphyApiKey by (settingsStore?.giphyApiKey?.collectAsStateWithLifecycle() ?: remember { mutableStateOf("") })
    var highlightSeq by remember { mutableStateOf<Long?>(null) }
    var showNewMessages by remember { mutableStateOf(false) }
    var handledSeq by rememberSaveable(roomId) { mutableStateOf<Long?>(null) }
    var checked by remember(roomId) { mutableStateOf(false) }
    var loadingEarlier by remember(roomId) { mutableStateOf(false) }
    var historyError by remember(roomId) { mutableStateOf<String?>(null) }
    val media = remember(roomId) { mutableStateListOf<MediaDraft>() }
    var readingMedia by remember(roomId) { mutableStateOf(false) }
    var mediaReader by remember(roomId) { mutableStateOf<Job?>(null) }
    val reactionOverrides = remember(roomId) { mutableStateMapOf<Long, List<MessageReaction>>() }
    var atEnd by remember(roomId) { mutableStateOf(true) }
    var seenSeq by remember(roomId) { mutableStateOf<Long?>(null) }
    var seenPending by remember(roomId) { mutableStateOf<String?>(null) }
    var searchQuery by rememberSaveable(roomId) { mutableStateOf<String?>(null) }
    var searchPosition by rememberSaveable(roomId) { mutableStateOf(0) }
    var searchLoading by remember(roomId) { mutableStateOf(false) }
    var askLeave by remember(roomId) { mutableStateOf(false) }
    var leaving by remember(roomId) { mutableStateOf(false) }
    var answeringSeq by remember(roomId) { mutableStateOf<Long?>(null) }
    var openingCard by remember(roomId) { mutableStateOf(false) }
    var editingSeq by rememberSaveable(roomId) { mutableStateOf<Long?>(null) }
    var editClientId by rememberSaveable(roomId) { mutableStateOf("") }
    var editSentText by rememberSaveable(roomId) { mutableStateOf<String?>(null) }
    var inputBeforeEdit by rememberSaveable(roomId) { mutableStateOf("") }
    var savingEdit by remember(roomId) { mutableStateOf(false) }
    var muting by remember(roomId) { mutableStateOf(false) }
    var askClear by remember(roomId) { mutableStateOf(false) }
    var pickingMember by remember(roomId) { mutableStateOf(false) }
    var blocking by remember(roomId) { mutableStateOf<GroupMember?>(null) }

    val videoTools = LocalVideoTools.current
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_CHAT_MEDIA)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        readingMedia = true
        mediaReader = scope.launch {
            var unread = 0
            try {
                // One at a time, in the order they were picked; full photos are large.
                for (uri in uris.take(MAX_CHAT_MEDIA - media.size)) {
                    val item = readMedia(context, videoTools, uri)
                    if (item != null) media.add(item) else unread++
                }
            } finally {
                readingMedia = false
            }
            if (unread > 0) snackbar.show(if (unread == 1) "Couldn't open one of them." else "Couldn't open $unread of them.")
        }
    }
    fun pickMedia() = photoPicker.launch(
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo, isOrderedSelection = true),
    )

    LaunchedEffect(roomId) {
        ActiveChatRoom.activate(repo, roomId)
        repo.refresh()
        checked = true
    }
    DisposableEffect(roomId) {
        onDispose { ActiveChatRoom.release(repo, roomId) }
    }
    val room = state?.rooms?.firstOrNull { it.id == roomId }
    // Being in the chat reads it, also when I marked it as unread myself. Not repeated if the server keeps saying unread.
    val newest = room?.let(::lastMessage)?.seq
    LaunchedEffect(roomId, newest, room?.unread, room?.reminder) {
        if (newest != null && (room.unread || room.reminder != null)) repo.setChatUnread(roomId, false)
    }
    LaunchedEffect(roomId) {
        var shownAt = 0L
        fun stop() {
            if (shownAt != 0L) repo.setTyping(roomId, false)
            shownAt = 0L
        }
        try {
            snapshotFlow { input.takeIf { editingSeq == null }.orEmpty() }.drop(1).collectLatest { text ->
                if (text.isBlank()) return@collectLatest stop()
                val time = System.currentTimeMillis()
                if (time - shownAt >= TYPING_REPEAT_MS) {
                    shownAt = time
                    repo.setTyping(roomId, true)
                }
                delay(TYPING_IDLE_MS)
                stop()
            }
        } finally {
            stop()
        }
    }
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
    // The list keeps its place when something arrives below, so being at the end has to be remembered from the last scroll.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) atEnd = listState.firstVisibleItemIndex == 0
        }
    }
    val newestSeq = messages.lastOrNull()?.seq
    val newestPending = pending.lastOrNull()?.clientId
    LaunchedEffect(newestSeq, newestPending, room?.id) {
        val sending = newestPending != null && newestPending != seenPending
        val delivered = seenPending != null && newestPending != seenPending
        val arrived = seenSeq != null && newestSeq != null && newestSeq > seenSeq!!
        seenSeq = newestSeq
        seenPending = newestPending
        if (sending || (arrived && (atEnd || delivered))) listState.animateScrollToItem(0) else if (arrived) showNewMessages = true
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

    val searchMatches = remember(messages, searchQuery) { searchMessages(messages, searchQuery.orEmpty()) }

    fun searchOlder() {
        if (searchPosition < searchMatches.lastIndex) {
            searchPosition++
            return
        }
        if (searchLoading) return
        searchLoading = true
        scope.launch {
            val query = searchQuery.orEmpty()
            val known = searchMatches.size
            for (page in 1..SEARCH_PAGES) {
                val before = repo.state.value?.rooms?.firstOrNull { it.id == roomId } ?: break
                val oldest = before.messages.minOfOrNull { it.seq }
                if (before.hasEarlier != true || oldest == null || searchQuery != query) break
                val failure = repo.getRoomHistory(roomId, before = oldest).exceptionOrNull()
                if (failure != null) {
                    snackbar.show(failure.userMessage())
                    break
                }
                val after = repo.state.value?.rooms?.firstOrNull { it.id == roomId }?.messages.orEmpty()
                if (searchMessages(after, query).size > known) {
                    if (known > 0 && searchQuery == query) searchPosition = known
                    break
                }
            }
            searchLoading = false
        }
    }

    fun openCard(message: Message) {
        val card = message.storyCard ?: return
        if (openingCard) return
        if (card.isGone) {
            snackbar.show("This story is no longer available.")
            return
        }
        openingCard = true
        scope.launch {
            // A reply is about the other person's story; everything else is sent by whoever posted it.
            val owner = if (card.isReply) listOf(me?.id, otherId).firstOrNull { it != null && it != message.sender } else message.sender
            val story = findCardStory(repo, card, owner ?: message.sender, message.seq)
            openingCard = false
            if (story == null) {
                snackbar.show("Couldn't open this story. It may have ended.")
            } else {
                val source = "card-${story.id}"
                StoryViewerSource.put(source, listOf(story))
                navigator.go(Route.StoryViewer(authorId = story.author, storyId = story.id, source = source))
            }
        }
    }

    fun answerInvitation(message: Message, show: Boolean) {
        val storyId = message.storyCard?.id ?: return
        if (answeringSeq != null) return
        answeringSeq = message.seq
        scope.launch {
            repo.showStoryOnProfile(storyId, show).fold(
                onSuccess = {
                    val done = if (show) "The story is on your profile" else "Removed from your profile"
                    snackbar.show(if (repo.isDemo) "$done (demo)" else done)
                },
                onFailure = { snackbar.show(it.userMessage()) },
            )
            answeringSeq = null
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

    fun stopEditing() {
        editingSeq = null
        input = inputBeforeEdit
        inputBeforeEdit = ""
    }

    fun startEditing(message: Message) {
        if (editingSeq == null) inputBeforeEdit = input
        editingSeq = message.seq
        editSentText = null
        input = message.text.orEmpty()
        selectedSeq = null
        replyToSeq = null
    }

    fun saveEdit(messageSeq: Long, text: String) {
        if (savingEdit) return
        if (messages.firstOrNull { it.seq == messageSeq }?.text == text) return stopEditing()
        // Only the same words again are a retry: under the old id the server could keep the first attempt's text.
        if (text != editSentText) editClientId = UUID.randomUUID().toString()
        editSentText = text
        savingEdit = true
        scope.launch {
            repo.editMessage(messageSeq, text, editClientId).fold(
                onSuccess = { stopEditing() },
                // The text stays in the field, so nothing typed is lost.
                onFailure = { snackbar.show(it.userMessage()) },
            )
            savingEdit = false
        }
    }

    fun sendFailed(clientId: String, error: Throwable) {
        val waiting = repo.pendingMessages.value[roomId]?.any { it.clientId == clientId } == true
        if (waiting) {
            snackbar.show(error.userMessage(), action = "Retry", onAction = { retryPendingMessage(clientId) })
        } else {
            snackbar.show(error.userMessage())
        }
    }

    fun sendText() {
        val body = input.trim()
        if (body.isEmpty()) return
        editingSeq?.let { return saveEdit(it, body) }
        val reply = replyToSeq?.let { targetSeq ->
            messages.firstOrNull { it.seq == targetSeq }?.let(::messageToQuote)
        }
        val clientId = UUID.randomUUID().toString()
        input = ""
        replyToSeq = null
        selectedSeq = null
        val knownProfiles = buildList {
            room?.members?.mapNotNull { it.profile }?.let(::addAll)
            state?.friends?.let(::addAll)
        }.distinctBy { it.id }
        val mentioned = Regex("@([A-Za-z0-9_.]{3,24})")
            .findAll(body)
            .map { it.groupValues[1].lowercase() }
            .distinct()
            .mapNotNull { handle ->
                knownProfiles.firstOrNull { it.username?.equals(handle, ignoreCase = true) == true }
                    ?.let { p -> UserMention(id = p.id, username = p.username ?: handle) }
            }
            .toList()
        scope.launch {
            repo.sendMessage(
                roomId = roomId,
                text = body,
                reply = reply,
                mentions = mentioned.takeIf { it.isNotEmpty() },
                clientId = clientId,
            ).onFailure { sendFailed(clientId, it) }
        }
    }

    fun sendMedia(caption: String, viewOnce: Boolean) {
        val items = outgoingMedia(context, videoTools, media.toList(), caption, viewOnce)
        media.clear()
        scope.launch {
            repo.sendInOrder(roomId, items).onFailure { error ->
                val waiting = repo.pendingMessages.value[roomId].orEmpty().mapTo(HashSet()) { it.clientId }
                sendFailed(items.firstOrNull { it.clientId in waiting }?.clientId ?: items.first().clientId, error)
            }
        }
    }

    val tools = LocalVoiceTools.current
    val playback = remember(roomId, tools) {
        VoicePlayback(scope, newPlayer = { tools.player(context) }, load = repo::getVoice, onProblem = { snackbar.show(it) })
    }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            snackbar.show("Hold to record, let go to send")
        } else {
            snackbar.show("Apollo needs the microphone for voice messages.", action = "Settings", onAction = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            })
        }
    }
    val voice = remember(roomId, tools) {
        VoiceInput(
            recording = VoiceRecording(
                scope = scope,
                newRecorder = { tools.recorder(context) },
                onStart = playback::pause,
                onProblem = { snackbar.show(it) },
                onSend = { clip ->
                    val clientId = UUID.randomUUID().toString()
                    repo.sendVoice(roomId, clip.audio, clip.seconds, clientId).onFailure { sendFailed(clientId, it) }
                },
            ),
            allowed = { tools.mayRecord(context) },
            ask = { microphone.launch(Manifest.permission.RECORD_AUDIO) },
        )
    }
    DisposableEffect(playback, voice) {
        onDispose {
            voice.recording.cancel()
            playback.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        voice.recording.interrupt()
        playback.pause()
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
        if (!checked || leaving) {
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

    val search = searchQuery?.let { query ->
        ChatSearchUi(
            query = query,
            matches = searchMatches,
            position = searchPosition.coerceIn(0, maxOf(0, searchMatches.lastIndex)),
            loading = searchLoading,
            canLookBack = hasEarlier,
        )
    }
    val ui = ChatUiState(
        input = input,
        attachMenuOpen = attachMenuOpen,
        selectedSeq = selectedSeq,
        replyToSeq = replyToSeq,
        unsendConfirmSeq = unsendConfirmSeq,
        highlightSeq = search?.current ?: highlightSeq,
        showNewMessages = showNewMessages,
        search = search,
        answeringSeq = answeringSeq,
        editingSeq = editingSeq,
        savingEdit = savingEdit,
    )
    PageBackHandler(enabled = editingSeq != null) { stopEditing() }
    PageBackHandler(enabled = search != null) { searchQuery = null }
    PageBackHandler(enabled = selectedSeq != null) { selectedSeq = null }
    PageBackHandler(enabled = voice.recording.phase != RecordingPhase.Idle) { voice.recording.cancel() }

    val unread = remember(messages, currentMe.id) {
        messages.filter { it.needsRead == true && it.sender != currentMe.id }.mapTo(HashSet()) { it.seq }
    }
    ReadReceipts(repo, roomId, listState, unread, enabled = sendsReceipts(state))

    val openPhoto: (Long?, ChatPhotoSource) -> Unit = { photoSeq, source ->
        viewingPhoto = photoSeq to source
    }
    LaunchedEffect(viewOnce.problem) {
        viewOnce.problem?.let {
            snackbar.show(it)
            viewOnce.problemShown()
        }
    }

    val openVideo: (Long) -> Unit = { videoSeq ->
        playback.pause()
        if (repo.messageVideoUrl(videoSeq) != null) navigator.go(Route.ChatVideo(videoSeq)) else snackbar.show("Demo videos can't be played")
    }
    CompositionLocalProvider(
        LocalVoicePlayback provides playback,
        LocalOpenVideo provides openVideo,
        LocalOpenPhoto provides openPhoto,
        LocalOpenSnap provides viewOnce::open,
        LocalOpenedSnapSeqs provides viewOnce.opened.toSet(),
        LocalOpeningSnapSeq provides viewOnce.opening,
    ) {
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
            voice = voice,
            onAttachMenuOpenChange = { attachMenuOpen = it },
            onPickPhoto = {
                attachMenuOpen = false
                pickMedia()
            },
            onGifUnsupported = {
                attachMenuOpen = false
                showGifPicker = true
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
                    ChatMenuAction.GroupDetails -> navigator.go(Route.GroupDetails(roomId))
                    ChatMenuAction.Search -> {
                        searchPosition = 0
                        searchQuery = ""
                    }
                    ChatMenuAction.LeaveGroup -> askLeave = true
                    ChatMenuAction.ClearChat -> if (messages.isEmpty()) snackbar.show("There are no messages to clear") else askClear = true
                    ChatMenuAction.NewEvent -> navigator.go(Route.NewEvent(invitee = otherId))
                    ChatMenuAction.Mute -> muting = true
                    ChatMenuAction.Report -> {
                        val latestOther = messages.lastOrNull { it.sender != currentMe.id && it.seq > 0L }
                        if (state?.canReportMessages == false) {
                            snackbar.show("Message reporting isn't available right now.")
                        } else if (latestOther != null) {
                            reportingSeq = latestOther.seq
                        } else {
                            snackbar.show("Long-press a message to report it.")
                        }
                    }
                    ChatMenuAction.Block -> if (room.group != null) {
                        pickingMember = true
                    } else {
                        blocking = otherId?.let { GroupMember(it, otherProfile?.name ?: "this person", "", otherProfile) }
                    }
                }
            },
            onLongPressMessage = { message -> selectedSeq = message.seq },
            onDismissSelection = { selectedSeq = null },
            onReact = { messageSeq, emoji -> react(messageSeq, emoji) },
            onMoreReactions = { messageSeq ->
                selectedSeq = null
                pickingReactionSeq = messageSeq
            },
            onShowReceipts = { message -> receiptsSeq = message.seq },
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
                val target = selectedSeq
                selectedSeq = null
                if (state?.canReportMessages == false) {
                    snackbar.show("Message reporting isn't available right now.")
                } else if (target != null) {
                    reportingSeq = target
                }
            },
            onRetryPending = { clientId -> retryPendingMessage(clientId) },
            onDeletePending = { clientId -> repo.discardPending(roomId, clientId) },
            onQuoteClick = { messageSeq -> highlightSeq = messageSeq },
            onClearReply = { if (editingSeq != null) stopEditing() else replyToSeq = null },
            onEdit = ::startEditing,
            onLoadEarlier = { loadEarlier() },
            onShowNewMessages = {
                showNewMessages = false
                scope.launch { listState.animateScrollToItem(0) }
            },
            onRetry = { scope.launch { repo.refresh() } },
            onOpenGroup = { navigator.go(Route.GroupDetails(roomId)) },
            onOpenCard = ::openCard,
            onAnswerInvitation = ::answerInvitation,
            onSearch = {
                searchPosition = 0
                searchQuery = it
            },
            onSearchOlder = ::searchOlder,
            onSearchNewer = { if (searchPosition > 0) searchPosition-- },
            onSearchClose = { searchQuery = null },
        )
    }

    if (askLeave) {
        LeaveGroupDialog(
            room = room,
            title = roomTitle(room, currentMe, state?.friends.orEmpty()),
            onLeaving = { leaving = it },
            onDismiss = { askLeave = false },
        )
    }
    val receiptsOf = receiptsSeq?.let { shown -> messages.firstOrNull { it.seq == shown } }
    if (receiptsOf != null) {
        ReceiptDetailsSheet(receiptsOf, room, currentMe, state?.friends.orEmpty(), onDismiss = { receiptsSeq = null })
    }
    val activePhoto = viewingPhoto
    if (activePhoto != null) {
        val (photoSeq, photoSource) = activePhoto
        suspend fun resolveBytes(): ByteArray? = when (photoSource) {
            is ChatPhotoSource.Bytes -> photoSource.bytes
            is ChatPhotoSource.Base64 -> runCatching {
                Base64.getDecoder().decode(photoSource.data.substringAfter("base64,", photoSource.data))
            }.getOrNull()
            is ChatPhotoSource.Url -> photoSeq?.let { repo.getMessagePhoto(it).getOrNull()?.data }
        }
        ChatPhotoViewerDialog(
            photoSource = photoSource,
            viewOnce = false,
            busy = photoTask,
            onClose = { viewingPhoto = null },
            onDownload = {
                photoTask = "Saving photo…"
                scope.launch {
                    val bytes = resolveBytes()
                    if (bytes == null) {
                        photoTask = null
                        snackbar.show("Couldn't download photo.")
                    } else {
                        saveChatPhotoToGallery(context, bytes)
                            .onSuccess { snackbar.show("Saved to Pictures/Apollo") }
                            .onFailure { snackbar.show(it.userMessage()) }
                        photoTask = null
                    }
                }
            },
            onShare = {
                photoTask = "Getting the photo ready…"
                scope.launch {
                    val bytes = resolveBytes()
                    if (bytes == null) {
                        photoTask = null
                        snackbar.show("Couldn't share photo.")
                    } else {
                        shareChatPhoto(context, bytes, photoSeq)
                            .onFailure { snackbar.show(it.userMessage()) }
                        photoTask = null
                    }
                }
            },
        )
    }

    val activeSnap = viewOnce.photo
    if (activeSnap != null) {
        ChatPhotoViewerDialog(
            photoSource = ChatPhotoSource.Bytes(activeSnap),
            viewOnce = true,
            onClose = viewOnce::close,
            onDownload = null,
            onShare = null,
        )
    }

    if (showGifPicker) {
        GifPickerSheet(
            repo = repo,
            giphyApiKey = giphyApiKey,
            onSaveGiphyKey = { key -> scope.launch { settingsStore?.setGiphyApiKey(key) } },
            onPickGif = { gif ->
                showGifPicker = false
                val reply = replyToSeq?.let { targetSeq ->
                    messages.firstOrNull { it.seq == targetSeq }?.let(::messageToQuote)
                }
                val clientId = UUID.randomUUID().toString()
                replyToSeq = null
                scope.launch {
                    repo.sendMessage(roomId, gifId = gif.id, reply = reply, clientId = clientId)
                        .onFailure { sendFailed(clientId, it) }
                }
            },
            onDismiss = { showGifPicker = false },
        )
    }

    pickingReactionSeq?.let { messageSeq ->
        EmojiPickerSheet(
            onPick = { emoji ->
                pickingReactionSeq = null
                react(messageSeq, emoji)
            },
            onDismiss = { pickingReactionSeq = null },
        )
    }

    val reportSeq = reportingSeq
    if (reportSeq != null) {
        ReportSheet(
            title = "Report message",
            submitting = sendingReport,
            onSubmit = { reason ->
                sendingReport = true
                scope.launch {
                    repo.reportMessage(reportSeq, reason)
                        .onSuccess {
                            sendingReport = false
                            reportingSeq = null
                            snackbar.show("Report sent")
                        }
                        .onFailure { err ->
                            sendingReport = false
                            snackbar.show(err.userMessage())
                        }
                }
            },
            onDismiss = { if (!sendingReport) reportingSeq = null },
        )
    }

    if (muting) NotificationsSheet(room, currentMe, state?.friends.orEmpty(), now, onDismiss = { muting = false })
    if (askClear) ClearChatDialog(room, roomTitle(room, currentMe, state?.friends.orEmpty()), onDismiss = { askClear = false })
    if (pickingMember) {
        BlockMemberSheet(room, currentMe, state?.friends.orEmpty(), onDismiss = { pickingMember = false }) {
            pickingMember = false
            blocking = it
        }
    }
    blocking?.let { person ->
        val direct = room.group == null
        BlockDialog(
            userId = person.id,
            name = person.name,
            onDismiss = { blocking = null },
            onBusy = { if (direct) leaving = it },
            onBlocked = { if (direct) navigator.backToTabs() },
        )
    }
    if (media.isNotEmpty() || readingMedia) {
        MediaPreviewSheet(
            media = media,
            loading = readingMedia,
            onRemove = { media.remove(it) },
            onAdd = { pickMedia() },
            onDismiss = {
                mediaReader?.cancel()
                media.clear()
            },
            onSend = ::sendMedia,
        )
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
    voice: VoiceInput? = null,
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
    onMoreReactions: (Long) -> Unit = {},
    onShowReceipts: (Message) -> Unit = {},
    onReply: (Message) -> Unit = {},
    onCopy: (Message) -> Unit = {},
    onUnsendRequest: (Message) -> Unit = {},
    onEdit: (Message) -> Unit = {},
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
    onOpenGroup: () -> Unit = {},
    onOpenCard: (Message) -> Unit = {},
    onAnswerInvitation: (Message, Boolean) -> Unit = { _, _ -> },
    onSearch: (String) -> Unit = {},
    onSearchOlder: () -> Unit = {},
    onSearchNewer: () -> Unit = {},
    onSearchClose: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val repo = LocalRepo.current
    val repoState = repo.state.collectAsStateWithLifecycle().value
    val stories = repoState?.stories.orEmpty()
    val notes = repoState?.notes.orEmpty()
    val isGroup = room.group != null || room.members.count { it.id != me.id } > 1
    val otherRef = room.members.firstOrNull { it.id != me.id }
    val otherProfile = otherRef?.let { ref ->
        ref.profile ?: friends.firstOrNull { it.id == ref.id }
    }
    val title = roomTitle(room, me, friends)
    val subtitle = when {
        room.typing.isNotEmpty() -> "typing..."
        isGroup -> peopleCount(groupSize(room, me.id))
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
        modifier = Modifier.fillMaxSize().pageBackground(),
        containerColor = Color.Transparent,
        contentColor = scheme.onSurface,
        topBar = {
            if (ui.search != null) {
                ChatSearchBar(ui.search, onSearch, onSearchOlder, onSearchNewer, onSearchClose)
                return@Scaffold
            }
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
                onOpenGroup = onOpenGroup,
                onMoreMenuAction = onMoreMenuAction,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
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
                                    is ChatItem.MessageItem -> messageKey(item.message.seq)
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
                                    val card = message.storyCard?.let { card ->
                                        val story = stories.firstOrNull { it.id.equals(card.id, ignoreCase = true) }
                                        StoryCardUi(
                                            card = card,
                                            text = storyCardText(card, item.mine, toGroup = isGroup),
                                            model = if (story != null) repo.storyModel(story) else card.id?.let(repo::storyCardModel),
                                            previewText = story?.let { it.text ?: it.poll?.question },
                                            offer = invitationOffer(card, item.mine, now),
                                            answering = ui.answeringSeq == message.seq,
                                        )
                                    }
                                    ChatMessageRow(
                                        spec = bubbleSpecFor(message, reactions, photoUrl = repo.messagePhotoUrl(message.seq)).copy(
                                            card = card,
                                            noteReply = message.noteReply?.let { noteReplyUi(it, notes, mine = item.mine) },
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
                                        status = if (item.mine && revIndex == 0) {
                                            val receipts = receiptSummary(message, room.members.map { it.id }, me.id)
                                            BubbleStatus.Sent(
                                                label = receipts.label(isGroup),
                                                readers = if (isGroup) receipts.read.mapNotNull { resolveProfile(it, me, friends, room) } else emptyList(),
                                                readBy = if (isGroup) receipts.read.size else 0,
                                                onShowDetails = if (isGroup) ({ onShowReceipts(message) }) else null,
                                            )
                                        } else {
                                            null
                                        },
                                        gapBefore = gapBefore,
                                        onLongPress = { onLongPressMessage(message) },
                                        onTap = {
                                            when {
                                                ui.selectedSeq != null -> onDismissSelection()
                                                card != null -> onOpenCard(message)
                                                item.mine && isGroup -> onShowReceipts(message)
                                            }
                                        },
                                        onAnswerInvitation = { show -> onAnswerInvitation(message, show) },
                                        onQuoteClick = onQuoteClick,
                                        onReactionClick = { emoji -> onReact(message.seq, emoji) },
                                        onReact = { emoji -> onReact(message.seq, emoji) },
                                        onMoreReactions = { onMoreReactions(message.seq) },
                                        onReply = { onReply(message) },
                                        onCopy = if (message.text.isNullOrBlank()) null else ({ onCopy(message) }),
                                        onUnsend = { onUnsendRequest(message) },
                                        onEdit = if (item.mine && canEdit(message)) ({ onEdit(message) }) else null,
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
                                            noteReply = pendingItem.textNoteReply?.let { noteReplyUi(it, notes, mine = true) },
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
            if (ui.search != null) {
                Spacer(Modifier.navigationBarsPadding())
            } else if (!room.canSend) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when {
                            room.pastGroup == true -> "You're no longer in this group."
                            isGroup -> "You can't message this group right now."
                            else -> "You can't message this person right now."
                        },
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
                    editTarget = ui.editingSeq?.let { editing -> messages.firstOrNull { it.seq == editing } },
                    savingEdit = ui.savingEdit,
                    me = me,
                    friends = friends,
                    room = room,
                    onInputChange = onInputChange,
                    onSend = onSend,
                    voice = voice,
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

/** Wider than any phone needs, so lines stay readable on a tablet. */
private val MAX_BUBBLE_WIDTH = 480.dp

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
    onOpenGroup: () -> Unit,
    onMoreMenuAction: (ChatMenuAction) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var moreOpen by remember { mutableStateOf(false) }
    TopAppBar(
        navigationIcon = {
            val pane = LocalPaneBack.current
            if (pane != PaneBack.Hidden) {
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) {
                    Icon(
                        painter = painterResource(if (pane == PaneBack.Close) R.drawable.ic_close else R.drawable.ic_arrow_back),
                        contentDescription = if (pane == PaneBack.Close) "Close" else "Back",
                    )
                }
            }
        },
        title = {
            Row(
                modifier = Modifier
                    .clickable(
                        enabled = isGroup || otherProfile != null,
                        onClickLabel = if (isGroup) "Group details" else "View profile",
                        role = Role.Button,
                        onClick = { if (isGroup) onOpenGroup() else otherProfile?.let { onOpenProfile(it.id) } },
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
                    RoomAvatar(room = room, me = eyeMe, friends = friendList, size = 40.dp)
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
                        isGroup = isGroup,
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

private data class ChatMenuItem(val action: ChatMenuAction, val label: String, val icon: Int, val unsupported: Boolean = false, val destructive: Boolean = false)

private val DirectChatMenu = listOf(
    listOf(
        ChatMenuItem(ChatMenuAction.ViewProfile, "View profile", R.drawable.ic_person),
        ChatMenuItem(ChatMenuAction.Search, "Search messages", R.drawable.ic_search),
        ChatMenuItem(ChatMenuAction.NewEvent, "New event", R.drawable.ic_calendar_add_on),
    ),
    listOf(
        ChatMenuItem(ChatMenuAction.Mute, "Notifications", R.drawable.ic_notifications),
        ChatMenuItem(ChatMenuAction.Report, "Report", R.drawable.ic_flag),
    ),
    listOf(
        ChatMenuItem(ChatMenuAction.ClearChat, "Clear chat", R.drawable.ic_delete, destructive = true),
        ChatMenuItem(ChatMenuAction.Block, "Block", R.drawable.ic_block, destructive = true),
    ),
)

private val GroupChatMenu = listOf(
    listOf(
        ChatMenuItem(ChatMenuAction.Search, "Search messages", R.drawable.ic_search),
        ChatMenuItem(ChatMenuAction.Mute, "Notifications", R.drawable.ic_notifications),
        ChatMenuItem(ChatMenuAction.GroupDetails, "Group details", R.drawable.ic_group),
    ),
    listOf(
        ChatMenuItem(ChatMenuAction.Block, "Block member", R.drawable.ic_block, destructive = true),
        ChatMenuItem(ChatMenuAction.LeaveGroup, "Leave group", R.drawable.ic_logout, destructive = true),
        ChatMenuItem(ChatMenuAction.ClearChat, "Clear chat", R.drawable.ic_delete, destructive = true),
    ),
)

@Composable
private fun ChatOverflowMenu(isGroup: Boolean, onAction: (ChatMenuAction) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val groups = if (isGroup) GroupChatMenu else DirectChatMenu
    Column(verticalArrangement = Arrangement.spacedBy(MenuDefaults.GroupSpacing)) {
        groups.forEachIndexed { groupIndex, items ->
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupIndex, groups.size)) {
                items.forEachIndexed { index, item ->
                    val color = when {
                        item.destructive -> scheme.error
                        item.unsupported -> scheme.onSurfaceVariant
                        else -> scheme.onSurface
                    }
                    DropdownMenuItem(
                        onClick = { onAction(item.action) },
                        text = { Text(item.label) },
                        shape = MenuDefaults.itemShape(index, items.size).shape,
                        leadingIcon = { Icon(painterResource(item.icon), contentDescription = null) },
                        trailingContent = if (item.unsupported) ({ UnsupportedIcon() }) else null,
                        colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color, trailingIconColor = color),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatSearchBar(
    search: ChatSearchUi,
    onSearch: (String) -> Unit,
    onOlder: () -> Unit,
    onNewer: () -> Unit,
    onClose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(modifier = Modifier.background(scheme.surface).statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SearchField(
                value = search.query,
                onValueChange = onSearch,
                placeholder = "Search messages",
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            TextButton(onClick = onClose, shapes = ButtonDefaults.shapes()) { Text("Done") }
        }
        Row(modifier = Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = search.status,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            IconButton(onClick = onOlder, enabled = search.canGoOlder, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(R.drawable.ic_keyboard_arrow_up), contentDescription = "Older match")
            }
            IconButton(onClick = onNewer, enabled = search.canGoNewer, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(R.drawable.ic_keyboard_arrow_down), contentDescription = "Newer match")
            }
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
            RoomAvatar(room = room, me = me, friends = friends, size = 96.dp)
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
    val opened: Boolean = false,
    val blast: Boolean = false,
    val unsent: Boolean = false,
    val reply: MessageQuote? = null,
    val replySenderName: String? = null,
    val reactions: List<MessageReaction> = emptyList(),
    val photoSource: ChatPhotoSource? = null,
    val card: StoryCardUi? = null,
    val noteReply: NoteReplyUi? = null,
    val edited: Boolean = false,
    val voice: VoiceSource? = null,
    /** The message whose video can be played; a video on its way has none yet. */
    val videoSeq: Long? = null,
    val photoSeq: Long? = null,
    val sending: Boolean = false,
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
    opened = message.opened == true,
    blast = message.blast == true,
    unsent = message.unsent == true,
    reply = message.reply,
    reactions = reactions,
    edited = (message.editCount ?: 0) > 0,
    voice = message.voiceDuration?.let { VoiceSource("m-${message.seq}", message.seq) },
    videoSeq = message.videoDuration?.let { message.seq },
    photoSeq = message.seq,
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
    videoDuration = pending.video?.seconds,
    sending = pending.state == PendingStatus.Sending,
    photoSource = (pending.photoJpeg ?: pending.video?.poster)?.let { ChatPhotoSource.Bytes(it) },
    voiceDuration = pending.voiceSeconds,
    voice = pending.voice?.let { VoiceSource("p-${pending.clientId}", null, it) },
)

private sealed interface BubbleStatus {
    data object Sending : BubbleStatus
    /** [readers] are those of the [readBy] people in a group whose profile is known. */
    data class Sent(val label: String, val readers: List<UserProfile>, val readBy: Int, val onShowDetails: (() -> Unit)?) : BubbleStatus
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
    onMoreReactions: () -> Unit,
    onReply: () -> Unit,
    onCopy: (() -> Unit)?,
    onUnsend: () -> Unit,
    onEdit: (() -> Unit)?,
    onReport: () -> Unit,
    onAnswerInvitation: (Boolean) -> Unit,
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
        onMoreReactions = onMoreReactions,
        onReply = onReply,
        onCopy = onCopy,
        onUnsend = onUnsend,
        onEdit = onEdit,
        onReport = onReport,
        onDelete = null,
        onAnswerInvitation = onAnswerInvitation,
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
        onMoreReactions = {},
        onReply = {},
        onCopy = null,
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
    onMoreReactions: () -> Unit,
    onReply: () -> Unit,
    onCopy: (() -> Unit)?,
    onUnsend: () -> Unit,
    onReport: () -> Unit,
    onRetry: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onAnswerInvitation: (Boolean) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.03f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "bubbleScale",
    )
    // A message being sent has no number to answer yet.
    SwipeToReply(onReply = onReply.takeIf { onLongPress != null && !selected && !dimmed }) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = gapBefore)
                .graphicsLayer { alpha = if (dimmed) 0.4f else 1f },
        ) {
            val maxBubble = (maxWidth * 0.78f).coerceAtMost(MAX_BUBBLE_WIDTH)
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
                        ReactionPicker(onReact = onReact, onMore = onMoreReactions)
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
                                    onClickLabel = when {
                                        spec.card != null && !spec.card.card.isGone -> "Open story"
                                        mine && groupRoom && !selected && onLongPress != null -> "See who read it"
                                        onLongPress != null -> "Message actions"
                                        else -> null
                                    },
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
                                            if (onCopy != null) add(CustomAccessibilityAction("Copy") { onCopy(); true })
                                            if (onEdit != null) add(CustomAccessibilityAction("Edit") { onEdit(); true })
                                            if (mine) add(CustomAccessibilityAction("Unsend") { onUnsend(); true })
                                        }
                                    }
                                },
                        ) {
                            BubbleContent(
                                spec = spec,
                                mine = mine,
                                highlighted = highlighted,
                                container = container,
                                onLongPress = onLongPress,
                                onQuoteClick = onQuoteClick,
                                onAnswerInvitation = onAnswerInvitation,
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
                            onEdit = onEdit,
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
    spec.card?.text?.let { return (parts + listOfNotNull(it.title, it.subtitle, storyCardNote(spec.text))).joinToString(", ") }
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
    spec.noteReply?.let { parts.addAll(listOf(it.title, it.subtitle)) }
    if (body != null) parts.add(body)
    if (spec.edited) parts.add("edited")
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
    container: Color,
    onLongPress: (() -> Unit)?,
    onQuoteClick: (Long) -> Unit,
    onAnswerInvitation: (Boolean) -> Unit,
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
        if (spec.card == null) {
            spec.noteReply?.let { note ->
                NoteReplyContent(note, contentColor)
                Spacer(Modifier.height(10.dp))
            }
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
        if (spec.card != null) {
            StoryCardContent(spec.card, contentColor, onAnswerInvitation)
            storyCardNote(spec.text)?.let { note ->
                Spacer(Modifier.height(10.dp))
                Text(text = note, style = MaterialTheme.typography.bodyLarge, color = contentColor)
            }
            if (spec.edited) EditedLabel(contentColor)
            return@Column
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
        if (mediaKind == MediaKind.Voice && spec.voice != null) {
            VoiceMessage(spec.voice, spec.voiceDuration ?: 0.0, contentColor, container, onLongPress)
            if (!spec.text.isNullOrBlank()) Spacer(Modifier.height(6.dp))
        } else if (mediaKind == MediaKind.Video) {
            VideoTile(spec, onLongPress)
            if (!spec.text.isNullOrBlank()) Spacer(Modifier.height(6.dp))
        } else if (mediaKind == MediaKind.Photo && spec.snap == true) {
            val openedSeqs = LocalOpenedSnapSeqs.current
            val openSnapAction = LocalOpenSnap.current
            val isOpened = spec.opened || spec.expired == true || (spec.photoSeq != null && spec.photoSeq in openedSeqs)
            val snackbar = LocalSnackbar.current
            val whyNot = when {
                mine -> "Only the people you sent it to can open it."
                spec.expired == true -> "This photo has expired."
                isOpened -> "This photo was already opened."
                else -> null
            }
            ViewOnceTile(
                opened = isOpened,
                mine = mine,
                opening = spec.photoSeq != null && spec.photoSeq == LocalOpeningSnapSeq.current,
                onLongPress = onLongPress,
                onClick = spec.photoSeq?.let { seq -> { if (whyNot != null) snackbar.show(whyNot) else openSnapAction(seq) } },
            )
            if (!spec.text.isNullOrBlank()) Spacer(Modifier.height(6.dp))
        } else if (mediaKind == MediaKind.Gif && spec.gifId != null) {
            GifTile(gifId = spec.gifId)
            if (!spec.text.isNullOrBlank()) Spacer(Modifier.height(6.dp))
        } else if (mediaKind != null) {
            val openPhotoAction = LocalOpenPhoto.current
            val haptics = LocalHapticFeedback.current
            val tapPhoto = if (mediaKind == MediaKind.Photo && spec.photoSource != null) {
                Modifier.combinedClickable(
                    role = Role.Button,
                    onClickLabel = "View full photo",
                    onLongClickLabel = "Open message actions",
                    onLongClick = onLongPress?.let {
                        {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            it()
                        }
                    },
                    onClick = { openPhotoAction(spec.photoSeq, spec.photoSource) },
                )
            } else {
                Modifier
            }
            Box(modifier = Modifier.clip(RoundedCornerShape(20.dp)).then(tapPhoto)) {
                MediaTile(
                    kind = mediaKind,
                    label = mediaTileLabel(mediaKind, spec.voiceDuration, spec.videoDuration, spec.expired, spec.snap),
                    photoSource = spec.photoSource,
                )
            }
            if (!spec.text.isNullOrBlank()) Spacer(Modifier.height(6.dp))
        }
        if (!spec.text.isNullOrBlank()) {
            Text(
                text = spec.text,
                style = MaterialTheme.typography.bodyLarge,
                color = contentColor,
            )
        }
        if (spec.edited) EditedLabel(contentColor)
    }
}

@Composable
private fun EditedLabel(contentColor: Color) {
    Text("Edited", style = MaterialTheme.typography.labelSmall, color = contentColor.copy(alpha = 0.78f))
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

/** A still of the video; a tap plays it over the whole screen. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VideoTile(spec: BubbleSpec, onLongPress: (() -> Unit)?) {
    val open = LocalOpenVideo.current
    val haptics = LocalHapticFeedback.current
    val seconds = spec.videoDuration ?: 0.0
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                enabled = spec.videoSeq != null,
                role = Role.Button,
                onClickLabel = "Play",
                onLongClickLabel = "Open message actions",
                onLongClick = onLongPress?.let {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        it()
                    }
                },
                onClick = { spec.videoSeq?.let(open) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        MediaTile(MediaKind.Video, mediaTileLabel(MediaKind.Video, null, seconds, null, null), spec.photoSource)
        if (spec.sending) {
            Box(Modifier.size(56.dp).background(MediaColors.control, CircleShape), Alignment.Center) {
                LoadingIndicator(color = Color.White, modifier = Modifier.size(40.dp).semantics { contentDescription = "Sending" })
            }
        } else {
            PlayBadge()
        }
        DurationChip(seconds, Modifier.align(Alignment.BottomStart).padding(8.dp).clearAndSetSemantics { })
    }
}

@Composable
private fun ViewOnceTile(
    opened: Boolean,
    mine: Boolean,
    opening: Boolean,
    onLongPress: (() -> Unit)?,
    onClick: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainerHighest)
            .then(
                if (onClick != null) {
                    Modifier.combinedClickable(
                        role = Role.Button,
                        onLongClickLabel = "Open message actions",
                        onLongClick = onLongPress?.let {
                            {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                it()
                            }
                        },
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(if (opened) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
            contentDescription = null,
            tint = if (opened) scheme.onSurfaceVariant else scheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = "View-once photo",
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurface,
            )
            Text(
                text = when {
                    opened -> "Opened"
                    opening -> "Opening…"
                    mine -> "Sent · View once"
                    else -> "Tap to view once"
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GifTile(gifId: String) {
    val scheme = MaterialTheme.colorScheme
    val url = remember(gifId) { notoGifUrl(gifId) ?: giphyMediaUrl(gifId) }
    val notoEmoji = remember(gifId) { NOTO_EMOJI_GIFS.firstOrNull { it.id == gifId }?.emoji }
    var failed by remember(gifId) { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(width = 160.dp, height = 140.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null && !failed) {
            AsyncImage(
                model = url,
                contentDescription = "GIF",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(8.dp),
                onError = { failed = true },
            )
        } else if (notoEmoji != null) {
            Text(text = notoEmoji, fontSize = 56.sp)
        } else {
            MediaFallback(kind = MediaKind.Gif, label = "GIF")
        }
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
            // Its play sign says enough.
            kind == MediaKind.Video && (photoSource == null || failed) -> Unit
            photoSource == null || failed -> MediaFallback(kind = kind, label = label)
            photoSource is ChatPhotoSource.Url -> {
                var urlFailed by remember(photoSource.url) { mutableStateOf(false) }
                if (urlFailed) {
                    if (kind != MediaKind.Video) MediaFallback(kind = kind, label = label)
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
    val motion = MaterialTheme.motionScheme
    val interaction = remember { MutableInteractionSource() }
    val background by animateColorAsState(
        targetValue = if (reaction.mine) scheme.secondaryContainer else scheme.surfaceContainerHighest,
        animationSpec = motion.fastEffectsSpec(),
        label = "reactionBg",
    )
    val content by animateColorAsState(
        targetValue = if (reaction.mine) scheme.onSecondaryContainer else scheme.onSurface,
        animationSpec = motion.fastEffectsSpec(),
        label = "reactionFg",
    )
    Row(
        modifier = Modifier
            .m3PressScale(interaction)
            .animateContentSize(animationSpec = motion.fastSpatialSpec())
            .height(32.dp)
            .clip(CircleShape)
            .background(background)
            .border(2.dp, scheme.surface, CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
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
private fun ReactionPicker(onReact: (String) -> Unit, onMore: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .widthIn(max = 344.dp)
            .height(56.dp)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("👍", "❤️", "😂", "😮", "😢", "🔥").forEach { emoji ->
            Box(
                // Shares the width, so the last button isn't cut off on narrow phones.
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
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
        Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onMore),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add_reaction),
                contentDescription = "More reactions",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun MessageActionMenu(
    mine: Boolean,
    onReply: () -> Unit,
    onCopy: (() -> Unit)?,
    onUnsend: () -> Unit,
    onEdit: (() -> Unit)?,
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
    val count = 2 + (if (onCopy != null) 1 else 0) + (if (mine) 1 else 0) + (if (onEdit != null) 1 else 0)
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
            if (onCopy != null) {
                DropdownMenuItem(
                    onClick = onCopy,
                    text = { Text("Copy") },
                    shape = MenuDefaults.itemShape(index, count).shape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null) },
                )
                index++
            }
            if (onEdit != null) {
                DropdownMenuItem(
                    onClick = onEdit,
                    text = { Text("Edit") },
                    shape = MenuDefaults.itemShape(index, count).shape,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                )
                index++
            }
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
                is BubbleStatus.Sent -> Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .then(
                            status.onShowDetails?.let { Modifier.clickable(onClickLabel = "See who read it", role = Role.Button, onClick = it) } ?: Modifier,
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (status.readers.isNotEmpty()) ReaderFaces(status.readers, status.readBy)
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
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
    editTarget: Message?,
    savingEdit: Boolean,
    me: UserProfile,
    friends: List<UserProfile>,
    room: Room,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    voice: VoiceInput?,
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
    // Text put here from outside, such as a message to edit, is followed by the cursor.
    var field by remember { mutableStateOf(TextFieldValue(input, TextRange(input.length))) }
    if (field.text != input) field = TextFieldValue(input, TextRange(input.length))
    val focus = remember { FocusRequester() }
    val recording = voice != null && voice.recording.phase != RecordingPhase.Idle
    LaunchedEffect(editTarget?.seq) { if (editTarget != null) focus.requestFocus() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surface)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        val reduced = reducedMotion()
        val quoted = editTarget ?: replyTarget
        AnimatedVisibility(
            visible = quoted != null,
            enter = if (reduced) EnterTransition.None else expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = if (reduced) ExitTransition.None else shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            if (quoted != null) {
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
                            text = if (editTarget != null) "Editing message" else "Replying to ${resolveFullName(quoted.sender, me, friends, room)}",
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = scheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = quotePreview(messageToQuote(quoted)),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onClearReply) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = if (editTarget != null) "Cancel editing" else "Cancel reply",
                        )
                    }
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
                    enabled = editTarget == null && !recording,
                    // As tall as one line of the field next to it.
                    modifier = Modifier.size(56.dp),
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
            Box(modifier = Modifier.weight(1f)) {
                TextField(
                    value = field,
                    onValueChange = {
                        field = it
                        if (it.text != input) onInputChange(it.text)
                    },
                    enabled = !savingEdit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .focusRequester(focus)
                        .then(if (recording) Modifier.clearAndSetSemantics {} else Modifier),
                    placeholder = {
                        Text(
                            text = "Message",
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant,
                        )
                    },
                    trailingIcon = {
                        AnimatedContent(
                            // An emptied edit isn't the moment for a voice message.
                            targetState = input.isBlank() && editTarget == null,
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
                                VoiceButton(voice)
                            } else {
                                FilledIconButton(
                                    onClick = onSend,
                                    enabled = !savingEdit && input.isNotBlank(),
                                    shapes = IconButtonDefaults.shapes(),
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = scheme.primaryContainer,
                                        contentColor = scheme.onPrimaryContainer,
                                    ),
                                ) {
                                    Icon(
                                        painter = painterResource(if (editTarget != null) R.drawable.ic_check else R.drawable.ic_arrow_upward),
                                        contentDescription = if (editTarget != null) "Save" else "Send",
                                    )
                                }
                            }
                        }
                    },
                    maxLines = 6,
                    shape = RoundedCornerShape(28.dp),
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
                if (recording) VoiceRecordingBar(voice!!.recording, Modifier.matchParentSize())
            }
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
                text = { Text("Photo or video") },
                shape = MenuDefaults.itemShape(0, 3).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_image), contentDescription = null) },
            )
            DropdownMenuItem(
                onClick = onGif,
                text = { Text("GIF") },
                shape = MenuDefaults.itemShape(1, 3).shape,
                leadingIcon = { Icon(painterResource(R.drawable.ic_gif_box), contentDescription = null) },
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
