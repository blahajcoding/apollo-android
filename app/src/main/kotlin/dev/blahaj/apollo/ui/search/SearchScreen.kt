package dev.blahaj.apollo.ui.search

import dev.blahaj.apollo.ui.theme.textScale
import androidx.compose.ui.graphics.Color
import dev.blahaj.apollo.ui.theme.pageBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import dev.blahaj.apollo.ui.nav.pageInset
import dev.blahaj.apollo.ui.nav.pagePadding
import dev.blahaj.apollo.ui.nav.toolbarClearance
import dev.blahaj.apollo.ui.theme.reducedMotion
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.chat.JoinGroupSheet
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.DiscoverPerson
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.data.relativeTime
import dev.blahaj.apollo.data.roomPreview
import dev.blahaj.apollo.data.roomTitle
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.BarAction
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.Choice
import dev.blahaj.apollo.ui.components.ConnectedChoice
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SearchField
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.UnreadDot
import dev.blahaj.apollo.ui.events.serverText
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.theme.Space
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class SearchUiState(
    val me: UserProfile? = null,
    val state: AppState? = null,
    val mode: SearchMode = SearchMode.All,
    val query: String = "",
    val suggestions: List<DiscoverPerson> = emptyList(),
    val discover: List<DiscoverPerson> = emptyList(),
    val findResult: UserProfile? = null,
    val discovering: Boolean = false,
    val hiddenRequests: Set<String> = emptySet(),
    val requestedIds: Set<String> = emptySet(),
    val loading: Boolean = false,
    val error: String? = null,
    val sync: SyncStatus = SyncStatus.Idle,
    val isDemo: Boolean = false,
)

@Composable
fun SearchScreen(listState: LazyListState = rememberLazyListState()) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val state by repo.state.collectAsStateWithLifecycle()
    val me by repo.me.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var query by rememberSaveable { mutableStateOf("") }
    var modeOrdinal by rememberSaveable { mutableIntStateOf(0) }
    val mode = SearchMode.entries.getOrElse(modeOrdinal) { SearchMode.All }
    var hiddenRequests by remember { mutableStateOf(setOf<String>()) }
    var optimisticRequests by remember { mutableStateOf(setOf<String>()) }
    var cancelledRequests by remember { mutableStateOf(setOf<String>()) }
    var suggestions by remember { mutableStateOf<List<DiscoverPerson>>(emptyList()) }
    var discover by remember { mutableStateOf<List<DiscoverPerson>>(emptyList()) }
    var findResult by remember { mutableStateOf<UserProfile?>(null) }
    var discovering by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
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

    val queryFlow = remember { MutableStateFlow("") }
    LaunchedEffect(query) { queryFlow.value = query }
    LaunchedEffect(repo) { if (repo.state.value == null) repo.refresh() }

    val appState = state
    LaunchedEffect(repo, appState?.friends?.size, appState?.incoming?.size, appState?.outgoing?.size) {
        repo.discoverUsers().onSuccess { suggestions = it.people }
    }
    LaunchedEffect(repo) {
        debouncedQueries(queryFlow).collectLatest { raw ->
            val q = raw.trim()
            if (q.isEmpty()) {
                discover = emptyList()
                findResult = null
                discovering = false
                return@collectLatest
            }
            discovering = true
            val handle = q.removePrefix("@")
            val found = if (q.startsWith("@") && handle.isNotEmpty()) repo.findUser(handle).getOrNull() else null
            val people = repo.discoverUsers(if (q.startsWith("@")) handle else q).getOrNull()?.people.orEmpty()
            discover = people
            findResult = found
            discovering = false
        }
    }

    fun accept(person: UserProfile) {
        scope.launch {
            acceptFriendWithRollback(
                repo = repo,
                userId = person.id,
                onApply = { hiddenRequests = hiddenRequests + person.id },
                onRollback = { hiddenRequests = hiddenRequests - person.id },
            ).onSuccess {
                val suffix = if (repo.isDemo) " (demo)" else ""
                snackbar.show("You and ${person.name} are friends$suffix")
            }.onFailure { error ->
                snackbar.show(error.serverText(), "Retry") { accept(person) }
            }
        }
    }

    fun decline(person: UserProfile) {
        scope.launch {
            declineFriendWithRollback(
                repo = repo,
                userId = person.id,
                onApply = { hiddenRequests = hiddenRequests + person.id },
                onRollback = { hiddenRequests = hiddenRequests - person.id },
            ).onFailure { error ->
                snackbar.show(error.serverText(), "Retry") { decline(person) }
            }
        }
    }

    fun add(person: UserProfile) {
        scope.launch {
            addFriendWithRollback(
                repo = repo,
                userId = person.id,
                onApply = {
                    optimisticRequests = optimisticRequests + person.id
                    cancelledRequests = cancelledRequests - person.id
                },
                onRollback = { optimisticRequests = optimisticRequests - person.id },
            ).onFailure { error ->
                snackbar.show(error.serverText(), "Retry") { add(person) }
            }
        }
    }

    fun cancel(person: UserProfile) {
        scope.launch {
            cancelFriendWithRollback(
                repo = repo,
                userId = person.id,
                onApply = { cancelledRequests = cancelledRequests + person.id },
                onRollback = { cancelledRequests = cancelledRequests - person.id },
            ).onSuccess {
                optimisticRequests = optimisticRequests - person.id
            }.onFailure { error ->
                snackbar.show(error.serverText(), "Retry") { cancel(person) }
            }
        }
    }

    fun startChat(ids: List<String>) {
        scope.launch {
            repo.createRoom(ids)
                .onSuccess { navigator.go(Route.Chat(it)) }
                .onFailure { snackbar.show(it.serverText()) }
        }
    }

    val outgoingIds = appState?.outgoing?.map { it.id }.orEmpty().toSet()
    val requested = (outgoingIds + optimisticRequests) - cancelledRequests
    val currentSync = sync
    val uiState = when {
        appState != null -> SearchUiState(
            me = me,
            state = appState,
            mode = mode,
            query = query,
            suggestions = suggestions,
            discover = discover,
            findResult = findResult,
            discovering = discovering,
            hiddenRequests = hiddenRequests,
            requestedIds = requested,
            sync = currentSync,
            isDemo = repo.isDemo,
        )
        currentSync is SyncStatus.Error -> SearchUiState(
            mode = mode,
            query = query,
            error = currentSync.message,
            sync = currentSync,
            isDemo = repo.isDemo,
        )
        else -> SearchUiState(mode = mode, query = query, loading = true, sync = currentSync, isDemo = repo.isDemo)
    }

    SearchContent(
        state = uiState,
        listState = listState,
        onQuery = { query = it },
        onMode = { modeOrdinal = it.ordinal },
        refreshing = refreshing,
        onRefresh = refresh,
        onRetry = refresh,
        onAccept = ::accept,
        onDecline = ::decline,
        onAdd = ::add,
        onCancel = ::cancel,
        onStartChat = ::startChat,
        onFindFriends = { navigator.go(Route.FindFriends) },
        onProfile = { navigator.go(Route.Profile(it)) },
        onChat = { navigator.go(Route.Chat(it)) },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchContent(
    state: SearchUiState,
    listState: LazyListState = rememberLazyListState(),
    onQuery: (String) -> Unit = {},
    onMode: (SearchMode) -> Unit = {},
    onRetry: () -> Unit = {},
    refreshing: Boolean = false,
    onRefresh: () -> Unit = onRetry,
    onAccept: (UserProfile) -> Unit = {},
    onDecline: (UserProfile) -> Unit = {},
    onAdd: (UserProfile) -> Unit = {},
    onCancel: (UserProfile) -> Unit = {},
    onStartChat: (List<String>) -> Unit = {},
    onFindFriends: () -> Unit = {},
    onProfile: (String) -> Unit = {},
    onChat: (String) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pullState = rememberPullToRefreshState()
    var newChatOpen by rememberSaveable { mutableStateOf(false) }
    var joinOpen by rememberSaveable { mutableStateOf(false) }
    val appState = state.state
    val query = state.query
    val mode = state.mode
    val trimmed = query.trim()
    val matches = localMatches(appState, state.me, query, mode)
    val requests = appState?.incoming?.filterNot { it.id in state.hiddenRequests }.orEmpty()

    val suggested = state.suggestions.filter { person ->
        val id = person.person.id
        appState != null && appState.friends.none { it.id == id } &&
            appState.incoming.none { it.id == id } &&
            appState.outgoing.none { it.id == id } &&
            appState.rooms.none { room -> room.group == null && room.members.any { it.id == id } }
    }

    if (joinOpen) JoinGroupSheet(onDismiss = { joinOpen = false })
    if (newChatOpen && appState != null) {
        NewChatSheet(
            friends = appState.friends,
            onDismiss = { newChatOpen = false },
            onStartChat = { ids ->
                newChatOpen = false
                onStartChat(ids)
            },
            onJoinGroup = {
                newChatOpen = false
                joinOpen = true
            },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().pageBackground(),
        containerColor = Color.Transparent,
        contentColor = scheme.onSurface,
        topBar = {
            ApolloTopBar(
                title = "Search",
                scrollBehavior = scrollBehavior,
                actions = {
                    if (state.isDemo) DemoChip()
                    BarAction(R.drawable.ic_person_add, "Find friends", onFindFriends)
                    BarAction(R.drawable.ic_edit_square, "New chat", { newChatOpen = true })
                },
            )
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = inner.calculateStartPadding(layoutDirection),
                    top = inner.calculateTopPadding(),
                    end = inner.calculateEndPadding(layoutDirection),
                ),
        ) {
            OfflineBanner(sync = state.sync, onRetry = onRetry)
            SearchField(
                value = query,
                onValueChange = onQuery,
                placeholder = if (mode == SearchMode.Groups) "Search chats" else "Name, @handle or group",
                modifier = Modifier.padding(horizontal = pageInset + 16.dp, vertical = 4.dp),
            )
            ConnectedChoice(
                options = listOf(Choice("All"), Choice("Unread"), Choice("Groups")),
                selected = mode.ordinal,
                onSelect = { index -> onMode(SearchMode.entries[index]) },
                modifier = Modifier.padding(horizontal = pageInset + 16.dp, vertical = 8.dp),
            )
            when {
                state.loading -> CenterLoading(modifier = Modifier.fillMaxSize())
                state.error != null -> EmptyState(
                    icon = R.drawable.ic_error,
                    shape = MaterialShapes.SoftBurst,
                    title = "Couldn't load search",
                    body = state.error.ifBlank { "Check your connection and try again." },
                    button = "Try again",
                    onButton = onRetry,
                    isError = true,
                )
                else -> PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = onRefresh,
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
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        contentPadding = pagePadding(bottom = toolbarClearance + navBottom),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                    if (mode == SearchMode.All && trimmed.isEmpty()) {
                        if (requests.isNotEmpty()) {
                            item {
                                SectionHeader(title = "Friend requests")
                            }
                            items(requests, key = { "req-${it.id}" }) { person ->
                                RequestRow(
                                    person = person,
                                    onAccept = { onAccept(person) },
                                    onDecline = { onDecline(person) },
                                    onProfile = { onProfile(person.id) },
                                )
                            }
                        }
                        if (suggested.isNotEmpty()) {
                            item {
                                SectionHeader(
                                    title = "Suggested for you",
                                    action = "Show all",
                                    onAction = onFindFriends,
                                )
                            }
                            items(suggested, key = { "sug-${it.person.id}" }) { suggestion ->
                                val person = suggestion.person
                                val requested = person.id in state.requestedIds
                                SuggestionRow(
                                    person = person,
                                    supporting = suggestionSupporting(person, suggestion.mutualCount),
                                    requested = requested,
                                    onAdd = { onAdd(person) },
                                    onCancel = { onCancel(person) },
                                    onOpen = { onProfile(person.id) },
                                )
                            }
                        }
                        if (requests.isEmpty() && suggested.isEmpty()) {
                            item {
                                EmptyState(
                                    icon = R.drawable.ic_search,
                                    shape = MaterialShapes.Cookie6Sided,
                                    title = "Find people",
                                    body = "Search by name or @handle, or browse suggestions in Find friends.",
                                    button = "Find friends",
                                    onButton = onFindFriends,
                                )
                            }
                        }
                    } else if (mode == SearchMode.All) {
                        val localIds = (matches.friends.map { it.id } + matches.rooms.flatMap { it.members.map { m -> m.id } }).toSet()
                        if (matches.friends.isNotEmpty()) {
                            item {
                                SectionHeader(title = "Your friends")
                            }
                            itemsIndexed(matches.friends, key = { _, person -> "friend-${person.id}" }) { index, person ->
                                SegItem(
                                    index = index,
                                    count = matches.friends.size,
                                    title = person.name,
                                    supporting = "@${person.username}",
                                    leading = { Avatar(person.id, person.name, 56.dp, revision = person.revision) },
                                    onClick = { onProfile(person.id) },
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                        if (matches.rooms.isNotEmpty()) {
                            item {
                                SectionHeader(title = "Chats")
                            }
                            itemsIndexed(matches.rooms, key = { _, room -> "room-${room.id}" }) { index, room ->
                                SearchChatRow(
                                    index = index,
                                    count = matches.rooms.size,
                                    room = room,
                                    me = state.me,
                                    friends = appState?.friends.orEmpty(),
                                    onClick = { onChat(room.id) },
                                )
                            }
                        }
                        val discoverPeople = state.discover.filterNot { it.person.id in localIds }
                        val matchingRequests = requests.filter {
                            it.id !in localIds && queryMatchesProfile(it, trimmed)
                        }
                        val onApollo = buildList {
                            state.findResult?.let { found ->
                                if (found.id !in localIds && discoverPeople.none { it.person.id == found.id }) {
                                    add(DiscoverPerson(found, null))
                                }
                            }
                            addAll(discoverPeople)
                            matchingRequests.forEach { req ->
                                if (none { it.person.id == req.id }) {
                                    add(DiscoverPerson(req, null))
                                }
                            }
                        }
                        if (onApollo.isNotEmpty()) {
                            item {
                                SectionHeader(title = "On Apollo")
                            }
                            items(onApollo, key = { "on-${it.person.id}" }) { suggestion ->
                                val person = suggestion.person
                                SuggestionRow(
                                    person = person,
                                    supporting = suggestionSupporting(person, suggestion.mutualCount),
                                    requested = person.id in state.requestedIds,
                                    onAdd = { onAdd(person) },
                                    onCancel = { onCancel(person) },
                                    onOpen = { onProfile(person.id) },
                                )
                            }
                        } else if (matches.friends.isEmpty() && matches.rooms.isEmpty()) {
                            if (state.discovering) {
                                item { CenterLoading(modifier = Modifier.fillMaxWidth().padding(32.dp)) }
                            } else {
                                item {
                                    EmptyState(
                                        icon = R.drawable.ic_search,
                                        shape = MaterialShapes.Cookie6Sided,
                                        title = "No one called '$trimmed'",
                                        body = "Check the spelling or try their @handle.",
                                    )
                                }
                            }
                        }
                    } else if (mode == SearchMode.Unread) {
                        if (matches.rooms.isEmpty()) {
                            item {
                                EmptyState(
                                    icon = R.drawable.ic_chat_bubble,
                                    shape = MaterialShapes.Cookie4Sided,
                                    title = "All read",
                                    body = "You're caught up on every chat.",
                                )
                            }
                        } else {
                            itemsIndexed(matches.rooms, key = { _, room -> "unread-${room.id}" }) { index, room ->
                                SearchChatRow(
                                    index = index,
                                    count = matches.rooms.size,
                                    room = room,
                                    me = state.me,
                                    friends = appState?.friends.orEmpty(),
                                    onClick = { onChat(room.id) },
                                )
                            }
                        }
                    } else {
                        if (matches.rooms.isEmpty()) {
                            item {
                                EmptyState(
                                    icon = R.drawable.ic_group,
                                    shape = MaterialShapes.Clover4Leaf,
                                    title = if (trimmed.isEmpty()) "No groups yet" else "No groups match",
                                    body = "Start a chat with two or more friends.",
                                    button = "New chat",
                                    onButton = { newChatOpen = true },
                                )
                            }
                        } else {
                            itemsIndexed(matches.rooms, key = { _, room -> "group-${room.id}" }) { index, room ->
                                SearchChatRow(
                                    index = index,
                                    count = matches.rooms.size,
                                    room = room,
                                    me = state.me,
                                    friends = appState?.friends.orEmpty(),
                                    onClick = { onChat(room.id) },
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

fun suggestionSupporting(person: UserProfile, mutualCount: Int?): String =
    if (mutualCount != null && mutualCount > 0) {
        "@${person.username} · $mutualCount mutual friends"
    } else {
        "@${person.username}"
    }

@Composable
fun RequestRow(
    person: UserProfile,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onProfile: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val fontScale = textScale()
    val measurer = rememberTextMeasurer()
    val nameStyle = MaterialTheme.typography.titleMedium
    val handleStyle = MaterialTheme.typography.bodyMedium
    SubcomposeLayout(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) { constraints ->
        val avatarGap = 12.dp.roundToPx()
        val actionsGap = 8.dp.roundToPx()
        val avatar = subcompose("avatar") {
            Box(modifier = Modifier.clickable(onClick = onProfile)) {
                Avatar(person.id, person.name, 56.dp, revision = person.revision)
            }
        }.first().measure(Constraints())
        val actions = subcompose("actions") {
            RequestActions(person, onAccept, onDecline)
        }.first().measure(Constraints())
        val textX = avatar.width + avatarGap
        val besideWidth = (constraints.maxWidth - textX - actionsGap - actions.width).coerceAtLeast(0)
        val besideName = measurer.measure(
            text = person.name,
            style = nameStyle,
            overflow = TextOverflow.Ellipsis,
            maxLines = 3,
            constraints = Constraints(maxWidth = besideWidth),
        )
        val actionsBelow = fontScale >= 1.3f || besideName.lineCount > 2
        val textWidth = if (actionsBelow) (constraints.maxWidth - textX).coerceAtLeast(0) else besideWidth
        val name = subcompose("name") {
            Text(
                modifier = Modifier.clickable(onClick = onProfile),
                text = person.name,
                style = nameStyle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }.first().measure(Constraints(maxWidth = textWidth))
        val handle = subcompose("handle") {
            Text(
                modifier = Modifier.clickable(onClick = onProfile),
                text = "@${person.username}",
                style = handleStyle,
                color = scheme.onSurfaceVariant,
            )
        }.first().measure(Constraints(maxWidth = textWidth))
        if (actionsBelow) {
            val gap = 8.dp.roundToPx()
            val columnHeight = name.height + handle.height + gap + actions.height
            val height = maxOf(avatar.height, columnHeight)
            layout(constraints.maxWidth, height) {
                avatar.placeRelative(0, 0)
                name.placeRelative(textX, 0)
                handle.placeRelative(textX, name.height)
                actions.placeRelative(textX, name.height + handle.height + gap)
            }
        } else {
            val columnHeight = name.height + handle.height
            val height = maxOf(avatar.height, columnHeight, actions.height)
            val topAligned = height >= 72.dp.roundToPx()
            layout(constraints.maxWidth, height) {
                avatar.placeRelative(0, if (topAligned) 0 else (height - avatar.height) / 2)
                val textY = if (topAligned) 0 else (height - columnHeight) / 2
                name.placeRelative(textX, textY)
                handle.placeRelative(textX, textY + name.height)
                actions.placeRelative(
                    constraints.maxWidth - actions.width,
                    if (topAligned) 0 else (height - actions.height) / 2,
                )
            }
        }
    }
}

@Composable
private fun RequestActions(
    person: UserProfile,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onAccept,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.height(40.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) { Text("Accept") }
        FilledTonalIconButton(
            onClick = onDecline,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = "Decline ${person.name}",
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun SuggestionRow(
    person: UserProfile,
    supporting: String,
    requested: Boolean,
    onAdd: () -> Unit,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(
            userId = person.id,
            name = person.name,
            size = 56.dp,
            revision = person.revision,
            modifier = Modifier.clickable(onClick = onOpen),
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpen),
        ) {
            Text(
                text = person.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (requested) {
            FilledTonalButton(
                onClick = onCancel,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.height(40.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text("Requested") }
        } else {
            Button(
                onClick = onAdd,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.height(40.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text("Add") }
        }
    }
}

@Composable
private fun SearchChatRow(
    index: Int,
    count: Int,
    room: Room,
    me: UserProfile?,
    friends: List<UserProfile>,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val title = roomTitle(room, me, friends)
    val other = room.members.firstOrNull { it.id != me?.id }
    val otherProfile = other?.profile ?: friends.firstOrNull { it.id == other?.id }
    SegItem(
        index = index,
        count = count,
        title = title,
        supporting = roomPreview(room, me),
        emphasized = room.unread,
        leading = {
            val group = room.group
            if (group != null) {
                Avatar(
                    userId = room.id,
                    name = group.name ?: title,
                    size = 56.dp,
                )
            } else {
                Avatar(
                    userId = otherProfile?.id ?: room.id,
                    name = otherProfile?.name ?: title,
                    size = 56.dp,
                    revision = otherProfile?.revision,
                )
            }
        },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                val last = room.messages.maxByOrNull { it.seq }
                if (last != null) {
                    Text(
                        text = relativeTime(last.created, System.currentTimeMillis() / 1000),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (room.unread) {
                    Spacer(Modifier.height(4.dp))
                    UnreadDot()
                }
            }
        },
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
internal fun NewChatSheet(
    friends: List<UserProfile>,
    onDismiss: () -> Unit,
    onStartChat: (List<String>) -> Unit,
    onJoinGroup: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var search by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    val filtered = friends.filter { search.isBlank() || queryMatchesProfile(it, search) }
    val selectedFriends = selected.mapNotNull { id -> friends.firstOrNull { it.id == id } }
    ApolloSheet(
        title = "New chat",
        onDismiss = onDismiss,
        action = {
            TextButton(
                onClick = { onStartChat(selected) },
                enabled = selected.isNotEmpty(),
                shapes = ButtonDefaults.shapes(),
            ) { Text(if (selected.size > 1) "Create group" else "Start chat") }
        },
    ) {
        SearchField(
            value = search,
            onValueChange = { search = it },
            placeholder = "Search friends",
        )
        if (search.isBlank() && selected.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Choose one friend for a chat, or more for a group.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            SegItem(
                index = 0,
                count = 1,
                title = "Join a group with a link",
                leading = { SegIcon(R.drawable.ic_link) },
                onClick = onJoinGroup,
                inSheet = true,
            )
        }
        val reduced = reducedMotion()
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = selectedFriends.isNotEmpty(),
            enter = if (reduced) EnterTransition.None else expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = if (reduced) ExitTransition.None else shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Column {
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(selectedFriends, key = { it.id }) { friend ->
                    InputChip(
                        selected = false,
                        onClick = { selected = selected - friend.id },
                        label = { Text(friend.name) },
                        trailingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Remove ${friend.name}",
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (filtered.isEmpty()) {
            Text(
                text = "No friends match.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                filtered.forEachIndexed { index, friend ->
                    val checked = friend.id in selected
                    SegItem(
                        index = index,
                        count = filtered.size,
                        title = friend.name,
                        supporting = "@${friend.username}",
                        leading = { Avatar(friend.id, friend.name, 40.dp, revision = friend.revision) },
                        trailing = {
                            AnimatedContent(
                                targetState = checked,
                                transitionSpec = {
                                    if (reduced) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        (scaleIn(initialScale = 0.75f, animationSpec = motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec())) togetherWith
                                            (scaleOut(targetScale = 0.75f, animationSpec = motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()))
                                    }
                                },
                                label = "newChatCheck",
                            ) { isChecked ->
                                Icon(
                                    painter = painterResource(
                                        if (isChecked) R.drawable.ic_check_circle_filled else R.drawable.ic_radio_button_unchecked,
                                    ),
                                    tint = if (isChecked) scheme.primary else scheme.onSurfaceVariant,
                                    contentDescription = if (isChecked) "Selected" else "Not selected",
                                )
                            }
                        },
                        onClick = {
                            selected = if (checked) selected - friend.id else selected + friend.id
                        },
                        inSheet = true,
                    )
                }
            }
        }
    }
}
