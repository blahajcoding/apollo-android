package dev.blahaj.apollo.ui.events

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import dev.blahaj.apollo.ui.nav.LocalBesideOthers
import dev.blahaj.apollo.ui.theme.reducedMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.ReportSheet
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.EventCover
import dev.blahaj.apollo.ui.components.MediaIconButton
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.Space
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import dev.blahaj.apollo.ui.theme.SystemBarIcons
import kotlinx.coroutines.launch

data class EventDetailUiState(
    val event: MeetupEvent? = null,
    val me: UserProfile? = null,
    val friends: List<UserProfile> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val sync: SyncStatus = SyncStatus.Idle,
    val isDemo: Boolean = false,
    val pendingGoing: Boolean? = null,
)

@Composable
fun EventDetailScreen(eventId: String) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val unsupported = LocalUnsupported.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    val me by repo.me.collectAsStateWithLifecycle()

    var pendingGoing by remember { mutableStateOf<Boolean?>(null) }
    var showCancelDialog by remember { mutableStateOf(false) }
    var showEditSheet by remember { mutableStateOf(false) }
    var savingEdit by remember { mutableStateOf(false) }
    var showReportSheet by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }

    // A new event can open before it is in the synced list; only say "not found" after a sync made since then.
    var checked by remember(eventId) { mutableStateOf(false) }
    LaunchedEffect(repo, eventId) {
        if (repo.state.value?.events?.none { it.id == eventId } != false) repo.refresh()
        checked = true
    }

    val currentSync = sync
    val event = state?.events?.firstOrNull { it.id == eventId }
    val resolvedStatus = event?.let { rsvpStatus(it, me?.id) }
    LaunchedEffect(resolvedStatus, pendingGoing) {
        if (pendingGoing != null && resolvedStatus == pendingGoing) pendingGoing = null
    }

    fun requestRsvp(going: Boolean) {
        val current = state?.events?.firstOrNull { it.id == eventId } ?: return
        val previous = pendingGoing
        scope.launch {
            rsvpWithRollback(
                repo = repo,
                eventId = current.id,
                going = going,
                revision = current.revision,
                onApply = { pendingGoing = going },
                onRollback = { pendingGoing = previous },
            ).onFailure { error ->
                snackbar.show(error.serverText(), "Retry") { requestRsvp(going) }
            }
        }
    }

    fun requestCancelEvent() {
        val current = state?.events?.firstOrNull { it.id == eventId } ?: return
        // Only the host can cancel; the server refuses anyone else.
        if (!isHost(current, me?.id)) return
        scope.launch {
            repo.cancelEvent(current.id, current.revision)
                .onSuccess { navigator.back() }
                .onFailure { error ->
                    snackbar.show(error.serverText(), "Retry") { requestCancelEvent() }
                }
        }
    }

    fun requestInvite(ids: List<String>) {
        val current = state?.events?.firstOrNull { it.id == eventId } ?: return
        scope.launch {
            repo.rsvpEvent(
                eventId = current.id,
                going = inviteGoing(current, me?.id),
                revision = current.revision,
                invitees = ids,
            ).onSuccess {
                val suffix = if (repo.isDemo) " (demo)" else ""
                snackbar.show("Invited ${ids.size} ${if (ids.size == 1) "person" else "people"}$suffix")
            }.onFailure { error ->
                snackbar.show(error.serverText(), "Retry") { requestInvite(ids) }
            }
        }
    }

    if (showEditSheet && event != null && isHost(event, me?.id)) {
        EditEventSheet(
            event = event,
            saving = savingEdit,
            onSave = { options ->
                savingEdit = true
                scope.launch {
                    repo.editEvent(options)
                        .onSuccess {
                            savingEdit = false
                            showEditSheet = false
                            snackbar.show("Event updated")
                        }
                        .onFailure { error ->
                            savingEdit = false
                            snackbar.show(error.serverText())
                        }
                }
            },
            onDismiss = { if (!savingEdit) showEditSheet = false },
        )
    }

    if (showReportSheet && event != null) {
        ReportSheet(
            title = "Report event",
            submitting = reporting,
            onSubmit = { reason ->
                reporting = true
                scope.launch {
                    repo.reportEvent(event.id, reason)
                        .onSuccess {
                            reporting = false
                            showReportSheet = false
                            snackbar.show("Report sent")
                        }
                        .onFailure { error ->
                            reporting = false
                            snackbar.show(error.serverText())
                        }
                }
            },
            onDismiss = { if (!reporting) showReportSheet = false },
        )
    }

    if (showCancelDialog && event != null) {
        ConfirmDialog(
            title = "Cancel event?",
            body = "This event disappears for everyone invited. You can't undo it.",
            confirm = "Cancel event",
            destructive = true,
            onConfirm = {
                showCancelDialog = false
                requestCancelEvent()
            },
            onDismiss = { showCancelDialog = false },
        )
    }

    val uiState = when {
        event != null -> EventDetailUiState(
            event = event,
            me = me,
            friends = state?.friends.orEmpty(),
            sync = currentSync,
            isDemo = repo.isDemo,
            pendingGoing = pendingGoing,
        )
        state == null && currentSync is SyncStatus.Error -> EventDetailUiState(
            error = currentSync.message,
            sync = currentSync,
            isDemo = repo.isDemo,
        )
        state == null || !checked -> EventDetailUiState(loading = true, sync = currentSync, isDemo = repo.isDemo)
        else -> EventDetailUiState(error = "not-found", sync = currentSync, isDemo = repo.isDemo)
    }

    EventDetailContent(
        state = uiState,
        onBack = { navigator.back() },
        onRetry = { scope.launch { repo.refresh() } },
        onMessageHost = { hostId ->
            scope.launch {
                repo.createRoom(listOf(hostId))
                    .onSuccess { navigator.go(Route.Chat(it)) }
                    .onFailure { snackbar.show(it.serverText()) }
            }
        },
        onRsvp = { going -> requestRsvp(going) },
        onInvite = { ids -> requestInvite(ids) },
        onCancelEvent = { showCancelDialog = true },
        onGuest = { id -> navigator.go(Route.Profile(id)) },
        onShare = { shareEvent(context, event) },
        onEdit = { showEditSheet = true },
        onReport = {
            if (state?.canReportEvents == false) {
                snackbar.show("Event reporting isn't available right now.")
            } else {
                showReportSheet = true
            }
        },
    )
}

private fun shareEvent(context: android.content.Context, event: MeetupEvent?) {
    if (event == null) return
    val text = buildString {
        append(event.title)
        append(" · ")
        append(compactEventDate(event.date))
        eventLocationText(event.location)?.let { append(" · $it") }
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share event").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EventDetailContent(
    state: EventDetailUiState,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onMessageHost: (String) -> Unit = {},
    onRsvp: (Boolean) -> Unit = {},
    onInvite: (List<String>) -> Unit = {},
    onCancelEvent: () -> Unit = {},
    onGuest: (String) -> Unit = {},
    onShare: () -> Unit = {},
    onEdit: () -> Unit = {},
    onReport: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    var inviteOpen by remember { mutableStateOf(false) }
    var changeRsvpOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val heroHeightPx = with(density) { 420.dp.toPx() }
    val statusBarPx = WindowInsets.statusBars.getTop(density)
    val headerCoversStatusBar by remember(listState, heroHeightPx, statusBarPx, state.event != null) {
        derivedStateOf {
            state.event != null &&
                listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset < heroHeightPx - statusBarPx
        }
    }
    if (headerCoversStatusBar && !LocalBesideOthers.current && LocalPageOnTop.current) SystemBarIcons(whiteStatus = true)

    Box(modifier = Modifier.fillMaxSize().background(scheme.surface)) {
        val event = state.event
        when {
            state.loading -> CenterLoading(modifier = Modifier.fillMaxSize())
            event == null && state.error == "not-found" -> EmptyState(
                icon = R.drawable.ic_event,
                shape = MaterialShapes.Sunny,
                title = "Event not found",
                body = "It may have been cancelled.",
                button = "Back",
                onButton = onBack,
                isError = true,
            )
            event == null -> Column(Modifier.fillMaxSize()) {
                OfflineBanner(sync = state.sync, onRetry = onRetry)
                EmptyState(
                    icon = R.drawable.ic_error,
                    shape = MaterialShapes.SoftBurst,
                    title = "Couldn't load this event",
                    body = state.error?.takeIf { it.isNotBlank() } ?: "Check your connection and try again.",
                    button = "Try again",
                    onButton = onRetry,
                    isError = true,
                )
            }
            else -> {
                val host = event.host
                val hosting = isHost(event, state.me?.id)
                val goingStatus = rsvpStatus(event, state.me?.id, state.pendingGoing)
                val guests = resolveGuests(event, state.friends, state.me?.id, state.me)
                val locationLink = geoUri(event.location, event.latitude, event.longitude)
                val uriHandler = LocalUriHandler.current

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(420.dp),
                        ) {
                            EventCover(event = event, modifier = Modifier.matchParentSize())
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(MediaColors.scrimTop, Color.Transparent),
                                        ),
                                    ),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(300.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, MediaColors.scrimBottom),
                                        ),
                                    ),
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MediaIconButton(R.drawable.ic_close, "Close", onBack)
                                if (state.isDemo) DemoChip(Modifier.padding(start = 8.dp), media = true)
                                Spacer(Modifier.weight(1f))
                                if (!hosting && host != null && host.id != state.me?.id) {
                                    Button(
                                        onClick = { onMessageHost(host.id) },
                                        shapes = ButtonDefaults.shapes(),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color.White,
                                            contentColor = Color(0xFF181817),
                                        ),
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                    ) { Text("Message host", style = MaterialTheme.typography.labelLarge) }
                                    Spacer(Modifier.width(8.dp))
                                }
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
                                                ApolloMenuItem("Share", onShare, icon = R.drawable.ic_share),
                                                ApolloMenuItem("Report", onReport, icon = R.drawable.ic_flag),
                                            ),
                                        ),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(16.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .height(28.dp)
                                        .clip(CircleShape)
                                        .background(MediaColors.control)
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        painter = painterResource(visibilityIcon(event.visibility)),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = visibilityLabel(event.visibility),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = event.title,
                                    style = MaterialTheme.typography.displaySmallEmphasized,
                                    color = Color.White,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = dev.blahaj.apollo.data.eventDateLabel(event.date),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                )
                                val location = eventLocationText(event.location)
                                if (location != null) {
                                    Text(
                                        text = location,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        textDecoration = if (locationLink != null) TextDecoration.Underline else null,
                                        modifier = Modifier
                                            .then(
                                                if (locationLink != null) {
                                                    Modifier.clickable {
                                                        runCatching { uriHandler.openUri(locationLink) }
                                                    }
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .padding(vertical = 4.dp),
                                    )
                                }
                                Text(
                                    text = "Hosted by ${host?.profile?.name ?: state.friends.firstOrNull { it.id == host?.id }?.name ?: "Guest"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                    item {
                        if (hosting) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                shape = RoundedCornerShape(28.dp),
                                color = scheme.surfaceContainerHigh,
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text("You're hosting", style = MaterialTheme.typography.titleMediumEmphasized)
                                    Spacer(Modifier.height(12.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        FilledTonalButton(onClick = { inviteOpen = true }, shapes = ButtonDefaults.shapes()) { Text("Invite people") }
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(onClick = onEdit, shapes = ButtonDefaults.shapes()) { Text("Edit") }
                                        TextButton(onClick = onCancelEvent, shapes = ButtonDefaults.shapes()) {
                                            Text("Cancel event", color = scheme.error)
                                        }
                                    }
                                }
                            }
                        } else {
                            RsvpButton(
                                going = goingStatus == true,
                                onGoing = { onRsvp(true) },
                                onChange = { changeRsvpOpen = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                    }
                    if (guests.isNotEmpty()) {
                        item {
                            SectionHeader(title = "Guests (${guests.size})")
                        }
                        items(guests.size) { index ->
                            val guest = guests[index]
                            val name = guest.profile?.name ?: "Guest"
                            val opensProfile = guest.id != null && guest.profile != null
                            SegItem(
                                index = index,
                                count = guests.size,
                                title = name,
                                overline = if (guest.isHost) "Host" else null,
                                leading = {
                                    if (guest.profile != null) {
                                        Avatar(
                                            userId = guest.profile.id,
                                            name = guest.profile.name,
                                            size = 40.dp,
                                            revision = guest.profile.revision,
                                        )
                                    } else {
                                        SegIcon(R.drawable.ic_person)
                                    }
                                },
                                trailing = if (opensProfile) {
                                    {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_chevron_right),
                                            contentDescription = null,
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = if (opensProfile) {
                                    { onGuest(guest.id!!) }
                                } else {
                                    null
                                },
                                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 2.dp),
                            )
                        }
                    }
                    item { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
    }

    if (changeRsvpOpen) {
        ConfirmDialog(
            title = "Change your RSVP?",
            confirm = "Cancel RSVP",
            dismiss = "Not now",
            destructive = true,
            onConfirm = {
                changeRsvpOpen = false
                onRsvp(false)
            },
            onDismiss = { changeRsvpOpen = false },
        )
    }

    if (inviteOpen && state.event != null) {
        FriendPickerSheet(
            title = "Invite people",
            friends = state.friends,
            onDismiss = { inviteOpen = false },
            onConfirm = { ids ->
                inviteOpen = false
                onInvite(ids)
            },
        )
    }
}

/** The one thing to do on someone else's event: say you're going. Once you are, it steps back and offers a way out. */
@Composable
private fun RsvpButton(going: Boolean, onGoing: () -> Unit, onChange: () -> Unit, modifier: Modifier = Modifier) {
    val shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight)
    val reduced = reducedMotion()
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = going,
        transitionSpec = {
            if (reduced) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn(motion.fastEffectsSpec()) + scaleIn(initialScale = 0.96f, animationSpec = motion.fastSpatialSpec())) togetherWith
                    fadeOut(motion.fastEffectsSpec())
            }
        },
        label = "rsvpButtonState",
        modifier = modifier,
    ) { isGoing ->
        if (isGoing) {
            FilledTonalButton(
                onClick = onChange,
                shapes = shapes,
                contentPadding = PaddingValues(horizontal = 24.dp),
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight),
            ) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
                Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
                Text("Going", style = MaterialTheme.typography.titleMediumEmphasized)
                Spacer(Modifier.weight(1f))
                Text("Change RSVP", style = MaterialTheme.typography.labelLarge)
            }
        } else {
            Button(
                onClick = onGoing,
                shapes = shapes,
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight),
            ) { Text("I'm going", style = MaterialTheme.typography.titleMediumEmphasized) }
        }
    }
}
