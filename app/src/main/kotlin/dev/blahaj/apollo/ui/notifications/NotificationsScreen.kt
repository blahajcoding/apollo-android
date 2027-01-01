package dev.blahaj.apollo.ui.notifications

import androidx.compose.ui.graphics.Color
import dev.blahaj.apollo.ui.theme.pageBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.NotificationCursor
import dev.blahaj.apollo.client.NotificationItem
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.data.relativeTime
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.SkeletonRows
import dev.blahaj.apollo.ui.home.rememberNow
import dev.blahaj.apollo.ui.nav.pagePadding
import kotlinx.coroutines.launch

@Composable
fun NotificationsScreen() {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    var askClearAll by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    val now = rememberNow()

    var items by remember { mutableStateOf<List<NotificationItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(false) }
    var cursor by remember { mutableStateOf<NotificationCursor?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var busy by remember { mutableStateOf(setOf<String>()) }
    var refreshing by remember { mutableStateOf(false) }

    fun loadPage(reset: Boolean) {
        if (reset) {
            if (!refreshing) loading = true
            error = null
        } else {
            if (loadingMore || !more) return
            loadingMore = true
        }
        val before = if (reset) null else notificationNextBefore(cursor, items)
        val skip = if (reset) null else cursor?.skip
        scope.launch {
            val result = repo.listNotifications(newFirst = true, before = before, skip = skip)
            result.fold(
                onSuccess = { response ->
                    items = if (reset) {
                        mergeNotificationPages(emptyList(), response.items)
                    } else {
                        mergeNotificationPages(items, response.items)
                    }
                    more = response.more
                    cursor = response.cursor
                    loading = false
                    loadingMore = false
                    refreshing = false
                    error = null
                    // Seen by being listed. They stay under "New" until the next visit, and one that fails is tried again then.
                    repo.markNotificationsRead(unreadNotificationIds(response.items))
                },
                onFailure = { failure ->
                    loading = false
                    loadingMore = false
                    refreshing = false
                    if (reset && items.isEmpty()) {
                        error = failure.userMessage()
                    } else {
                        snackbar.show(failure.userMessage())
                    }
                },
            )
        }
    }

    LaunchedEffect(Unit) { loadPage(reset = true) }

    fun accept(profile: UserProfile) {
        if (profile.id in busy) return
        busy = busy + profile.id
        scope.launch {
            val result = repo.acceptFriend(profile.id)
            busy = busy - profile.id
            if (result.isSuccess) {
                val suffix = if (repo.isDemo) " (demo)" else ""
                snackbar.show("You and ${profile.name} are friends$suffix")
            } else {
                snackbar.show(result.exceptionOrNull()?.userMessage() ?: "Couldn't accept the request.")
            }
        }
    }

    fun decline(profile: UserProfile) {
        if (profile.id in busy) return
        busy = busy + profile.id
        scope.launch {
            val result = repo.declineFriend(profile.id)
            busy = busy - profile.id
            if (result.isFailure) {
                snackbar.show(result.exceptionOrNull()?.userMessage() ?: "Couldn't decline the request.")
            }
        }
    }

    if (askClearAll) {
        val maxId = items.mapNotNull { it.id.toLongOrNull() }.maxOrNull()
        ConfirmDialog(
            title = "Clear notifications?",
            body = "This clears your notifications up to the latest one.",
            confirm = "Clear all",
            destructive = true,
            onConfirm = {
                askClearAll = false
                if (maxId != null && maxId > 0L) {
                    scope.launch {
                        repo.clearNotifications(maxId)
                            .onSuccess {
                                items = emptyList()
                                more = false
                                snackbar.show("Notifications cleared")
                            }
                            .onFailure { snackbar.show(it.userMessage()) }
                    }
                }
            },
            onDismiss = { askClearAll = false },
        )
    }

    NotificationsContent(
        incoming = state?.incoming.orEmpty(),
        items = items,
        openedIds = opened.toSet(),
        loading = loading,
        error = error,
        more = more,
        loadingMore = loadingMore,
        refreshing = refreshing,
        sync = sync,
        now = now,
        isDemo = repo.isDemo,
        busyIds = busy,
        onBack = { navigator.back() },
        onRetry = {
            loadPage(reset = true)
            scope.launch { repo.refresh() }
        },
        onRefresh = {
            if (!refreshing) {
                refreshing = true
                loadPage(reset = true)
            }
        },
        onLoadMore = { loadPage(reset = false) },
        onClearAll = { askClearAll = true },
        onOpen = { item ->
            if (item.id !in opened) {
                opened = arrayListOf<String>().apply {
                    addAll(opened)
                    add(item.id)
                }
            }
            item.id.toLongOrNull()?.takeIf { it > 0L }?.let { id ->
                scope.launch {
                    repo.markNotificationOpened(id)
                    if (!item.seen) repo.setNotificationRead(id, true)
                }
            }
            notificationRoute(item)?.let(navigator::go)
        },
        onProfile = { navigator.go(Route.Profile(it.id)) },
        onAccept = ::accept,
        onDecline = ::decline,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NotificationsContent(
    incoming: List<UserProfile>,
    items: List<NotificationItem>,
    openedIds: Set<String>,
    loading: Boolean,
    error: String?,
    more: Boolean,
    loadingMore: Boolean,
    refreshing: Boolean = false,
    sync: SyncStatus,
    now: Long,
    isDemo: Boolean = false,
    busyIds: Set<String> = emptySet(),
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onRefresh: () -> Unit = onRetry,
    onLoadMore: () -> Unit = {},
    onClearAll: () -> Unit = {},
    onOpen: (NotificationItem) -> Unit = {},
    onProfile: (UserProfile) -> Unit = {},
    onAccept: (UserProfile) -> Unit = {},
    onDecline: (UserProfile) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listItems = if (incoming.isNotEmpty()) {
        items.filterNot { notificationKind(it) == "friend_request" }
    } else {
        items
    }
    val (newItems, earlierItems) = splitNotifications(listItems, openedIds)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val layoutDirection = LocalLayoutDirection.current
    val pullState = rememberPullToRefreshState()

    Scaffold(
        modifier = Modifier.fillMaxSize().pageBackground(),
        containerColor = Color.Transparent,
        contentColor = scheme.onSurface,
        topBar = {
            ApolloTopBar(
                title = "Notifications",
                scrollBehavior = scrollBehavior,
                large = true,
                onBack = onBack,
                actions = {
                    if (items.any { (it.id.toLongOrNull() ?: 0L) > 0L }) {
                        TextButton(onClick = onClearAll) { Text("Clear") }
                    }
                    if (isDemo) DemoChip()
                },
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
            when {
                loading && items.isEmpty() && incoming.isEmpty() -> {
                    SkeletonRows(count = 6)
                }
                error != null && items.isEmpty() && incoming.isEmpty() -> {
                    EmptyState(
                        icon = R.drawable.ic_notifications,
                        shape = MaterialShapes.SoftBurst,
                        title = "Couldn't load notifications",
                        body = error,
                        button = "Try again",
                        onButton = onRetry,
                        isError = true,
                    )
                }
                !loading && error == null && items.isEmpty() && incoming.isEmpty() -> {
                    EmptyState(
                        icon = R.drawable.ic_notifications,
                        shape = MaterialShapes.Bun,
                        title = "You're all caught up",
                        body = "Reactions, replies and requests will show up here.",
                    )
                }
                else -> {
                    PullToRefreshBox(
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
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(scrollBehavior.nestedScrollConnection),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            contentPadding = pagePadding(bottom = 24.dp + navBottom),
                        ) {
                        if (incoming.isNotEmpty()) {
                            item(key = "requests-header") {
                                SectionHeader(title = "Friend requests")
                            }
                            itemsIndexed(incoming, key = { _, profile -> "request-${profile.id}" }) { index, profile ->
                                RequestRow(
                                    profile = profile,
                                    index = index,
                                    count = incoming.size,
                                    busy = profile.id in busyIds,
                                    onProfile = { onProfile(profile) },
                                    onAccept = { onAccept(profile) },
                                    onDecline = { onDecline(profile) },
                                    modifier = Modifier
                                        .animateItem()
                                        .padding(horizontal = 16.dp),
                                )
                            }
                        }
                        if (loading && items.isEmpty()) {
                            item(key = "notifications-loading") {
                                Spacer(Modifier.height(16.dp))
                                SkeletonRows(count = 4)
                            }
                        }
                        if (error != null && items.isEmpty()) {
                            item(key = "notifications-error") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = "Couldn't load notifications",
                                        style = MaterialTheme.typography.titleMediumEmphasized,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = error,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                    )
                                    TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text("Try again") }
                                }
                            }
                        }
                        if (newItems.isNotEmpty()) {
                            item(key = "new-header") {
                                SectionHeader(title = "New")
                            }
                            itemsIndexed(newItems, key = { _, item -> "notification-${item.id}" }) { index, item ->
                                NotificationRow(
                                    item = item,
                                    index = index,
                                    count = newItems.size,
                                    now = now,
                                    unseen = true,
                                    onClick = { onOpen(item) },
                                    modifier = Modifier
                                        .animateItem()
                                        .padding(horizontal = 16.dp),
                                )
                            }
                        }
                        if (earlierItems.isNotEmpty()) {
                            item(key = "earlier-header") {
                                SectionHeader(title = "Earlier")
                            }
                            itemsIndexed(earlierItems, key = { _, item -> "notification-${item.id}" }) { index, item ->
                                NotificationRow(
                                    item = item,
                                    index = index,
                                    count = earlierItems.size,
                                    now = now,
                                    unseen = false,
                                    onClick = { onOpen(item) },
                                    modifier = Modifier
                                        .animateItem()
                                        .padding(horizontal = 16.dp),
                                )
                            }
                        }
                        if (more) {
                            item(key = "load-more") {
                                LaunchedEffect(items.size) {
                                    if (!loadingMore) onLoadMore()
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (loadingMore) {
                                        LoadingIndicator(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .semantics { contentDescription = "Loading more notifications" },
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
}

@Composable
private fun RequestRow(
    profile: UserProfile,
    index: Int,
    count: Int,
    busy: Boolean,
    onProfile: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SegItem(
        index = index,
        count = count,
        title = profile.name,
        supporting = "@${profile.username}",
        onClick = onProfile,
        modifier = modifier,
        leading = {
            Avatar(
                userId = profile.id,
                name = profile.name,
                size = 56.dp,
                revision = profile.revision,
            )
        },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Button(
                    onClick = onAccept,
                    enabled = !busy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Text("Accept")
                }
                FilledTonalIconButton(
                    onClick = onDecline,
                    enabled = !busy,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Decline ${profile.name}",
                    )
                }
            }
        },
    )
}

@Composable
private fun NotificationRow(
    item: NotificationItem,
    index: Int,
    count: Int,
    now: Long,
    unseen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val label = notificationLabel(item)
    val text = if (label.name != null) "${label.name} ${label.action}" else label.action
    // The live server sends only the actor's id, with their name and photo revision on the notification itself.
    val actor = item.actor?.let { ref -> ref.profile ?: label.name?.let { UserProfile(ref.id, it, "", revision = item.revision) } }
    val leading: @Composable () -> Unit = {
        if (actor != null) {
            Box(modifier = Modifier.size(40.dp)) {
                Avatar(
                    userId = actor.id,
                    name = actor.name,
                    size = 40.dp,
                    revision = actor.revision,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHighest)
                        .border(2.dp, scheme.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(notificationKindIcon(notificationKind(item))),
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        } else {
            SegIcon(notificationKindIcon(notificationKind(item)))
        }
    }
    val trailing: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = relativeTime(item.created.epochSeconds, now),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = scheme.onSurfaceVariant,
            )
            if (unseen) {
                Spacer(Modifier.width(6.dp))
                Badge(
                    modifier = Modifier.semantics { contentDescription = "Unread" },
                    containerColor = scheme.primary,
                )
            }
        }
    }
    SegItem(
        index = index,
        count = count,
        title = text,
        supporting = item.preview?.takeIf { it.isNotBlank() && notificationKind(item) in setOf("message", "reaction", "reply", "mention", "note_reply", "story_reply") && label.action != it },
        modifier = modifier,
        leading = leading,
        trailing = trailing,
        onClick = onClick,
        emphasized = unseen,
    )
}
