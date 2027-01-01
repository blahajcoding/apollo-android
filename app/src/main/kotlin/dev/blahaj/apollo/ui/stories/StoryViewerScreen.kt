package dev.blahaj.apollo.ui.stories

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StorySend
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import dev.blahaj.apollo.ui.profile.ProfileCard
import dev.blahaj.apollo.client.lookupAppleMusicSong
import dev.blahaj.apollo.client.parseAppleMusicSongLink
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.cachedImage
import dev.blahaj.apollo.ui.components.ReportSheet
import dev.blahaj.apollo.ui.components.ButtonLoading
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
    var restoredSourceStories by remember(source, authorId) { mutableStateOf<List<Story>>(emptyList()) }
    val cachedSourceStories = remember(source, appState?.stories) {
        if (source.isNotBlank()) StoryViewerSource.get(source).orEmpty() else emptyList()
    }
    LaunchedEffect(source, authorId, cachedSourceStories.isEmpty()) {
        if (cachedSourceStories.isNotEmpty()) return@LaunchedEffect
        val isProfilePins = source.startsWith("profile-pins-")
        val isProfileStories = source.startsWith("profile-stories-")
        if (!isProfilePins && !isProfileStories) return@LaunchedEffect
        repo.getProfile(authorId).onSuccess { detail ->
            val fetched = if (isProfilePins) detail.pins else detail.stories
            if (fetched.isNotEmpty()) {
                StoryViewerSource.put(source, fetched)
                restoredSourceStories = fetched
            }
        }
    }
    val sourceStories = if (cachedSourceStories.isNotEmpty()) cachedSourceStories else restoredSourceStories
    val stories = remember(source, stateStories, sourceStories, storyId, authorId) {
        resolveViewerStories(
            source = source,
            stateStories = stateStories,
            sourceStories = sourceStories,
            requestedStoryId = storyId,
            requestedAuthorId = authorId,
        )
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


    if (appState == null) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            @OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
            androidx.compose.material3.ContainedLoadingIndicator(
                containerColor = Color(0xFF393634),
                indicatorColor = Color.White,
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Loading story" },
            )
        }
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
    var appResumed by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            appResumed = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> false
                else -> appResumed
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Under another page a story would run out and take that page away with it.
    val appActive = appResumed && LocalPageOnTop.current
    val accessibility = remember(context) {
        context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }
    val talkBack = accessibility?.isTouchExplorationEnabled == true
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    var retryKey by remember(story.id) { mutableIntStateOf(0) }
    // Photo and video stories start as loading on a neutral dark frame, unless the picture is already in memory.
    var media by remember(story.id) {
        val cachedModel = if (!story.video && story.image != null) repo.storyModel(story) else null
        val initial: StoryMediaUi = when {
            !story.video && cachedModel is Bitmap -> StoryMediaUi.Photo(cachedModel, ready = true)
            !story.video && cachedModel != null && cachedImage(context, cachedModel) != null -> StoryMediaUi.Photo(cachedModel, ready = true)
            story.image != null || story.video -> StoryMediaUi.Loading
            else -> StoryMediaUi.Background
        }
        mutableStateOf(initial)
    }
    var poster by remember(story.id) {
        val initial = media
        mutableStateOf<Any?>(if (initial is StoryMediaUi.Photo) initial.model else null)
    }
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
            val current = media
            // Coil reports a picture only once, so a photo that is already showing must stay ready.
            val alreadyReady = current is StoryMediaUi.Photo && current.ready && current.model == model
            media = when (model) {
                null -> StoryMediaUi.Error
                is Bitmap -> StoryMediaUi.Photo(model, ready = true)
                else -> StoryMediaUi.Photo(model, ready = alreadyReady)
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

    LaunchedEffect(story.id, mediaReady, isOwn) {
        if (mediaReady && !isOwn && meId != null && !story.viewed) repo.markStoryViewed(story.id)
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
    var showReportSheet by remember { mutableStateOf(false) }
    var reportingStory by remember { mutableStateOf(false) }
    var viewersUi by remember(story.id) { mutableStateOf<ViewersUi>(ViewersUi.Loading) }
    var viewersRetry by remember(story.id) { mutableIntStateOf(0) }
    var showReply by rememberSaveable(story.id) { mutableStateOf(false) }
    val replyDraft = remember(story.id) { StoryReplyDraft() }
    var replyText by rememberSaveable(story.id) { mutableStateOf("") }
    var sendingReply by remember(story.id) { mutableStateOf(false) }
    var sendTo by remember(story.id) { mutableStateOf<StorySend?>(null) }
    var showReshare by remember(story.id) { mutableStateOf(false) }
    var showDeleteDialog by remember(story.id) { mutableStateOf(false) }
    var showProfile by remember(story.id) { mutableStateOf(false) }
    val ownActions = remember(repo, meId) { OwnStoryActions(repo, snackbar, scope) }
    val effectivePublic = ownActions.isPublic(story)

    LaunchedEffect(meId) {
        val id = meId ?: return@LaunchedEffect
        ownActions.loadPins(id)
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

    val sheetOpen = showReshare || showViewers || showReply || sendTo != null || showDeleteDialog || showProfile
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
            sendStoryReply(repo, replyDraft, currentAuthorId, story.id, text).fold(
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
                onOpenAuthor = { showProfile = true },
                onOpenOriginal = {
                    story.original?.let { original ->
                        val key = "original-${original.id}"
                        StoryViewerSource.put(key, listOf(original))
                        nav.go(Route.StoryViewer(authorId = original.author, storyId = original.id, source = key))
                    }
                },
                onUpvote = {
                    val nextVote = if ((story.vote ?: 0) > 0) 0 else 1
                    scope.launch {
                        repo.voteStory(story.id, nextVote)
                            .onFailure { snackbar.show(it.userMessage()) }
                    }
                },
                onDownvote = {
                    val nextVote = if ((story.vote ?: 0) < 0) 0 else -1
                    scope.launch {
                        repo.voteStory(story.id, nextVote)
                            .onFailure { snackbar.show(it.userMessage()) }
                    }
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
                            pinned = ownActions.isPinned(story),
                            isPublic = effectivePublic,
                            onViewers = {
                                menuOpen = false
                                showViewers = true
                            },
                            onTogglePin = {
                                menuOpen = false
                                ownActions.togglePinned(story)
                            },
                            onToggleAudience = {
                                menuOpen = false
                                ownActions.toggleAudience(story)
                            },
                            onShare = {
                                menuOpen = false
                                sendTo = StorySend.Share
                            },
                            onCollaborators = {
                                menuOpen = false
                                sendTo = StorySend.Invite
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
                                showProfile = true
                            },
                            onShare = {
                                menuOpen = false
                                sendTo = StorySend.Share
                            },
                            // The story inside a reshare is the one to add: it has a button of its own.
                            onAddToStory = if (story.original == null && story.resharedFrom == null && appState?.storyReshares != false) {
                                {
                                    menuOpen = false
                                    showReshare = true
                                }
                            } else {
                                null
                            },
                            onRemoveFromProfile = if (story.collaborators.any { it.id == meId }) {
                                {
                                    menuOpen = false
                                    scope.launch {
                                        repo.showStoryOnProfile(story.id, false).fold(
                                            onSuccess = { snackbar.show("Removed from your profile") },
                                            onFailure = { snackbar.show(it.userMessage()) },
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            onReport = {
                                menuOpen = false
                                showReportSheet = true
                            },
                        )
                    }
                }
            },
        )

        if (showReportSheet) {
            ReportSheet(
                title = "Report story",
                submitting = reportingStory,
                onSubmit = { reason ->
                    reportingStory = true
                    scope.launch {
                        repo.reportStory(story.id, reason)
                            .onSuccess {
                                reportingStory = false
                                showReportSheet = false
                                snackbar.show("Report sent")
                            }
                            .onFailure { err ->
                                reportingStory = false
                                snackbar.show(err.userMessage())
                            }
                    }
                },
                onDismiss = { if (!reportingStory) showReportSheet = false },
            )
        }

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

        if (showReshare) ReshareSheet(story, author?.name ?: "this person", onDismiss = { showReshare = false })

        sendTo?.let { mode -> StoryPeopleSheet(story, mode, scope, onDismiss = { sendTo = null }) }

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

        if (showProfile) ProfileCard(currentAuthorId, onDismiss = { showProfile = false })

        if (showDeleteDialog) {
            DeleteStoryDialog(
                onConfirm = {
                    showDeleteDialog = false
                    ownActions.delete(story) { nav.back() }
                },
                onDismiss = { showDeleteDialog = false },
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
