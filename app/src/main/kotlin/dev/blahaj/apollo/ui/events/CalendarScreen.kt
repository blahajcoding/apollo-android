package dev.blahaj.apollo.ui.events

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.EventCover
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.pagePadding
import dev.blahaj.apollo.ui.nav.toolbarClearance
import dev.blahaj.apollo.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

data class CalendarUiState(
    val events: List<MeetupEvent> = emptyList(),
    val meId: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val sync: SyncStatus = SyncStatus.Idle,
    val isDemo: Boolean = false,
)

@Composable
fun CalendarScreen(epochDay: Long? = null) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val state by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    val me by repo.me.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = { scope.launch { repo.refresh() } }

    LaunchedEffect(repo) { if (repo.state.value == null) repo.refresh() }
    val today = remember { LocalDate.now() }
    var selectedDay by rememberSaveable(epochDay) { mutableLongStateOf(epochDay ?: today.toEpochDay()) }
    var monthKey by rememberSaveable(epochDay) {
        val date = epochDay?.let { LocalDate.ofEpochDay(it) } ?: today
        mutableIntStateOf(date.year * 12 + (date.monthValue - 1))
    }

    val appState = state
    val currentSync = sync
    val uiState = when {
        appState != null -> CalendarUiState(
            events = appState.events,
            meId = me?.id,
            sync = currentSync,
            isDemo = repo.isDemo,
        )
        currentSync is SyncStatus.Error -> CalendarUiState(error = currentSync.message, sync = currentSync, isDemo = repo.isDemo)
        else -> CalendarUiState(loading = true, sync = currentSync, isDemo = repo.isDemo)
    }

    CalendarContent(
        state = uiState,
        selectedEpochDay = selectedDay,
        monthKey = monthKey,
        today = today,
        onSelectDay = { selectedDay = it },
        onChangeMonth = { monthKey = it },
        onToday = {
            selectedDay = today.toEpochDay()
            monthKey = today.year * 12 + (today.monthValue - 1)
        },
        onBack = { navigator.back() },
        onRetry = retry,
        onPlan = { navigator.go(Route.NewEvent(epochDay = selectedDay)) },
        onEvent = { navigator.go(Route.EventDetail(it)) },
        onDemo = {},
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CalendarContent(
    state: CalendarUiState,
    selectedEpochDay: Long,
    monthKey: Int,
    today: LocalDate = LocalDate.now(),
    locale: Locale = Locale.getDefault(),
    zone: ZoneId = ZoneId.systemDefault(),
    onSelectDay: (Long) -> Unit = {},
    onChangeMonth: (Int) -> Unit = {},
    onToday: () -> Unit = {},
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onPlan: () -> Unit = {},
    onEvent: (String) -> Unit = {},
    onDemo: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val year = monthKey / 12
    val month = monthKey % 12 + 1
    val selectedDate = LocalDate.ofEpochDay(selectedEpochDay)
    val selectedEvents = eventsOnDate(state.events, selectedDate, zone)
    val firstDay = firstDayOfWeek(locale)
    val weeks = monthWeeks(year, month, firstDay)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = scheme.surface,
        topBar = {
            ApolloTopBar(
                title = "Calendar",
                scrollBehavior = scrollBehavior,
                onBack = onBack,
                actions = {
                    if (state.isDemo) DemoChip()
                    TextButton(onClick = onToday, shapes = ButtonDefaults.shapes()) { Text("Today") }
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
                    title = "Couldn't load your calendar",
                    body = state.error.ifBlank { "Check your connection and try again." },
                    button = "Try again",
                    onButton = onRetry,
                    isError = true,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = pagePadding(bottom = toolbarClearance + navBottom),
                ) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(28.dp),
                            color = scheme.surfaceContainerHigh,
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = monthTitle(year, month),
                                        style = MaterialTheme.typography.titleLargeEmphasized,
                                        modifier = Modifier
                                            .weight(1f)
                                            .semantics { heading() },
                                    )
                                    IconButton(onClick = { onChangeMonth(monthKey - 1) }, shapes = IconButtonDefaults.shapes()) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_chevron_left),
                                            contentDescription = "Previous month",
                                        )
                                    }
                                    IconButton(onClick = { onChangeMonth(monthKey + 1) }, shapes = IconButtonDefaults.shapes()) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_chevron_right),
                                            contentDescription = "Next month",
                                        )
                                    }
                                }
                                val weekdays = (0..6).map { offset ->
                                    firstDay.plus(offset.toLong()).getDisplayName(TextStyle.NARROW, locale)
                                }
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    weekdays.forEach { label ->
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = scheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                Spacer(Modifier.padding(top = 4.dp))
                                weeks.forEach { week ->
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        week.forEach { date ->
                                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                                if (date != null) {
                                                    CalendarDayCell(
                                                        date = date,
                                                        today = today,
                                                        selected = date == selectedDate,
                                                        events = eventsOnDate(state.events, date, zone),
                                                        meId = state.meId,
                                                        onClick = { onSelectDay(date.toEpochDay()) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = shortDayLabel(selectedDate),
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { heading() },
                            )
                            TextButton(onClick = onPlan, shapes = ButtonDefaults.shapes()) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_add),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Plan")
                            }
                        }
                    }
                    if (selectedEvents.isEmpty()) {
                        item {
                            Text(
                                text = "Nothing on this day.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                        items(selectedEvents.size) { index ->
                            val event = selectedEvents[index]
                            val status = eventStatus(event, state.meId)
                            SegItem(
                                index = index,
                                count = selectedEvents.size,
                                title = event.title,
                                supporting = eventLocationText(event.location),
                                leading = {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                    ) {
                                        EventCover(event = event, modifier = Modifier.fillMaxSize())
                                    }
                                },
                                trailing = {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = eventTimeLabel(event.date, zone),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            color = scheme.onSurfaceVariant,
                                        )
                                        if (status != null) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    painter = painterResource(
                                                        if (status == EventStatus.Hosting) R.drawable.ic_star_filled else R.drawable.ic_check,
                                                    ),
                                                    contentDescription = null,
                                                    tint = scheme.onSurfaceVariant,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                                Spacer(Modifier.width(2.dp))
                                                Text(
                                                    text = if (status == EventStatus.Hosting) "Hosting" else if (status == EventStatus.Going) "Going" else "Invited",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = scheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                },
                                onClick = { onEvent(event.id) },
                                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    today: LocalDate,
    selected: Boolean,
    events: List<MeetupEvent>,
    meId: String?,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val label = calendarDayLabel(date, events, meId, selected)
    val isSelected = selected
    val going = events.any { isGoing(it, meId) || isHost(it, meId) }
    Box(
        modifier = Modifier
            .padding(vertical = 2.dp)
            .heightIn(min = 48.dp)
            .fillMaxWidth()
            .semantics {
                role = Role.Button
                this.selected = isSelected
                contentDescription = label
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .then(
                        when {
                            selected -> Modifier.background(scheme.primary)
                            date == today -> Modifier.border(2.dp, scheme.outline, CircleShape)
                            else -> Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) scheme.onPrimary else scheme.onSurface,
                )
            }
            if (events.isNotEmpty()) {
                if (going) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = if (selected) scheme.primary else scheme.primary,
                        modifier = Modifier.size(12.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(scheme.primary),
                    )
                }
            } else {
                Spacer(Modifier.size(12.dp))
            }
        }
    }
}
