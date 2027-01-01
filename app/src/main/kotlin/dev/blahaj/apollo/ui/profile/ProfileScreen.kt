package dev.blahaj.apollo.ui.profile

import dev.blahaj.apollo.ui.theme.textScale
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.unit.coerceAtMost
import dev.blahaj.apollo.ui.nav.LocalAppLayout
import dev.blahaj.apollo.ui.nav.LocalBesideOthers
import dev.blahaj.apollo.ui.nav.LocalPaneBack
import dev.blahaj.apollo.ui.nav.PaneBack
import dev.blahaj.apollo.ui.theme.reducedMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.luminance
import coil3.Image
import dev.blahaj.apollo.ui.components.FadingImage
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import dev.blahaj.apollo.ui.theme.PhotoTone
import dev.blahaj.apollo.ui.theme.SystemBarIcons
import dev.blahaj.apollo.ui.theme.whiteIconsOver
import dev.blahaj.apollo.data.profileShareText
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ProfileDetailResponse
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.chat.BlockDialog
import dev.blahaj.apollo.ui.components.NameWithBadge
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.ReportSheet
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.MediaIconButton
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.StoryThumb
import dev.blahaj.apollo.ui.events.ApolloMenuPopup
import dev.blahaj.apollo.ui.events.ApolloMenuItem
import dev.blahaj.apollo.ui.events.serverText
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.stories.StoryViewerSource
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.Space
import dev.blahaj.apollo.data.initials
import kotlinx.coroutines.launch

data class ProfileUiState(
    val userId: String = "",
    val me: UserProfile? = null,
    val detail: ProfileDetailResponse? = null,
    val appState: AppState? = null,
    val hasAvatar: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val sync: SyncStatus = SyncStatus.Idle,
    val isDemo: Boolean = false,
    val isTab: Boolean = false,
    /** On a [ProfileCard]: it closes instead of going back, and starts below the status bar. */
    val isCard: Boolean = false,
)

@Composable
fun ProfileScreen(userId: String, isTab: Boolean = false, isCard: Boolean = false) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val unsupported = LocalUnsupported.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val appState by repo.state.collectAsStateWithLifecycle()
    val me by repo.me.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()

    var detail by remember(userId) { mutableStateOf<ProfileDetailResponse?>(null) }
    var loading by remember(userId) { mutableStateOf(true) }
    var error by remember(userId) { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var showRemoveDialog by remember { mutableStateOf(false) }
    var showReportSheet by remember { mutableStateOf(false) }
    var reportingProfile by remember { mutableStateOf(false) }
    var askBlock by remember { mutableStateOf(false) }

    val relation = friendRelation(userId, me?.id, appState)
    val isSelf = relation == FriendRelation.Self
    val displayName = detail?.profile?.name ?: appState?.friends?.firstOrNull { it.id == userId }?.name ?: "this person"

    LaunchedEffect(
        userId,
        reloadKey,
        me?.id,
        me?.revision,
        appState?.friends?.size,
        appState?.incoming?.size,
        appState?.outgoing?.size,
        appState?.stories?.map { it.id to it.public },
    ) {
        val result = repo.getProfile(userId)
        result.onSuccess {
            detail = it
            error = null
            loading = false
        }.onFailure {
            if (detail == null) {
                error = it.serverText()
                loading = false
            }
        }
    }

    fun addFriend() {
        scope.launch {
            repo.addFriend(userId)
                .onSuccess {
                    val suffix = if (repo.isDemo) " (demo)" else ""
                    snackbar.show("Friend request sent$suffix")
                }
                .onFailure { failure ->
                    snackbar.show(failure.serverText(), "Retry") { addFriend() }
                }
        }
    }

    fun acceptFriend() {
        scope.launch {
            repo.acceptFriend(userId)
                .onSuccess {
                    val suffix = if (repo.isDemo) " (demo)" else ""
                    snackbar.show("You and $displayName are friends$suffix")
                }
                .onFailure { failure ->
                    snackbar.show(failure.serverText(), "Retry") { acceptFriend() }
                }
        }
    }

    fun declineFriend() {
        scope.launch {
            repo.declineFriend(userId)
                .onSuccess {
                    val suffix = if (repo.isDemo) " (demo)" else ""
                    snackbar.show("Declined request from $displayName$suffix")
                }
                .onFailure { failure ->
                    snackbar.show(failure.serverText(), "Retry") { declineFriend() }
                }
        }
    }

    fun cancelRequest() {
        scope.launch {
            repo.removeFriend(userId)
                .onSuccess {
                    val suffix = if (repo.isDemo) " (demo)" else ""
                    snackbar.show("Request withdrawn$suffix")
                }
                .onFailure { failure ->
                    snackbar.show(failure.serverText(), "Retry") { cancelRequest() }
                }
        }
    }

    fun removeFriend() {
        scope.launch {
            repo.cancelFriend(userId)
                .onSuccess {
                    val suffix = if (repo.isDemo) " (demo)" else ""
                    snackbar.show("Removed $displayName from friends$suffix")
                }
                .onFailure { failure ->
                    snackbar.show(failure.serverText(), "Retry") { removeFriend() }
                }
        }
    }

    if (askBlock) BlockDialog(userId, displayName, onDismiss = { askBlock = false }, onBlocked = { navigator.backToTabs() })
    if (showReportSheet) {
        ReportSheet(
            title = "Report profile",
            submitting = reportingProfile,
            onSubmit = { reason ->
                reportingProfile = true
                scope.launch {
                    repo.reportProfile(userId, reason)
                        .onSuccess {
                            reportingProfile = false
                            showReportSheet = false
                            snackbar.show("Report sent")
                        }
                        .onFailure { failure ->
                            reportingProfile = false
                            snackbar.show(failure.serverText())
                        }
                }
            },
            onDismiss = { if (!reportingProfile) showReportSheet = false },
        )
    }
    if (showRemoveDialog) {
        ConfirmDialog(
            title = "Remove friend?",
            body = "This removes $displayName from your friends.",
            confirm = "Remove",
            destructive = true,
            onConfirm = {
                showRemoveDialog = false
                removeFriend()
            },
            onDismiss = { showRemoveDialog = false },
        )
    }

    val currentSync = sync
    val uiState = when {
        detail != null -> ProfileUiState(
            userId = userId,
            me = me,
            detail = detail,
            appState = appState,
            hasAvatar = repo.avatarModel(detail!!.profile.id, detail!!.profile.revision) != null,
            sync = currentSync,
            isDemo = repo.isDemo,
            isTab = isTab,
        )
        error != null -> ProfileUiState(
            userId = userId,
            me = me,
            error = error,
            sync = currentSync,
            isDemo = repo.isDemo,
            isTab = isTab,
        )
        loading -> ProfileUiState(
            userId = userId,
            me = me,
            loading = true,
            sync = currentSync,
            isDemo = repo.isDemo,
            isTab = isTab,
        )
        else -> ProfileUiState(
            userId = userId,
            me = me,
            loading = true,
            sync = currentSync,
            isDemo = repo.isDemo,
            isTab = isTab,
        )
    }

    ProfileContent(
        state = uiState.copy(isCard = isCard),
        onBack = { navigator.back() },
        onRetry = {
            reloadKey++
            scope.launch { repo.refresh() }
        },
        onEdit = { navigator.go(Route.EditProfile) },
        onShare = { shareProfile(context, detail?.profile ?: me) },
        onMessage = {
            scope.launch {
                repo.createRoom(listOf(userId))
                    .onSuccess { navigator.go(Route.Chat(it)) }
                    .onFailure { snackbar.show(it.serverText()) }
            }
        },
        onAddFriend = { addFriend() },
        onAcceptFriend = { acceptFriend() },
        onDeclineFriend = { declineFriend() },
        onCancelRequest = { cancelRequest() },
        onRemoveFriend = { removeFriend() },
        onFindFriends = { navigator.go(Route.FindFriends) },
        onMention = { id -> if (id != userId) navigator.go(Route.Profile(id)) },
        onStory = { storyId ->
            val sourceKey = "profile-stories-$userId"
            StoryViewerSource.put(sourceKey, detail?.stories.orEmpty())
            navigator.go(Route.StoryViewer(authorId = userId, storyId = storyId, source = sourceKey))
        },
        onPinnedStory = { storyId ->
            val sourceKey = "profile-pins-$userId"
            StoryViewerSource.put(sourceKey, detail?.pins.orEmpty())
            navigator.go(Route.StoryViewer(authorId = userId, storyId = storyId, source = sourceKey))
        },
        onReport = {
            if (appState?.canReportProfiles == false) {
                snackbar.show("Profile reporting isn't available right now.")
            } else {
                showReportSheet = true
            }
        },
        onBlock = { askBlock = true },
    )
}

private fun shareProfile(context: Context, profile: UserProfile?) {
    if (profile == null) return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, profileShareText(profile))
    }
    context.startActivity(Intent.createChooser(intent, "Share profile").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProfileContent(
    state: ProfileUiState,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onEdit: () -> Unit = {},
    onShare: () -> Unit = {},
    onMessage: () -> Unit = {},
    onAddFriend: () -> Unit = {},
    onAcceptFriend: () -> Unit = {},
    onDeclineFriend: () -> Unit = {},
    onCancelRequest: () -> Unit = {},
    onRemoveFriend: () -> Unit = {},
    onFindFriends: () -> Unit = {},
    onMention: (String) -> Unit = {},
    onStory: (String) -> Unit = {},
    onPinnedStory: (String) -> Unit = onStory,
    onReport: () -> Unit = {},
    onBlock: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val profile = state.detail?.profile
    Box(modifier = Modifier.fillMaxSize().background(scheme.surface)) {
        when {
            state.loading && profile == null -> CenterLoading(modifier = Modifier.fillMaxSize())
            profile == null -> Column(modifier = Modifier.fillMaxSize()) {
                OfflineBanner(sync = state.sync, onRetry = onRetry)
                EmptyState(
                    icon = R.drawable.ic_error,
                    shape = MaterialShapes.SoftBurst,
                    title = "Couldn't load this profile",
                    body = state.error?.takeIf { it.isNotBlank() } ?: "Check your connection and try again.",
                    button = "Try again",
                    onButton = onRetry,
                    isError = true,
                )
            }
            else -> ProfileBody(
                state = state,
                profile = profile,
                onBack = onBack,
                onRetry = onRetry,
                onEdit = onEdit,
                onShare = onShare,
                onMessage = onMessage,
                onAddFriend = onAddFriend,
                onAcceptFriend = onAcceptFriend,
                onDeclineFriend = onDeclineFriend,
                onCancelRequest = onCancelRequest,
                onRemoveFriend = onRemoveFriend,
                onFindFriends = onFindFriends,
                onMention = onMention,
                onStory = onStory,
                onPinnedStory = onPinnedStory,
                onReport = onReport,
                onBlock = onBlock,
            )
        }
    }
}

@Composable
private fun ProfileBody(
    state: ProfileUiState,
    profile: UserProfile,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onMessage: () -> Unit,
    onAddFriend: () -> Unit,
    onAcceptFriend: () -> Unit,
    onDeclineFriend: () -> Unit,
    onCancelRequest: () -> Unit,
    onRemoveFriend: () -> Unit,
    onFindFriends: () -> Unit,
    onMention: (String) -> Unit,
    onStory: (String) -> Unit,
    onPinnedStory: (String) -> Unit = onStory,
    onReport: () -> Unit,
    onBlock: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val relation = friendRelation(profile.id, state.me?.id, state.appState)
    val self = relation == FriendRelation.Self
    val detail = state.detail
    var friendsMenuOpen by remember { mutableStateOf(false) }
    var showRemove by remember { mutableStateOf(false) }
    if (showRemove) {
        ConfirmDialog(
            title = "Remove friend?",
            body = "This removes ${profile.name} from your friends.",
            confirm = "Remove",
            destructive = true,
            onConfirm = {
                showRemove = false
                onRemoveFriend()
            },
            onDismiss = { showRemove = false },
        )
    }
    val showBar by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 180
        }
    }
    val parallax = if (listState.firstVisibleItemIndex == 0) {
        listState.firstVisibleItemScrollOffset.toFloat()
    } else {
        0f
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = profileBottomPadding(
                    isTab = state.isTab && !LocalAppLayout.current.rail,
                    navigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
            ),
        ) {
            item {
                ProfileHeader(
                    state = state,
                    profile = profile,
                    relation = relation,
                    self = self,
                    parallax = parallax,
                    covered = showBar,
                    onBack = onBack,
                    onShare = onShare,
                    onEdit = onEdit,
                    onMessage = onMessage,
                    onAddFriend = onAddFriend,
                    onAcceptFriend = onAcceptFriend,
                    onCancelRequest = onCancelRequest,
                    onRemoveFriend = onRemoveFriend,
                    onReport = onReport,
                    onBlock = onBlock,
                )
            }
            item {
                OfflineBanner(sync = state.sync, onRetry = onRetry)
            }
            val friendCount = detail?.friendCount
            if (friendCount != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (self) Modifier.clickable(onClick = onFindFriends) else Modifier)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_group),
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (friendCount == 1) "1 friend" else "$friendCount friends",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    ProfileButtons(
                        relation = relation,
                        self = self,
                        canMessage = profile.canMessage != false && state.detail?.canMessage != false,
                        friendsMenuOpen = friendsMenuOpen,
                        onFriendsMenu = { friendsMenuOpen = it },
                        onEdit = onEdit,
                        onMessage = onMessage,
                        onAddFriend = onAddFriend,
                        onAcceptFriend = onAcceptFriend,
                        onDeclineFriend = onDeclineFriend,
                        onCancelRequest = onCancelRequest,
                        onRemove = { showRemove = true },
                    )
                }
            }
            val bio = detail?.bio
            if (!bio.isNullOrBlank()) {
                item {
                    Text(
                        text = bioWithLinks(bio, detail.bioMentions, scheme.primary, onMention),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            val stories = detail?.stories.orEmpty()
            if (stories.isNotEmpty()) {
                item { SectionHeader(title = "Active stories") }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(stories, key = { it.id }) { story ->
                            StoryThumb(
                                story = story,
                                onClick = { onStory(story.id) },
                            )
                        }
                    }
                }
            }
            item { SectionHeader(title = "Pinned stories") }
            val pins = detail?.pins.orEmpty()
            if (pins.isEmpty()) {
                item {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_keep),
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "No pinned stories yet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(pins.chunked(3)) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { story ->
                            StoryThumb(story = story, onClick = { onPinnedStory(story.id) })
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
        AnimatedVisibility(
            visible = showBar,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            Surface(color = scheme.surface, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (state.isCard) Modifier else Modifier.statusBarsPadding())
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val cross = state.isCard || LocalPaneBack.current == PaneBack.Close
                    if (state.isCard || !self && LocalPaneBack.current != PaneBack.Hidden) {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) {
                            Icon(
                                painter = painterResource(if (cross) R.drawable.ic_close else R.drawable.ic_arrow_back),
                                contentDescription = if (cross) "Close" else "Back",
                            )
                        }
                    } else {
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onShare) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = "Share profile",
                        )
                    }
                }
            }
        }
    }
}

/** Never reached on phones. On a tablet the photo would otherwise push everything else off the screen. */
private val MAX_HEADER_HEIGHT = 480.dp

@Composable
private fun ProfileHeader(
    state: ProfileUiState,
    profile: UserProfile,
    relation: FriendRelation,
    self: Boolean,
    parallax: Float,
    covered: Boolean,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onMessage: () -> Unit,
    onAddFriend: () -> Unit,
    onAcceptFriend: () -> Unit,
    onCancelRequest: () -> Unit,
    onRemoveFriend: () -> Unit,
    onReport: () -> Unit,
    onBlock: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val fontScale = textScale()
    val density = LocalDensity.current
    var contentHeightPx by remember { mutableStateOf(0) }
    val contentHeight = with(density) { contentHeightPx.toDp() }
    val model = if (state.hasAvatar) LocalRepo.current.avatarModel(profile.id, profile.revision) else null
    val hasPhoto = model != null
    var menuOpen by remember { mutableStateOf(false) }
    var friendsMenuOpen by remember { mutableStateOf(false) }
    var showRemove by remember { mutableStateOf(false) }
    var photo by remember(model) { mutableStateOf<Image?>(null) }
    val tone by produceState<PhotoTone?>(null, photo) { value = photo?.let { PhotoTone.of(it) } }

    if (showRemove) {
        ConfirmDialog(
            title = "Remove friend?",
            body = "This removes ${profile.name} from your friends.",
            confirm = "Remove",
            destructive = true,
            onConfirm = {
                showRemove = false
                onRemoveFriend()
            },
            onDismiss = { showRemove = false },
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds(),
    ) {
        val headerHeight = if (model != null) (maxWidth * 1.05f).coerceAtMost(MAX_HEADER_HEIGHT) else 280.dp
        // Black or white status bar icons, whichever reads better on the part of the photo behind them right now. Once the title bar
        // covers the photo they follow the theme like everywhere else.
        val headerPx = with(density) { headerHeight.toPx() }
        val statusBarPx = WindowInsets.statusBars.getTop(density).toFloat()
        if (!state.isCard && !LocalBesideOthers.current && LocalPageOnTop.current && !covered && parallax < headerPx - statusBarPx) {
            SystemBarIcons(whiteStatus = whiteStatusIconsOverHeader(tone, if (state.hasAvatar && model != null) scheme.surfaceContainerHigh else scheme.secondaryContainer, scheme.surface, parallax, statusBarPx, headerPx))
        }
        val bottomScrimHeight = if (hasPhoto) {
            contentHeight + 16.dp + ProfileBottomScrim.FADE_ABOVE_CONTENT
        } else {
            headerHeight * 0.45f
        }
        val bottomScrimNameStop = if (hasPhoto && bottomScrimHeight > 0.dp) {
            (ProfileBottomScrim.FADE_ABOVE_CONTENT / bottomScrimHeight).coerceIn(0f, 1f)
        } else {
            1f
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(headerHeight),
        ) {
            FadingImage(
                model = model,
                contentDescription = "${profile.name}'s profile photo",
                onSuccess = { photo = it },
                modifier = Modifier.fillMaxSize(),
                imageModifier = Modifier.graphicsLayer {
                    translationY = parallax * 0.5f
                    scaleX = 1.12f
                    scaleY = 1.12f
                },
                fallback = {
                    Box(
                        modifier = Modifier.fillMaxSize().background(scheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = initials(profile.name).take(1),
                            style = MaterialTheme.typography.displayLargeEmphasized.copy(
                                fontSize = 160.sp,
                                lineHeight = 176.sp,
                            ),
                            color = scheme.onSecondaryContainer,
                        )
                    }
                },
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bottomScrimHeight)
                    .background(
                        if (hasPhoto) {
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                bottomScrimNameStop to scheme.surface.copy(alpha = ProfileBottomScrim.ALPHA_AT_NAME_TOP),
                                1f to scheme.surface,
                            )
                        } else {
                            Brush.verticalGradient(listOf(Color.Transparent, scheme.surface))
                        },
                    ),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .then(if (state.isCard) Modifier.padding(top = 8.dp) else Modifier.statusBarsPadding())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pane = LocalPaneBack.current
                if (!state.isTab && (state.isCard || pane != PaneBack.Hidden)) {
                    if (state.isCard || pane == PaneBack.Close) MediaIconButton(R.drawable.ic_close, "Close", onBack) else MediaIconButton(R.drawable.ic_arrow_back, "Back", onBack)
                }
                if (state.isDemo) DemoChip(Modifier.padding(start = 8.dp), media = true)
                Spacer(Modifier.weight(1f))
                MediaIconButton(R.drawable.ic_share, "Share profile", onShare)
                if (!self) {
                    Spacer(Modifier.width(8.dp))
                    Box {
                        MediaIconButton(
                            R.drawable.ic_more_vert,
                            "More options",
                            onClick = { menuOpen = true },
                        )
                        ApolloMenuPopup(
                            expanded = menuOpen,
                            onDismiss = { menuOpen = false },
                            groups = listOf(
                                listOf(
                                    ApolloMenuItem(
                                        label = "Report profile",
                                        onClick = onReport,
                                        icon = R.drawable.ic_flag,
                                        destructive = true,
                                    ),
                                    ApolloMenuItem(
                                        label = "Block",
                                        onClick = onBlock,
                                        icon = R.drawable.ic_block,
                                        destructive = true,
                                    ),
                                ),
                            ),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .onSizeChanged { contentHeightPx = it.height },
            ) {
                val nameBlock: @Composable () -> Unit = {
                    Column {
                        NameWithBadge(
                            name = profile.name,
                            style = MaterialTheme.typography.headlineMediumEmphasized.copy(color = scheme.onSurface),
                            verified = profile.verified == true,
                        )
                        Text(
                            text = buildString {
                                append("@${profile.username}")
                                profile.age?.let { append(" · $it") }
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                nameBlock()
            }
        }
    }
}

@Composable
private fun ProfileButtons(
    relation: FriendRelation,
    self: Boolean,
    canMessage: Boolean,
    friendsMenuOpen: Boolean,
    onFriendsMenu: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onMessage: () -> Unit,
    onAddFriend: () -> Unit,
    onAcceptFriend: () -> Unit,
    onDeclineFriend: () -> Unit,
    onCancelRequest: () -> Unit,
    onRemove: () -> Unit,
) {
    val reduced = reducedMotion()
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = if (self) null else relation,
        transitionSpec = {
            if (reduced) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn(motion.fastEffectsSpec()) + scaleIn(initialScale = 0.95f, animationSpec = motion.fastSpatialSpec())) togetherWith
                    fadeOut(motion.fastEffectsSpec())
            }
        },
        label = "profileRelationButtons",
    ) { targetRelation ->
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            targetRelation == null -> {
                Button(shapes = ButtonDefaults.shapes(), onClick = onEdit, modifier = Modifier.weight(1f)) { Text("Edit") }
            }
            targetRelation == FriendRelation.Friend -> {
                Box(Modifier.weight(1f)) {
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { onFriendsMenu(true) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Friends")
                    }
                    ApolloMenuPopup(
                        expanded = friendsMenuOpen,
                        onDismiss = { onFriendsMenu(false) },
                        groups = listOf(
                            listOf(
                                ApolloMenuItem(
                                    label = "Remove friend",
                                    onClick = onRemove,
                                    destructive = true,
                                ),
                            ),
                        ),
                    )
                }
                if (canMessage) {
                    Button(shapes = ButtonDefaults.shapes(), onClick = onMessage, modifier = Modifier.weight(1f)) { Text("Message") }
                }
            }
            targetRelation == FriendRelation.Incoming -> {
                Button(shapes = ButtonDefaults.shapes(), onClick = onAcceptFriend, modifier = Modifier.weight(1f)) { Text("Accept") }
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onDeclineFriend, modifier = Modifier.weight(1f)) { Text("Decline") }
            }
            targetRelation == FriendRelation.Outgoing -> {
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onCancelRequest, modifier = Modifier.weight(1f)) { Text("Requested") }
            }
            else -> {
                Button(shapes = ButtonDefaults.shapes(), onClick = onAddFriend, modifier = Modifier.weight(1f)) { Text("Add friend") }
            }
        }
    }
    }
}

private fun bioWithLinks(
    bio: String,
    mentions: List<dev.blahaj.apollo.client.UserMention>,
    linkColor: Color,
    onMention: (String) -> Unit,
): AnnotatedString {
    val byHandle = mentions.associateBy { it.username.lowercase() }
    val regex = Regex("@([A-Za-z0-9_.]+)")
    return buildAnnotatedString {
        var index = 0
        for (match in regex.findAll(bio)) {
            if (match.range.first > index) append(bio.substring(index, match.range.first))
            val handle = match.groupValues[1].trimEnd('.')
            val mention = byHandle[handle.lowercase()]
            if (mention != null) {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "mention-${mention.id}",
                        styles = TextLinkStyles(style = SpanStyle(color = linkColor)),
                        linkInteractionListener = { onMention(mention.id) },
                    ),
                ) { append(bio.substring(match.range.first, match.range.first + 1 + handle.length)) }
                val dotLength = match.value.length - (1 + handle.length)
                if (dotLength > 0) append(match.value.takeLast(dotLength))
            } else {
                append(match.value)
            }
            index = match.range.last + 1
        }
        if (index < bio.length) append(bio.substring(index))
    }
}

/** Bottom list padding for the profile screen: toolbar clearance when it is a tab root, plus the navigation-bar inset once. */
internal fun profileBottomPadding(isTab: Boolean, navigationBarInset: Dp): Dp =
    (if (isTab) Space.toolbarClearance else 32.dp) + navigationBarInset

/**
 * Whether the status bar needs white icons over the profile header once it is scrolled by [scrolled] pixels.
 * The photo moves up at half speed and is drawn 1.12 times its frame, which decides what part of it is behind the status bar.
 */
internal fun whiteStatusIconsOverHeader(
    photo: PhotoTone?,
    placeholder: Color,
    surface: Color,
    scrolled: Float,
    statusBar: Float,
    header: Float,
): Boolean {
    if (photo == null) return whiteIconsOver(placeholder)
    fun photoY(y: Float) = ((y + scrolled * 0.5f) / header - 0.5f) / 1.12f + 0.5f
    val brightness = photo.luminance(photoY(0f), photoY(statusBar))
    // The bottom of the header fades into the page.
    val faded = ((scrolled + statusBar / 2f) / header * 2f - 1f).coerceIn(0f, 1f)
    return whiteIconsOver(brightness * (1f - faded) + surface.luminance() * faded)
}

/** Bottom scrim over the profile photo: holds enough alpha behind the name for 4.5:1 on white and black photos. */
internal object ProfileBottomScrim {
    const val ALPHA_AT_NAME_TOP = 0.72f
    val FADE_ABOVE_CONTENT = 96.dp
}
