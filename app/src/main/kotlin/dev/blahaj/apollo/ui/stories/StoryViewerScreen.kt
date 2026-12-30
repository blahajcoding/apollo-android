package dev.blahaj.apollo.ui.stories

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.client.lookupAppleMusicSong
import dev.blahaj.apollo.client.parseAppleMusicSongLink
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.components.MediaIconButton
import dev.blahaj.apollo.ui.nav.Route
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

@Composable
fun StoryViewerScreen(authorId: String, storyId: String? = null, source: String = "home") {
    StoryViewerScreenInternal(authorId, storyId, source)
}

@Composable
internal fun StoryViewerScreenInternal(
    authorId: String,
    storyId: String? = null,
    source: String = "home",
    videoPlayer: @Composable (StoryVideoUi) -> Unit = { defaultStoryVideoPlayer(it) },
) {
    val repo = LocalRepo.current
    val nav = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val unsupported = LocalUnsupported.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appState by repo.state.collectAsStateWithLifecycle()
    val me by repo.me.collectAsStateWithLifecycle()
    val stateStories = appState?.stories.orEmpty()
    val sourceStories = remember(source, appState?.stories) {
        if (source.isNotBlank()) StoryViewerSource.get(source).orEmpty() else emptyList()
    }
    val stories = remember(stateStories, sourceStories) {
        mergeStorySources(stateStories, sourceStories)
    }

    var currentAuthorId by rememberSaveable(authorId, storyId) { mutableStateOf(authorId) }
    var currentStoryId by rememberSaveable(authorId, storyId) { mutableStateOf(storyId) }
    val queue = remember(stories, currentAuthorId, currentStoryId) {
        StoryQueue.build(stories, currentAuthorId, currentStoryId)
    }
    LaunchedEffect(queue?.currentAuthorId, queue?.currentStory?.id) {
        val targetAuthor = queue?.currentAuthorId ?: return@LaunchedEffect
        val targetStory = queue?.currentStory?.id ?: return@LaunchedEffect
        if (currentAuthorId != targetAuthor || currentStoryId != targetStory) {
            currentAuthorId = targetAuthor
            currentStoryId = targetStory
        }
    }

    val story = queue?.currentStory
    val currentGroup = queue?.currentGroup
    val author = findProfile(appState, me, currentAuthorId) ?: story?.authorProfile
    val meId = me?.id
    val isOwn = meId != null && currentAuthorId == meId
    val canMessage = author?.canMessage != false

    BackHandler { nav.back() }

    if (appState == null) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) { CenterLoading() }
        return
    }
    if (queue == null || story == null || currentGroup == null) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            MediaIconButton(
                icon = dev.blahaj.apollo.R.drawable.ic_close,
                label = "Close story",
                onClick = { nav.back() },
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp),
            )
            Text(
                text = "This story is no longer available",
                style = androidx.compose.material3.MaterialTheme.typography.titleMediumEmphasized,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var appActive by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            appActive = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> false
                else -> appActive
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val accessibility = remember(context) {
        context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }
    val talkBack = accessibility?.isTouchExplorationEnabled == true
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    var retryKey by remember(story.id) { mutableIntStateOf(0) }
    var media by remember(story.id) { mutableStateOf<StoryMediaUi>(StoryMediaUi.Background) }
    var poster by remember(story.id) { mutableStateOf<Any?>(null) }
    var videoDurationMs by remember(story.id) { mutableLongStateOf(0L) }
    var videoPositionMs by remember(story.id) { mutableLongStateOf(0L) }
    var videoReady by remember(story.id) { mutableStateOf(false) }
    var progress by remember(story.id) { mutableFloatStateOf(0f) }
    var holding by remember(story.id) { mutableStateOf(false) }
    var audioMuted by remember(story.id) { mutableStateOf(false) }

    LaunchedEffect(story.id, retryKey) {
        videoDurationMs = 0L
        videoPositionMs = 0L
        videoReady = false
        progress = 0f
        if (story.video) {
            poster = repo.storyModel(story)
            val url = repo.storyVideoUrl(story.mediaId ?: story.id)
            media = if (url != null) StoryMediaUi.Video(url) else StoryMediaUi.Error
        } else if (story.image != null) {
            val model = repo.storyModel(story)
            poster = model
            media = when (model) {
                null -> StoryMediaUi.Error
                is Bitmap -> StoryMediaUi.Photo(model, ready = true)
                else -> StoryMediaUi.Photo(model, ready = false)
            }
        } else {
            poster = null
            media = StoryMediaUi.Background
        }
    }

    val mediaReady = when (val current = media) {
        StoryMediaUi.Background -> true
        is StoryMediaUi.Photo -> current.ready
        is StoryMediaUi.Video -> videoReady
        StoryMediaUi.Loading, StoryMediaUi.Error -> false
    }

    var pollState by remember(story.id) { mutableStateOf(story.poll?.toUi()) }
    LaunchedEffect(story.id, story.poll) {
        val raw = story.poll
        if (raw == null) {
            pollState = null
        } else {
            val previous = pollState
            pollState = PollUi(
                question = raw.question.orEmpty(),
                options = raw.options,
                x = raw.x ?: 0.5,
                y = raw.y ?: 0.5,
                scale = raw.scale ?: 1.0,
                rotation = raw.rotation ?: 0.0,
                closed = raw.closed ?: false,
                choice = raw.choice ?: previous?.choice,
                counts = raw.counts ?: previous?.counts,
                voting = false,
                checkingResults = if (raw.choice == null) previous?.checkingResults ?: true else false,
            )
        }
    }
    LaunchedEffect(story.id, story.poll, isOwn) {
        val raw = story.poll ?: return@LaunchedEffect
        if (raw.choice == null || isOwn) {
            pollState = pollState?.copy(checkingResults = true)
            repo.getPollResults(story.id).fold(
                onSuccess = { result -> pollState = mergePollResult(pollState, result) },
                onFailure = { pollState = pollState?.copy(checkingResults = false) },
            )
        }
    }

    val httpClient = remember { OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build() }
    var song by remember(story.id) { mutableStateOf<SongChipUi?>(null) }
    LaunchedEffect(story.id, story.songLink, story.musicId) {
        song = when {
            story.songLink != null -> SongChipUi(loading = true)
            story.musicId != null -> SongChipUi(title = "Audio clip", audioClip = true)
            else -> null
        }
        val link = story.songLink ?: return@LaunchedEffect
        try {
            val resolved = lookupAppleMusicSong(link, httpClient)
            song = SongChipUi(
                title = resolved.trackName,
                artist = resolved.artistName,
                url = resolved.appleMusicUrl,
            )
        } catch (_: Exception) {
            val fallbackUrl = runCatching { parseAppleMusicSongLink(link).appleMusicUrl }.getOrNull()
            song = SongChipUi(url = fallbackUrl)
        }
    }

    var menuOpen by remember(story.id) { mutableStateOf(false) }
    var showViewers by remember(story.id) { mutableStateOf(false) }
    var viewersUi by remember(story.id) { mutableStateOf<ViewersUi>(ViewersUi.Loading) }
    var viewersRetry by remember(story.id) { mutableIntStateOf(0) }
    var showReply by remember(story.id) { mutableStateOf(false) }
    val replyDraft = remember(story.id) { StoryReplyDraft() }
    var replyText by remember(story.id) { mutableStateOf("") }
    var sendingReply by remember(story.id) { mutableStateOf(false) }
    var showCollaborators by remember(story.id) { mutableStateOf(false) }
    var showDeleteDialog by remember(story.id) { mutableStateOf(false) }
    var pinnedIds by remember(meId) { mutableStateOf<Set<String>>(emptySet()) }
    var optimisticPublic by remember(story.id) { mutableStateOf<Boolean?>(null) }
    val effectivePublic = optimisticPublic ?: story.public

    LaunchedEffect(meId) {
        val id = meId ?: return@LaunchedEffect
        repo.getProfile(id).onSuccess { detail ->
            pinnedIds = detail.pins.map { it.id }.toSet()
        }
    }
    LaunchedEffect(showViewers, story.id, viewersRetry) {
        if (!showViewers) return@LaunchedEffect
        viewersUi = ViewersUi.Loading
        repo.getStoryViewers(story.id).fold(
            onSuccess = { list ->
                viewersUi = ViewersUi.Loaded(list.map { viewer -> viewer.person to viewer.viewedAt.epochSeconds })
            },
            onFailure = { error -> viewersUi = ViewersUi.Error(error.userMessage()) },
        )
    }

    val sheetOpen = showViewers || showReply || showCollaborators || showDeleteDialog
    val paused = shouldPauseStory(
        menuOpen = menuOpen,
        sheetOpen = sheetOpen,
        imeVisible = imeVisible,
        talkBack = talkBack,
        holding = holding,
        mediaReady = mediaReady,
        appActive = appActive,
    )

    fun navigateTo(target: StoryQueue?) {
        if (target == null) {
            nav.back()
            return
        }
        val nextAuthor = target.currentAuthorId ?: return
        val nextStory = target.currentStory ?: return
        currentAuthorId = nextAuthor
        currentStoryId = nextStory.id
        progress = 0f
    }

    LaunchedEffect(story.id, paused, mediaReady) {
        if (story.video || paused || !mediaReady) return@LaunchedEffect
        val duration = storyDurationMs(story)
        if (duration <= 0L) return@LaunchedEffect
        var elapsed = (progress.coerceIn(0f, 1f) * duration).toLong()
        while (elapsed < duration) {
            delay(50L)
            elapsed += 50L
            progress = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
        }
        navigateTo(queue.nextStory())
    }

    fun sendReply() {
        val text = replyText.trim()
        if (text.isEmpty() || sendingReply) return
        sendingReply = true
        scope.launch {
            sendStoryReply(repo, replyDraft, currentAuthorId, text).fold(
                onSuccess = { roomId ->
                    sendingReply = false
                    showReply = false
                    replyText = ""
                    snackbar.show("Sent to ${author?.name ?: "them"}", action = "Open chat", onAction = {
                        nav.go(Route.Chat(roomId))
                    })
                },
                onFailure = { error ->
                    sendingReply = false
                    snackbar.show(error.userMessage())
                },
            )
        }
    }

    var nowSeconds by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowSeconds = System.currentTimeMillis() / 1000
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        StoryViewerContent(
            state = StoryViewerState(
                queue = queue,
                author = author,
                meId = meId,
                isOwn = isOwn,
                canMessage = canMessage,
                progress = if (story.video) {
                    if (videoDurationMs > 0L) (videoPositionMs.toFloat() / videoDurationMs).coerceIn(0f, 1f) else 0f
                } else {
                    progress
                },
                media = media,
                poster = poster,
                song = song,
                poll = pollState,
                isDemo = repo.isDemo,
                chromeVisible = !holding,
                video = story.video,
                audioMuted = audioMuted,
                paused = paused,
                appActive = appActive,
                effectivePublic = effectivePublic,
                nowSeconds = nowSeconds,
            ),
            callbacks = StoryViewerCallbacks(
                onNext = { navigateTo(queue.nextStory()) },
                onPrevious = {
                    val previous = queue.previousStory()
                    if (previous != null) navigateTo(previous) else {
                        progress = 0f
                    }
                },
                onNextPerson = { queue.nextPerson()?.let { navigateTo(it) } },
                onPreviousPerson = { queue.previousPerson()?.let { navigateTo(it) } },
                onDismiss = { nav.back() },
                onHoldChange = { holding = it },
                onVote = { choice ->
                    val poll = pollState
                    if (poll != null && poll.choice == null && !poll.closed && !poll.voting && !poll.checkingResults && !isOwn) {
                        pollState = poll.copy(voting = true)
                        scope.launch {
                            when (val outcome = submitPollVote(repo, story.id, choice)) {
                                is PollVoteOutcome.Success -> {
                                    pollState = pollState?.copy(
                                        closed = outcome.result.closed,
                                        choice = outcome.result.choice ?: choice,
                                        counts = outcome.result.counts,
                                        voting = false,
                                    )
                                }
                                is PollVoteOutcome.Failure -> {
                                    pollState = pollState?.copy(voting = false)
                                    snackbar.show(outcome.message)
                                }
                            }
                        }
                    }
                },
                onOpenMenu = { menuOpen = true },
                onOpenSong = { url ->
                    val opened = runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }.isSuccess
                    if (!opened) snackbar.show("No app can open Apple Music.")
                },
                onReply = { showReply = true },
                onUpvoteUnsupported = {
                    unsupported.show("Story votes", "Story votes can't be sent from Android yet.")
                },
                onDownvoteUnsupported = {
                    unsupported.show("Story votes", "Story votes can't be sent from Android yet.")
                },
                onToggleMute = { audioMuted = !audioMuted },
                onRetryMedia = {
                    media = if (story.video) StoryMediaUi.Loading else StoryMediaUi.Loading
                    retryKey += 1
                },
                onMediaReady = {
                    val current = media
                    if (current is StoryMediaUi.Photo && !current.ready) {
                        media = current.copy(ready = true)
                    }
                },
                onMediaError = { media = StoryMediaUi.Error },
                onVideoReady = { videoReady = true },
                onVideoDuration = { videoDurationMs = it },
                onVideoPosition = { videoPositionMs = it },
                onVideoEnded = { navigateTo(queue.nextStory()) },
                onVideoError = { media = StoryMediaUi.Error },
            ),
            videoPlayer = videoPlayer,
            menu = {
                DropdownMenuPopup(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    properties = MenuDefaults.DefaultMenuProperties,
                ) {
                    if (isOwn) {
                        OwnStoryMenu(
                            pinned = story.id in pinnedIds,
                            isPublic = effectivePublic,
                            hasCollaborators = story.collaborators.isNotEmpty(),
                            onViewers = {
                                menuOpen = false
                                showViewers = true
                            },
                            onTogglePin = {
                                menuOpen = false
                                val target = !(story.id in pinnedIds)
                                val wasPinned = story.id in pinnedIds
                                pinnedIds = if (target) pinnedIds + story.id else pinnedIds - story.id
                                scope.launch {
                                    repo.setStoryPinned(story.id, target).onFailure { error ->
                                        pinnedIds = if (wasPinned) pinnedIds + story.id else pinnedIds - story.id
                                        snackbar.show(error.userMessage())
                                    }
                                }
                            },
                            onToggleAudience = {
                                menuOpen = false
                                val target = !effectivePublic
                                optimisticPublic = target
                                scope.launch {
                                    repo.setStoryAudience(story.id, target).onFailure { error ->
                                        optimisticPublic = null
                                        snackbar.show(error.userMessage())
                                    }
                                }
                            },
                            onShare = {
                                menuOpen = false
                                unsupported.show(
                                    "Share story image",
                                    "Sharing a story image isn't built yet. Take a screenshot of the story if you need to share it.",
                                )
                            },
                            onCollaborators = {
                                menuOpen = false
                                if (story.collaborators.isNotEmpty()) {
                                    showCollaborators = true
                                } else {
                                    unsupported.show(
                                        "Inviting collaborators",
                                        "Inviting collaborators isn't available on Android yet. You can @mention friends in your story text.",
                                    )
                                }
                            },
                            onDelete = {
                                menuOpen = false
                                showDeleteDialog = true
                            },
                        )
                    } else {
                        OthersStoryMenu(
                            authorName = author?.name ?: "this person",
                            onViewProfile = {
                                menuOpen = false
                                nav.go(Route.Profile(currentAuthorId))
                            },
                            onShare = {
                                menuOpen = false
                                unsupported.show(
                                    "Share story image",
                                    "Sharing a story image isn't built yet. Take a screenshot of the story if you need to share it.",
                                )
                            },
                            onReport = {
                                menuOpen = false
                                unsupported.show(
                                    "Reporting a profile",
                                    "Reports can't be sent from Android yet. To reach Apollo's review team, report this profile in the iPhone app.",
                                )
                            },
                        )
                    }
                }
            },
        )

        if (showViewers) {
            ApolloSheet(title = null, onDismiss = { showViewers = false }) {
                ViewersSheetContent(
                    state = viewersUi,
                    nowSeconds = nowSeconds,
                    onClose = { showViewers = false },
                    onRetry = { viewersRetry += 1 },
                )
            }
        }

        if (showCollaborators) {
            val collaborators = story.collaborators.map { ref ->
                ref.profile ?: findProfile(appState, me, ref.id) ?: UserProfile(ref.id, "Collaborator", "user")
            }
            ApolloSheet(title = null, onDismiss = { showCollaborators = false }) {
                CollaboratorsSheetContent(
                    collaborators = collaborators,
                    onClose = { showCollaborators = false },
                )
            }
        }

        if (showReply) {
            ApolloSheet(title = "Reply to ${author?.name ?: "story"}", onDismiss = { if (!sendingReply) showReply = false }) {
                Column(modifier = Modifier.fillMaxWidth().imePadding()) {
                    LabeledField(
                        label = "Message",
                        value = replyText,
                        onValueChange = { replyText = it },
                        placeholder = "Send a reply...",
                        singleLine = false,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { sendReply() },
                        enabled = replyText.isNotBlank() && !sendingReply,
                        shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(28.dp)),
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) {
                        if (sendingReply) ButtonLoading() else Text("Send")
                    }
                }
            }
        }

        if (showDeleteDialog) {
            ConfirmDialog(
                title = "Delete this story?",
                body = "It disappears for everyone. This can't be undone.",
                confirm = "Delete",
                onConfirm = {
                    showDeleteDialog = false
                    val id = story.id
                    scope.launch {
                        repo.deleteStory(id).fold(
                            onSuccess = { nav.back() },
                            onFailure = { error -> snackbar.show(error.userMessage()) },
                        )
                    }
                },
                onDismiss = { showDeleteDialog = false },
                destructive = true,
            )
        }
    }
}

private fun dev.blahaj.apollo.client.StoryPoll.toUi(): PollUi = PollUi(
    question = question.orEmpty(),
    options = options,
    x = x ?: 0.5,
    y = y ?: 0.5,
    scale = scale ?: 1.0,
    rotation = rotation ?: 0.0,
    closed = closed ?: false,
    choice = choice,
    counts = counts,
    checkingResults = choice == null,
)

private fun findProfile(state: AppState?, me: UserProfile?, id: String): UserProfile? {
    if (me?.id == id) return me
    val current = state ?: return null
    return current.friends.firstOrNull { it.id == id }
        ?: current.incoming.firstOrNull { it.id == id }
        ?: current.outgoing.firstOrNull { it.id == id }
        ?: current.blocked.firstOrNull { it.id == id }
        ?: current.rooms.flatMap { it.members }.firstOrNull { it.id == id }?.profile
        ?: current.notifications.mapNotNull { it.actor?.profile }.firstOrNull { it.id == id }
}
