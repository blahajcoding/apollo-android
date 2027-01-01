package dev.blahaj.apollo.ui.events

import dev.blahaj.apollo.ui.theme.textScale
import dev.blahaj.apollo.ui.theme.pageBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import dev.blahaj.apollo.ui.components.m3PressScale
import dev.blahaj.apollo.ui.nav.ColumnsThatFit
import dev.blahaj.apollo.ui.nav.toolbarClearance
import dev.blahaj.apollo.ui.theme.reducedMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.BarAction
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.EventCover
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.Space
import kotlinx.coroutines.launch

data class EventsUiState(
    val events: List<MeetupEvent> = emptyList(),
    val meId: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val sync: SyncStatus = SyncStatus.Idle,
    val isDemo: Boolean = false,
)

@Composable
fun EventsScreen(gridState: LazyGridState = rememberLazyGridState()) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val state by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    val me by repo.me.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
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

    LaunchedEffect(repo) {
        if (repo.state.value == null) repo.refresh()
    }

    val appState = state
    val currentSync = sync
    val uiState = when {
        appState != null -> EventsUiState(
            events = appState.events,
            meId = me?.id,
            sync = currentSync,
            isDemo = repo.isDemo,
        )
        currentSync is SyncStatus.Error -> EventsUiState(error = currentSync.message, sync = currentSync, isDemo = repo.isDemo)
        else -> EventsUiState(loading = true, sync = currentSync, isDemo = repo.isDemo)
    }

    EventsContent(
        state = uiState,
        gridState = gridState,
        onEvent = { navigator.go(Route.EventDetail(it)) },
        onCalendar = { navigator.go(Route.Calendar()) },
        onNewEvent = { navigator.go(Route.NewEvent()) },
        refreshing = refreshing,
        onRefresh = refresh,
        onRetry = refresh,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EventsContent(
    state: EventsUiState,
    gridState: LazyGridState = rememberLazyGridState(),
    onEvent: (String) -> Unit = {},
    onCalendar: () -> Unit = {},
    onNewEvent: () -> Unit = {},
    onRetry: () -> Unit = {},
    refreshing: Boolean = false,
    onRefresh: () -> Unit = onRetry,
) {
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val fontScale = textScale()
    val layoutDirection = LocalLayoutDirection.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val pullState = rememberPullToRefreshState()
    val sections = splitEvents(state.events, state.meId)

    Scaffold(
        modifier = Modifier.fillMaxSize().pageBackground(),
        containerColor = Color.Transparent,
        contentColor = scheme.onSurface,
        topBar = {
            ApolloTopBar(
                title = "Events",
                scrollBehavior = scrollBehavior,
                actions = {
                    if (state.isDemo) DemoChip()
                    BarAction(R.drawable.ic_calendar_month, "Calendar", onCalendar)
                    BarAction(R.drawable.ic_add, "New event", onNewEvent)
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
            when {
                state.loading -> CenterLoading(modifier = Modifier.fillMaxSize())
                state.error != null -> EmptyState(
                    icon = R.drawable.ic_error,
                    shape = MaterialShapes.SoftBurst,
                    title = "Couldn't load events",
                    body = state.error.ifBlank { "Check your connection and try again." },
                    button = "Try again",
                    onButton = onRetry,
                    isError = true,
                )
                state.events.isEmpty() -> EmptyState(
                    icon = R.drawable.ic_event,
                    shape = MaterialShapes.Sunny,
                    title = "Nothing planned",
                    body = "Host something, or check back later.",
                    button = "New event",
                    onButton = onNewEvent,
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
                    LazyVerticalGrid(
                        columns = if (fontScale >= 2f) ColumnsThatFit(360.dp, atLeast = 1) else ColumnsThatFit(180.dp, atLeast = 2),
                        state = gridState,
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = toolbarClearance + navBottom,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                    if (sections.plans.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(
                                title = "Your plans",
                                modifier = Modifier
                                    .offset(x = (-16).dp)
                                    .padding(top = 0.dp, bottom = 0.dp),
                            )
                        }
                        items(sections.plans, key = { it.id }) { event ->
                            val reduced = reducedMotion()
                            val motion = MaterialTheme.motionScheme
                            EventCard(
                                event = event,
                                meId = state.meId,
                                wide = fontScale >= 2f,
                                onClick = { onEvent(event.id) },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = if (reduced) null else motion.fastEffectsSpec(),
                                    placementSpec = if (reduced) null else motion.defaultSpatialSpec(),
                                    fadeOutSpec = if (reduced) null else motion.fastEffectsSpec(),
                                ),
                            )
                        }
                    }
                    if (sections.discover.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(
                                title = "Discover",
                                modifier = Modifier.offset(x = (-16).dp),
                            )
                        }
                        items(sections.discover, key = { it.id }) { event ->
                            val reduced = reducedMotion()
                            val motion = MaterialTheme.motionScheme
                            EventCard(
                                event = event,
                                meId = state.meId,
                                wide = fontScale >= 2f,
                                onClick = { onEvent(event.id) },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = if (reduced) null else motion.fastEffectsSpec(),
                                    placementSpec = if (reduced) null else motion.defaultSpatialSpec(),
                                    fadeOutSpec = if (reduced) null else motion.fastEffectsSpec(),
                                ),
                            )
                        }
                    }
                    if (sections.plans.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Spacer(Modifier.height(0.dp))
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
fun EventCard(
    event: MeetupEvent,
    meId: String?,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    onClick: () -> Unit = {},
) {
    val status = eventStatus(event, meId)
    val description = buildString {
        append(event.title)
        if (status != null) append(", ${statusLabel(status)}")
        append(", ${visibilityLabel(event.visibility)}")
        eventLocationText(event.location)?.let { append(", $it") }
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .m3PressScale(interaction, pressedScale = 0.97f)
            .fillMaxWidth()
            .aspectRatio(if (wide) 1.4f else 0.8f)
            .clip(RoundedCornerShape(28.dp))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        EventCover(event = event, modifier = Modifier.matchParentSize())
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.35f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.8f),
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VisibilityChip(event.visibility)
            Spacer(Modifier.weight(1f))
            if (status != null) StatusChip(status)
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Text(
                text = event.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = Color.White,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = compactEventDate(event.date),
                style = MaterialTheme.typography.bodySmallEmphasized,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val location = eventLocationText(event.location)
            if (location != null) {
                Text(
                    text = location,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun statusLabel(status: EventStatus): String = when (status) {
    EventStatus.Going -> "Going"
    EventStatus.Hosting -> "Hosting"
    EventStatus.Invited -> "Invited"
}

@Composable
private fun VisibilityChip(visibility: String?) {
    val label = visibilityLabel(visibility)
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(MediaColors.control)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(visibilityIcon(visibility)),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun StatusChip(status: EventStatus) {
    val light = status != EventStatus.Invited
    val background = if (light) Color.White else MediaColors.control
    val content = if (light) Color(0xFF181817) else Color.White
    val icon = when (status) {
        EventStatus.Going -> R.drawable.ic_check
        EventStatus.Hosting -> R.drawable.ic_star_filled
        EventStatus.Invited -> R.drawable.ic_event
    }
    Row(
        modifier = Modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (status != EventStatus.Invited) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = statusLabel(status),
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = content,
            maxLines = 1,
        )
    }
}
