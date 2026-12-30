package dev.blahaj.apollo.ui.search

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.DiscoverPerson
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SearchField
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.nav.pageInset
import dev.blahaj.apollo.ui.nav.pagePadding
import dev.blahaj.apollo.ui.nav.toolbarClearance
import dev.blahaj.apollo.ui.settings.PhoneSheet
import dev.blahaj.apollo.ui.events.serverText
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.theme.Space
import androidx.compose.ui.draw.rotate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class FindFriendsUiState(
    val me: UserProfile? = null,
    val state: AppState? = null,
    val query: String = "",
    val suggestions: List<DiscoverPerson> = emptyList(),
    val next: String? = null,
    val discovering: Boolean = false,
    val loadingMore: Boolean = false,
    val hiddenRequests: Set<String> = emptySet(),
    val requestedIds: Set<String> = emptySet(),
    val loading: Boolean = false,
    val error: String? = null,
    val sync: SyncStatus = SyncStatus.Idle,
    val isDemo: Boolean = false,
)

@Composable
fun FindFriendsScreen() {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val unsupported = LocalUnsupported.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by repo.state.collectAsStateWithLifecycle()
    val me by repo.me.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()

    var query by rememberSaveable { mutableStateOf("") }
    var showPhoneSheet by remember { mutableStateOf(false) }
    var hiddenRequests by remember { mutableStateOf(setOf<String>()) }
    var optimisticRequests by remember { mutableStateOf(setOf<String>()) }
    var cancelledRequests by remember { mutableStateOf(setOf<String>()) }
    var suggestions by remember { mutableStateOf<List<DiscoverPerson>>(emptyList()) }
    var next by remember { mutableStateOf<String?>(null) }
    var discovering by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }

    val queryFlow = remember { MutableStateFlow("") }
    LaunchedEffect(query) { queryFlow.value = query }
    LaunchedEffect(repo) { if (repo.state.value == null) repo.refresh() }
    LaunchedEffect(repo) {
        debouncedQueries(queryFlow).collectLatest { raw ->
            val q = raw.trim().removePrefix("@")
            discovering = true
            val result = repo.discoverUsers(q.takeIf { it.isNotEmpty() })
            suggestions = result.getOrNull()?.people.orEmpty()
            next = result.getOrNull()?.next
            discovering = false
        }
    }

    fun loadMore() {
        val cursor = next ?: return
        if (loadingMore) return
        loadingMore = true
        scope.launch {
            repo.discoverUsers(query.trim().removePrefix("@").takeIf { it.isNotEmpty() }, cursor)
                .onSuccess { response ->
                    val known = suggestions.map { it.person.id }.toSet()
                    suggestions = suggestions + response.people.filterNot { it.person.id in known }
                    next = response.next
                }
                .onFailure { snackbar.show(it.serverText()) }
            loadingMore = false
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
                onApply = {
                    cancelledRequests = cancelledRequests + person.id
                    hiddenRequests = hiddenRequests + person.id
                },
                onRollback = {
                    cancelledRequests = cancelledRequests - person.id
                    hiddenRequests = hiddenRequests - person.id
                },
            ).onSuccess {
                optimisticRequests = optimisticRequests - person.id
            }.onFailure { error ->
                snackbar.show(error.serverText(), "Retry") { cancel(person) }
            }
        }
    }

    val appState = state
    val currentSync = sync
    val outgoingIds = appState?.outgoing?.map { it.id }.orEmpty().toSet()
    val requested = (outgoingIds + optimisticRequests) - cancelledRequests
    val uiState = when {
        appState != null -> FindFriendsUiState(
            me = me,
            state = appState,
            query = query,
            suggestions = suggestions,
            next = next,
            discovering = discovering,
            loadingMore = loadingMore,
            hiddenRequests = hiddenRequests,
            requestedIds = requested,
            sync = currentSync,
            isDemo = repo.isDemo,
        )
        currentSync is SyncStatus.Error -> FindFriendsUiState(
            query = query,
            error = currentSync.message,
            sync = currentSync,
            isDemo = repo.isDemo,
        )
        else -> FindFriendsUiState(query = query, loading = true, sync = currentSync, isDemo = repo.isDemo)
    }

    if (showPhoneSheet) {
        PhoneSheet(
            repo = repo,
            onMessage = { snackbar.show(it) },
            onDismiss = { showPhoneSheet = false },
        )
    }

    FindFriendsContent(
        state = uiState,
        onQuery = { query = it },
        onRetry = { scope.launch { repo.refresh() } },
        onAccept = ::accept,
        onDecline = ::decline,
        onAdd = ::add,
        onCancel = ::cancel,
        onLoadMore = ::loadMore,
        onBack = { navigator.back() },
        onProfile = { navigator.go(Route.Profile(it)) },
        onShareHandle = { person -> shareHandle(context, person) },
        onInviteContacts = { showPhoneSheet = true },
    )
}

private fun shareHandle(context: Context, me: UserProfile?) {
    if (me == null) return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "I'm @${me.username} on Apollo Social")
    }
    context.startActivity(Intent.createChooser(intent, "Share handle").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FindFriendsContent(
    state: FindFriendsUiState,
    onQuery: (String) -> Unit = {},
    onRetry: () -> Unit = {},
    onAccept: (UserProfile) -> Unit = {},
    onDecline: (UserProfile) -> Unit = {},
    onAdd: (UserProfile) -> Unit = {},
    onCancel: (UserProfile) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onBack: () -> Unit = {},
    onProfile: (String) -> Unit = {},
    onShareHandle: (UserProfile?) -> Unit = {},
    onInviteContacts: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var inviteExpanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (inviteExpanded) 180f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "inviteChevron",
    )
    val appState = state.state
    val requests = appState?.incoming?.filterNot { it.id in state.hiddenRequests }.orEmpty()
    val outgoing = appState?.outgoing?.filterNot { it.id in state.hiddenRequests }.orEmpty()
    val trimmed = state.query.trim()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = scheme.surface,
        topBar = {
            ApolloTopBar(
                title = "Find friends",
                scrollBehavior = scrollBehavior,
                onBack = onBack,
                actions = { if (state.isDemo) DemoChip() },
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
                value = state.query,
                onValueChange = onQuery,
                placeholder = "Name or @handle",
                modifier = Modifier.padding(horizontal = pageInset + 16.dp, vertical = 4.dp),
            )
            when {
                state.loading -> CenterLoading(modifier = Modifier.fillMaxSize())
                state.error != null -> EmptyState(
                    icon = R.drawable.ic_error,
                    shape = MaterialShapes.SoftBurst,
                    title = "Couldn't load people",
                    body = state.error.ifBlank { "Check your connection and try again." },
                    button = "Try again",
                    onButton = onRetry,
                    isError = true,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = pagePadding(bottom = toolbarClearance + navBottom),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (trimmed.isEmpty()) {
                        if (requests.isNotEmpty()) {
                            item { SectionHeader(title = "Friend requests") }
                            items(requests, key = { "req-${it.id}" }) { person ->
                                RequestRow(
                                    person = person,
                                    onAccept = { onAccept(person) },
                                    onDecline = { onDecline(person) },
                                    onProfile = { onProfile(person.id) },
                                )
                            }
                        }
                        if (outgoing.isNotEmpty()) {
                            item { SectionHeader(title = "Sent") }
                            itemsIndexed(outgoing, key = { _, person -> "sent-${person.id}" }) { _, person ->
                                SentRow(person = person, onCancel = { onCancel(person) })
                            }
                        }
                        item {
                            SegItem(
                                index = 0,
                                count = 1,
                                title = "Invite friends",
                                supporting = "Share your handle or invite contacts",
                                leading = { SegIcon(R.drawable.ic_share) },
                                trailing = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_expand_more),
                                        contentDescription = if (inviteExpanded) "Collapse invite options" else "Expand invite options",
                                        modifier = Modifier.rotate(chevronRotation),
                                    )
                                },
                                onClick = { inviteExpanded = !inviteExpanded },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                        item {
                            AnimatedVisibility(
                                visible = inviteExpanded,
                                enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                                exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec()),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    SegItem(
                                        index = 0,
                                        count = 2,
                                        title = "Share my handle",
                                        supporting = state.me?.let { "I'm @${it.username} on Apollo Social" } ?: "Share your handle",
                                        leading = { SegIcon(R.drawable.ic_share) },
                                        onClick = { onShareHandle(state.me) },
                                    )
                                    SegItem(
                                        index = 1,
                                        count = 2,
                                        title = "Invite contacts",
                                        supporting = "Not available on Android yet",
                                        leading = { SegIcon(R.drawable.ic_person_add) },
                                        
                                        onClick = onInviteContacts,
                                    )
                                }
                            }
                        }
                    }
                    val searchResults = if (trimmed.isEmpty()) {
                        state.suggestions
                    } else {
                        val matchingIncoming = requests.filter {
                            it.name.contains(trimmed, ignoreCase = true) ||
                                it.username.contains(trimmed.removePrefix("@"), ignoreCase = true)
                        }
                        buildList {
                            addAll(state.suggestions)
                            matchingIncoming.forEach { req ->
                                if (none { it.person.id == req.id }) {
                                    add(DiscoverPerson(req, null))
                                }
                            }
                        }
                    }
                    val incomingIds = requests.map { it.id }.toSet()
                    if (searchResults.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = if (trimmed.isEmpty()) "Suggested for you" else "Results",
                            )
                        }
                        items(searchResults, key = { "sug-${it.person.id}" }) { suggestion ->
                            val person = suggestion.person
                            if (trimmed.isNotEmpty() && person.id in incomingIds) {
                                RequestRow(
                                    person = person,
                                    onAccept = { onAccept(person) },
                                    onDecline = { onDecline(person) },
                                    onProfile = { onProfile(person.id) },
                                )
                            } else {
                                SuggestionRow(
                                    person = person,
                                    supporting = suggestionSupporting(person, suggestion.mutualCount),
                                    requested = person.id in state.requestedIds,
                                    onAdd = { onAdd(person) },
                                    onCancel = { onCancel(person) },
                                    onOpen = { onProfile(person.id) },
                                )
                            }
                        }
                    }
                    if (state.discovering) {
                        item { CenterLoading(modifier = Modifier.fillMaxWidth().padding(24.dp)) }
                    } else if (searchResults.isEmpty()) {
                        item {
                            if (trimmed.isNotEmpty()) {
                                EmptyState(
                                    icon = R.drawable.ic_search,
                                    shape = MaterialShapes.Cookie6Sided,
                                    title = "No one called '$trimmed'",
                                    body = "Check the spelling or try their @handle.",
                                )
                            } else {
                                EmptyState(
                                    icon = R.drawable.ic_group,
                                    shape = MaterialShapes.Clover4Leaf,
                                    title = "No suggestions right now",
                                    body = "Share your handle and check back later.",
                                )
                            }
                        }
                    }
                    if (state.next != null) {
                        item {
                            TextButton(
                                onClick = onLoadMore,
                                enabled = !state.loadingMore,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (state.loadingMore) {
                                    Text("Loading…")
                                } else {
                                    Text("Show more")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SentRow(
    person: UserProfile,
    onCancel: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(person.id, person.name, 56.dp, revision = person.revision)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = person.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "@${person.username}",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(
            onClick = onCancel,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.height(40.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) { Text("Cancel") }
    }
}
