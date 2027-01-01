package dev.blahaj.apollo.ui.home

import androidx.compose.ui.graphics.Color
import dev.blahaj.apollo.ui.theme.pageBackground
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import dev.blahaj.apollo.ui.nav.LocalOpenPage
import dev.blahaj.apollo.ui.nav.toolbarClearance
import dev.blahaj.apollo.ui.theme.reducedMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.StoryFilter
import dev.blahaj.apollo.data.StorySort
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.RoomAvatar
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.UnreadDot
import dev.blahaj.apollo.ui.components.SkeletonRows
import dev.blahaj.apollo.ui.components.StoryRingTile
import dev.blahaj.apollo.ui.chat.BlockDialog
import dev.blahaj.apollo.ui.chat.ClearChatDialog
import dev.blahaj.apollo.ui.chat.NotificationsSheet
import dev.blahaj.apollo.ui.events.ApolloMenuItem
import dev.blahaj.apollo.ui.events.ApolloMenuPopup
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.zoomOrigin
import dev.blahaj.apollo.ui.notes.NoteComposerController
import dev.blahaj.apollo.ui.notes.NoteNewSheet
import dev.blahaj.apollo.ui.notes.NoteViewSheet
import dev.blahaj.apollo.ui.stories.OwnStoryMenuHost
import dev.blahaj.apollo.ui.theme.Space
import dev.blahaj.apollo.ui.theme.WordmarkStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(listState: LazyListState = rememberLazyListState()) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    var showBlastSheet by remember { mutableStateOf(false) }
    var sendingBlast by remember { mutableStateOf(false) }
    val unsupported = LocalUnsupported.current
    val scope = rememberCoroutineScope()
    val me by repo.me.collectAsStateWithLifecycle()
    val state by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    val now = rememberNow()
    val noteComposer = remember(repo) { NoteComposerController.shared.also { it.bind(repo) } }
    val noteComposerState by noteComposer.state.collectAsStateWithLifecycle()

    var filter by rememberSaveable { mutableStateOf(StoryFilter.All) }
    var sort by rememberSaveable { mutableStateOf(StorySort.Recent) }
    var filterMenuOpen by rememberSaveable { mutableStateOf(false) }
    // What was chosen from a chat's menu, with the row as it was then.
    var chatAction by remember { mutableStateOf<Pair<ChatRowAction, HomeRow>?>(null) }
    var storyMenuOpen by remember { mutableStateOf(false) }
    // Kept while its dialogs are open, also when a sync reorders or drops the story.
    var menuStory by remember { mutableStateOf<Story?>(null) }
    var noteToView by rememberSaveable { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var closeJob by remember { mutableStateOf<Job?>(null) }
    val refresh: () -> Unit = {
        if (!refreshing) {
            refreshing = true
            scope.launch {
                try {
                    repo.refresh()
                } finally {
                    refreshing = false
                }
            }
        }
    }

    fun closeMenuSoon() {
        closeJob?.cancel()
        closeJob = scope.launch {
            delay(250)
            filterMenuOpen = false
        }
    }

    val ownNote = state?.notes?.firstOrNull { it.owner == me?.id }
    val loading = state == null && sync is SyncStatus.Loading
    val loadError = if (state == null) {
        when (val s = sync) {
            is SyncStatus.Error -> s.message
            is SyncStatus.Offline -> "Check your connection and try again."
            else -> null
        }
    } else {
        null
    }

    HomeContent(
        me = me,
        friends = state?.friends.orEmpty(),
        rooms = state?.rooms.orEmpty(),
        stories = state?.stories.orEmpty(),
        notes = state?.notes.orEmpty(),
        unseenNotifications = state?.unseenNotifications ?: 0,
        sync = sync,
        now = now,
        loading = loading,
        loadError = loadError,
        refreshing = refreshing,
        filter = filter,
        sort = sort,
        filterMenuOpen = filterMenuOpen,
        isDemo = repo.isDemo,
        listState = listState,
        onFilterChange = {
            filter = it
            closeMenuSoon()
        },
        onSortChange = {
            sort = it
            closeMenuSoon()
        },
        onFilterMenuOpenChange = { open ->
            closeJob?.cancel()
            filterMenuOpen = open
        },
        onStoryClick = { tile ->
            val storyId = tile.openStoryId ?: tile.story?.id
            when {
                storyId != null -> navigator.go(
                    Route.StoryViewer(
                        authorId = if (tile.isMe) me?.id ?: tile.owner.id else tile.owner.id,
                        storyId = storyId,
                        source = "home",
                    ),
                )
                tile.isMe -> navigator.go(Route.Camera)
                tile.note != null -> noteToView = tile.note.id
            }
        },
        onNoteClick = { note -> noteToView = note.id },
        onOwnNoteClick = {
            if (ownNote != null) noteToView = ownNote.id else noteComposer.open()
        },
        onAddStory = { navigator.go(Route.Camera) },
        onChatClick = { room -> navigator.go(Route.Chat(room.id)) },
        onFriendClick = { profile ->
            scope.launch {
                repo.createRoom(listOf(profile.id)).fold(
                    onSuccess = { roomId -> navigator.go(Route.Chat(roomId)) },
                    onFailure = { snackbar.show(it.userMessage()) },
                )
            }
        },
        onChatMenu = { action, row ->
            val room = row.room
            when (action) {
                ChatRowAction.ViewProfile -> row.profile?.let { navigator.go(Route.Profile(it.id)) }
                ChatRowAction.GroupDetails -> room?.let { navigator.go(Route.GroupDetails(it.id)) }
                ChatRowAction.Pin -> room?.let {
                    scope.launch { repo.setChatPinned(it.id, !row.pinned).onFailure { error -> snackbar.show(error.userMessage()) } }
                }
                ChatRowAction.MarkUnread -> room?.let {
                    scope.launch { repo.setChatUnread(it.id, !row.unread).onFailure { error -> snackbar.show(error.userMessage()) } }
                }
                ChatRowAction.Notifications, ChatRowAction.ClearChat, ChatRowAction.Block -> chatAction = action to row
            }
        },
        onOwnStoryLongPress = { story ->
            menuStory = story
            storyMenuOpen = true
        },
        ownStoryMenu = {
            menuStory?.let { story ->
                val current = state?.stories?.firstOrNull { it.id == story.id } ?: story
                OwnStoryMenuHost(current, storyMenuOpen, scope, onDismiss = { storyMenuOpen = false })
            }
        },
        onBlast = { showBlastSheet = true },
        onSettings = { navigator.go(Route.Settings) },
        onNotifications = { navigator.go(Route.Notifications) },
        onLeaveNote = {
            filterMenuOpen = false
            noteComposer.open()
        },
        onFindFriends = { navigator.go(Route.FindFriends) },
        onRetry = refresh,
    )

    chatAction?.let { (action, row) ->
        val done = { chatAction = null }
        val room = state?.rooms?.firstOrNull { it.id == row.room?.id }
        when (action) {
            ChatRowAction.Notifications -> room?.let { NotificationsSheet(it, me, state?.friends.orEmpty(), now, onDismiss = done) }
            ChatRowAction.ClearChat -> room?.let { ClearChatDialog(it, row.title, onDismiss = done) }
            ChatRowAction.Block -> row.profile?.let { BlockDialog(it.id, it.name, onDismiss = done) }
            else -> Unit
        }
    }
    noteToView?.let { id ->
        NoteViewSheet(
            noteId = id,
            onDismiss = { noteToView = null },
            onOpenChat = { roomId ->
                noteToView = null
                navigator.go(Route.Chat(roomId))
            },
        )
    }
    if (showBlastSheet) {
        BlastSheet(
            friends = state?.friends.orEmpty(),
            blastStatus = state?.blast,
            nowSeconds = now,
            sending = sendingBlast,
            onSend = { text, recipients ->
                sendingBlast = true
                scope.launch {
                    repo.sendBlast(text, recipients)
                        .onSuccess {
                            sendingBlast = false
                            showBlastSheet = false
                            snackbar.show("Blast sent")
                        }
                        .onFailure { err ->
                            sendingBlast = false
                            snackbar.show(err.userMessage())
                        }
                }
            },
            onDismiss = { if (!sendingBlast) showBlastSheet = false },
        )
    }
    if (noteComposerState.open) {
        NoteNewSheet(
            existingNote = ownNote,
            state = noteComposerState,
            onTextChange = noteComposer::onTextChange,
            onShare = { existing -> noteComposer.submit(repo, existing, snackbar) },
            onDismiss = { noteComposer.dismiss() },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeContent(
    me: UserProfile?,
    friends: List<UserProfile>,
    rooms: List<Room>,
    stories: List<Story>,
    notes: List<Note>,
    sync: SyncStatus,
    now: Long,
    loading: Boolean = false,
    loadError: String? = null,
    refreshing: Boolean = false,
    unseenNotifications: Int = 0,
    filter: StoryFilter = StoryFilter.All,
    sort: StorySort = StorySort.Recent,
    filterMenuOpen: Boolean = false,
    isDemo: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    onFilterChange: (StoryFilter) -> Unit = {},
    onSortChange: (StorySort) -> Unit = {},
    onFilterMenuOpenChange: (Boolean) -> Unit = {},
    onStoryClick: (HomeTile) -> Unit = {},
    onNoteClick: (Note) -> Unit = {},
    onOwnNoteClick: () -> Unit = {},
    onAddStory: () -> Unit = {},
    onChatClick: (Room) -> Unit = {},
    onFriendClick: (UserProfile) -> Unit = {},
    onChatMenu: (ChatRowAction, HomeRow) -> Unit = { _, _ -> },
    onOwnStoryLongPress: (Story) -> Unit = {},
    /** Opens at your own story. */
    ownStoryMenu: @Composable () -> Unit = {},
    onBlast: () -> Unit = {},
    onSettings: () -> Unit = {},
    onNotifications: () -> Unit = {},
    onLeaveNote: () -> Unit = {},
    onFindFriends: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val rows = remember(rooms, friends, me, now) { homeChatRows(rooms, friends, me, now) }
    val ownTile = remember(me, stories, notes) { ownHomeTile(me, stories, notes) }
    val otherTiles = remember(stories, notes, friends, me, filter, sort) {
        homeOtherTiles(stories, notes, friends, me?.id, filter, sort)
    }
    val scrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }
    val barColor by animateColorAsState(
        targetValue = if (scrolled) scheme.surfaceContainer else scheme.surface,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "homeBarColor",
    )
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val layoutDirection = LocalLayoutDirection.current
    val pullState = rememberPullToRefreshState()
    val hasAnyStory = ownTile != null || otherTiles.isNotEmpty()
    val hasStoryContent = stories.isNotEmpty() || notes.isNotEmpty()

    Scaffold(
        modifier = Modifier.fillMaxSize().pageBackground(),
        containerColor = Color.Transparent,
        contentColor = scheme.onSurface,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "apollo",
                            style = WordmarkStyle,
                            // Half of a small foldable is too narrow for the full size.
                            autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = WordmarkStyle.fontSize),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isDemo) {
                            DemoChip(modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onBlast, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            painter = painterResource(R.drawable.ic_campaign),
                            contentDescription = "Send a Blast",
                        )
                    }
                    IconButton(onClick = onSettings, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = "Settings",
                        )
                    }
                    IconButton(onClick = onNotifications, shapes = IconButtonDefaults.shapes()) {
                        BadgedBox(
                            badge = {
                                if (unseenNotifications > 0) {
                                    Badge {
                                        Text(
                                            text = if (unseenNotifications > 99) "99+" else unseenNotifications.toString(),
                                        )
                                    }
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_notifications),
                                contentDescription = if (unseenNotifications > 0) {
                                    "Notifications, $unseenNotifications unread"
                                } else {
                                    "Notifications"
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = barColor,
                    scrolledContainerColor = scheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDirection),
                ),
        ) {
            OfflineBanner(sync = sync, onRetry = onRetry)
            val homePhase = when {
                loading && stateEmpty(rooms, stories, notes) -> 0
                loadError != null && stateEmpty(rooms, stories, notes) -> 1
                else -> 2
            }
            val reduced = reducedMotion()
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = homePhase,
                transitionSpec = {
                    if (reduced) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                    }
                },
                label = "homeContentPhase",
                modifier = Modifier.fillMaxSize(),
            ) { phase ->
            when (phase) {
                0 -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SkeletonRows(count = 6)
                    }
                }
                1 -> {
                    EmptyState(
                        icon = R.drawable.ic_cloud_off,
                        shape = MaterialShapes.SoftBurst,
                        title = "Couldn't load chats",
                        body = loadError.orEmpty(),
                        button = "Try again",
                        onButton = onRetry,
                        isError = true,
                    )
                }
                else -> {
                    PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = onRetry,
                        state = pullState,
                        indicator = {
                            PullToRefreshDefaults.LoadingIndicator(
                                state = pullState,
                                isRefreshing = refreshing,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = PaddingValues(
                            bottom = toolbarClearance + navBottom,
                        ),
                    ) {
                        if (hasStoryContent) {
                            item(key = "stories-header") {
                                StoriesHeader(
                                    filter = filter,
                                    sort = sort,
                                    menuOpen = filterMenuOpen,
                                    onMenuOpenChange = onFilterMenuOpenChange,
                                    onFilterSelect = onFilterChange,
                                    onSortSelect = onSortChange,
                                    onLeaveNote = onLeaveNote,
                                )
                            }
                            item(key = "stories-row") {
                                if (!hasAnyStory && filter != StoryFilter.All) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "No public stories right now.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = scheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = { onFilterChange(StoryFilter.All) }, shapes = ButtonDefaults.shapes()) {
                                            Text("Show all")
                                        }
                                    }
                                } else {
                                    val tiles = listOfNotNull(ownTile) + otherTiles
                                    if (tiles.isNotEmpty()) {
                                        LazyRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(horizontal = 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            items(tiles, key = { it.key }) { tile ->
                                                Box {
                                                    StoryRingTile(
                                                        label = tile.label,
                                                        imageUserId = tile.owner.id,
                                                        state = tile.state,
                                                        note = tile.noteText,
                                                        isMe = tile.isMe,
                                                        onClick = { onStoryClick(tile) },
                                                        onLongClick = tile.story?.takeIf { tile.isMe }?.let { { onOwnStoryLongPress(it) } },
                                                        onNoteClick = if (tile.isMe) {
                                                            onOwnNoteClick
                                                        } else {
                                                            tile.note?.let { note -> { onNoteClick(note) } }
                                                        },
                                                        onAdd = onAddStory,
                                                        modifier = Modifier.zoomOrigin("story-${tile.owner.id}"),
                                                        revision = tile.owner.revision,
                                                    )
                                                    if (tile.isMe) ownStoryMenu()
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(16.dp))
                                }
                            }
                        }
                        if (rows.isEmpty()) {
                            item(key = "home-empty") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(460.dp),
                                ) {
                                    EmptyState(
                                        icon = R.drawable.ic_chat_bubble,
                                        shape = MaterialShapes.Cookie9Sided,
                                        title = "No chats yet",
                                        body = "Add a friend to start talking.",
                                        button = "Find friends",
                                        onButton = onFindFriends,
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                                HomeChatRow(
                                    row = row,
                                    index = index,
                                    count = rows.size,
                                    now = now,
                                    onChatClick = onChatClick,
                                    onFriendClick = onFriendClick,
                                    me = me,
                                    friends = friends,
                                    onMenu = { action -> onChatMenu(action, row) },
                                    modifier = Modifier
                                        .animateItem(
                                            fadeInSpec = if (reduced) null else motion.fastEffectsSpec(),
                                            placementSpec = if (reduced) null else motion.defaultSpatialSpec(),
                                            fadeOutSpec = if (reduced) null else motion.fastEffectsSpec(),
                                        )
                                        .padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                    }
                }
            }
            }
        }
    }
}

private fun stateEmpty(rooms: List<Room>, stories: List<Story>, notes: List<Note>): Boolean =
    rooms.isEmpty() && stories.isEmpty() && notes.isEmpty()

@Composable
private fun StoriesHeader(
    filter: StoryFilter,
    sort: StorySort,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onFilterSelect: (StoryFilter) -> Unit,
    onSortSelect: (StorySort) -> Unit,
    onLeaveNote: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Stories",
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        Box {
            IconButton(onClick = { onMenuOpenChange(!menuOpen) }, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    painter = painterResource(R.drawable.ic_filter_list),
                    contentDescription = "Filter stories",
                )
            }
            if (filter != StoryFilter.All || sort != StorySort.Recent) {
                Badge(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-10).dp, y = 10.dp),
                    containerColor = scheme.primary,
                )
            }
            DropdownMenuPopup(
                expanded = menuOpen,
                onDismissRequest = { onMenuOpenChange(false) },
                popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below),
            ) {
                HomeFilterMenuPanel(
                    filter = filter,
                    sort = sort,
                    onFilterSelect = onFilterSelect,
                    onSortSelect = onSortSelect,
                    onLeaveNote = onLeaveNote,
                )
            }
        }
    }
}

@Composable
fun HomeFilterMenuPanel(
    filter: StoryFilter,
    sort: StorySort,
    onFilterSelect: (StoryFilter) -> Unit,
    onSortSelect: (StorySort) -> Unit,
    onLeaveNote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    @Composable
    fun option(
        index: Int,
        count: Int,
        label: String,
        icon: Int,
        selected: Boolean,
        onClick: () -> Unit,
    ) {
        SelectableDropdownMenuItem(
            selected = selected,
            onClick = onClick,
            text = { Text(label) },
            shapes = MenuDefaults.itemShape(index, count),
            leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
            selectedLeadingIcon = { Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
        )
    }
    Column(modifier = modifier.widthIn(min = 220.dp, max = 280.dp)) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 3)) {
            option(0, 3, "All stories", R.drawable.ic_web_stories, filter == StoryFilter.All) {
                onFilterSelect(StoryFilter.All)
            }
            option(1, 3, "Friends only", R.drawable.ic_lock, filter == StoryFilter.FriendsOnly) {
                onFilterSelect(StoryFilter.FriendsOnly)
            }
            option(2, 3, "Public stories", R.drawable.ic_public, filter == StoryFilter.Public) {
                onFilterSelect(StoryFilter.Public)
            }
        }
        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 3)) {
            option(0, 2, "Popular", R.drawable.ic_local_fire_department, sort == StorySort.Popular) {
                onSortSelect(StorySort.Popular)
            }
            option(1, 2, "Recent", R.drawable.ic_schedule, sort == StorySort.Recent) {
                onSortSelect(StorySort.Recent)
            }
        }
        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(2, 3)) {
            DropdownMenuItem(
                onClick = onLeaveNote,
                text = { Text("Leave a note") },
                shape = MenuDefaults.itemShape(0, 1).shape,
                leadingIcon = {
                    Icon(painterResource(R.drawable.ic_chat_add_on), contentDescription = null)
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeChatRow(
    row: HomeRow,
    index: Int,
    count: Int,
    now: Long,
    onChatClick: (Room) -> Unit,
    onFriendClick: (UserProfile) -> Unit,
    me: UserProfile?,
    friends: List<UserProfile>,
    onMenu: (ChatRowAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember(row.key) { mutableStateOf(false) }
    Box(modifier = modifier.fillMaxWidth()) {
        val leading: @Composable () -> Unit = {
            when {
                row.isGroup && row.room != null -> RoomAvatar(row.room, me, friends, size = 56.dp)
                row.profile != null -> Avatar(
                    userId = row.profile.id,
                    name = row.profile.name,
                    size = 56.dp,
                    revision = row.profile.revision,
                    online = row.online,
                )
                else -> Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(scheme.secondaryContainer),
                )
            }
        }
        val trailing: @Composable () -> Unit = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                row.timeLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (row.pinned || row.muted || row.unread) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (row.pinned) {
                            Icon(
                                painterResource(R.drawable.ic_keep_filled),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        if (row.muted) {
                            Icon(
                                painterResource(R.drawable.ic_notifications_off),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        if (row.unread) UnreadDot()
                    }
                }
            }
        }
        SegItem(
            index = index,
            count = count,
            title = row.title,
            modifier = Modifier.semantics(mergeDescendants = true) {
                contentDescription = homeRowDescription(row, now)
            },
            supporting = row.supporting,
            leading = leading,
            trailing = trailing,
            onClick = {
                if (row.room != null) onChatClick(row.room) else row.profile?.let(onFriendClick)
            },
            onLongClick = { menuOpen = true },
            emphasized = row.unread,
            selected = row.room != null && row.room.id == (LocalOpenPage.current as? Route.Chat)?.roomId,
            verified = !row.isGroup && row.profile?.verified == true,
        )
        ApolloMenuPopup(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            groups = chatRowMenu(row).map { group ->
                group.map { (action, label, icon) ->
                    ApolloMenuItem(label, onClick = { onMenu(action) }, icon = icon, destructive = action.destructive)
                }
            },
        )
    }
}

/** Long press on a chat, in the iPhone app's order. */
enum class ChatRowAction(val destructive: Boolean = false) {
    ViewProfile,
    GroupDetails,
    Pin,
    Notifications,
    MarkUnread,
    ClearChat(destructive = true),
    Block(destructive = true),
}

internal fun chatRowMenu(row: HomeRow): List<List<Triple<ChatRowAction, String, Int>>> {
    val about = when {
        row.isGroup -> Triple(ChatRowAction.GroupDetails, "Group details", R.drawable.ic_group)
        row.profile != null -> Triple(ChatRowAction.ViewProfile, "View profile", R.drawable.ic_person)
        else -> null
    }
    if (row.room == null) return listOf(listOfNotNull(about))
    val main = listOfNotNull(
        about,
        Triple(ChatRowAction.Pin, if (row.pinned) "Unpin" else "Pin", if (row.pinned) R.drawable.ic_keep_filled else R.drawable.ic_keep),
        Triple(ChatRowAction.Notifications, "Notifications", if (row.muted) R.drawable.ic_notifications_off else R.drawable.ic_notifications),
        when {
            row.room.messages.isEmpty() -> null
            row.unread -> Triple(ChatRowAction.MarkUnread, "Mark as read", R.drawable.ic_mark_chat_read)
            else -> Triple(ChatRowAction.MarkUnread, "Mark as unread", R.drawable.ic_mark_chat_unread)
        },
    )
    val last = listOfNotNull(
        Triple(ChatRowAction.ClearChat, "Clear chat", R.drawable.ic_delete).takeIf { row.room.messages.isNotEmpty() },
        Triple(ChatRowAction.Block, "Block user", R.drawable.ic_block).takeIf { !row.isGroup && row.profile != null },
    )
    return listOf(main, last).filter { it.isNotEmpty() }
}
