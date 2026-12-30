package dev.blahaj.apollo.ui.events

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.nav.PageBackHandler
import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.Choice
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.ConnectedChoice
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.pageInset
import dev.blahaj.apollo.ui.nav.pagePadding
import dev.blahaj.apollo.ui.profile.PhotoCache
import dev.blahaj.apollo.ui.theme.Space
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.launch

data class NewEventForm(
    val title: String = "",
    val location: String = "",
    val dateEpochDay: Long,
    val hour: Int,
    val minute: Int = 0,
    val visibility: String = "friends",
    val invitees: List<String> = emptyList(),
    val photoPath: String? = null,
)

internal val NewEventFormSaver = listSaver<NewEventForm, Any>(
    save = {
        listOf(
            it.title,
            it.location,
            it.dateEpochDay,
            it.hour,
            it.minute,
            it.visibility,
            ArrayList(it.invitees),
            it.photoPath.orEmpty(),
        )
    },
    restore = {
        NewEventForm(
            title = it[0] as String,
            location = it[1] as String,
            dateEpochDay = it[2] as Long,
            hour = it[3] as Int,
            minute = it[4] as Int,
            visibility = it[5] as String,
            invitees = (it[6] as List<*>).filterIsInstance<String>(),
            photoPath = (it[7] as String).takeIf { value -> value.isNotEmpty() },
        )
    },
)

data class NewEventUiState(
    val friends: List<UserProfile> = emptyList(),
    val isDemo: Boolean = false,
    val creating: Boolean = false,
    val nameError: String? = null,
    val placeError: String? = null,
    val dateError: String? = null,
    val error: String? = null,
    val coverBitmap: Bitmap? = null,
    val sync: SyncStatus = SyncStatus.Idle,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NewEventScreen(epochDay: Long? = null, invitee: String? = null) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val retry: () -> Unit = { scope.launch { repo.refresh() } }
    val state by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()

    val initial = remember {
        val next = nextFullHour(System.currentTimeMillis() / 1000)
        NewEventForm(
            dateEpochDay = epochDay ?: next.toLocalDate().toEpochDay(),
            hour = next.hour,
            minute = 0,
            invitees = listOfNotNull(invitee),
        )
    }
    var form by rememberSaveable(stateSaver = NewEventFormSaver) { mutableStateOf(initial) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var serverError by remember { mutableStateOf<String?>(null) }
    val clientId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    val submitter = remember(clientId) { NewEventSubmitter(clientId) }
    val latestForm by rememberUpdatedState(form)

    fun updateForm(next: NewEventForm) {
        val oldPath = form.photoPath
        if (oldPath != null && oldPath != next.photoPath) PhotoCache.delete(oldPath)
        form = next
    }

    LaunchedEffect(form.photoPath) {
        val path = form.photoPath ?: return@LaunchedEffect
        if (PhotoCache.usable(path) == null) {
            form = form.copy(photoPath = null)
            snackbar.show(PhotoCache.COVER_LOST)
        }
    }
    val coverBitmap by produceState<Bitmap?>(initialValue = null, form.photoPath) {
        value = form.photoPath?.let { path -> PhotoCache.usable(path)?.let { Photos.decode(it, Photos.UPLOAD_EDGE) } }
    }

    val date = LocalDate.ofEpochDay(form.dateEpochDay)
    val epochSeconds = epochSecondsFor(date, form.hour, form.minute)
    val validation = if (attempted) validateNewEvent(form.title, form.location, epochSeconds, System.currentTimeMillis() / 1000) else null
    val invalid = validation as? NewEventCheck.Invalid

    fun submit() {
        if (creating) return
        val current = latestForm
        val currentDate = LocalDate.ofEpochDay(current.dateEpochDay)
        val currentEpoch = epochSecondsFor(currentDate, current.hour, current.minute)
        val now = System.currentTimeMillis() / 1000
        val check = validateNewEvent(current.title, current.location, currentEpoch, now)
        if (check is NewEventCheck.Invalid) {
            attempted = true
            return
        }
        attempted = true
        creating = true
        serverError = null
        scope.launch {
            val path = current.photoPath
            val bytes = path?.let { PhotoCache.readBytes(File(it)) }
            if (path != null && (bytes == null || bytes.isEmpty())) {
                creating = false
                updateForm(current.copy(photoPath = null))
                snackbar.show(PhotoCache.COVER_LOST)
                return@launch
            }
            val photoBase64 = bytes?.let { Base64.getEncoder().encodeToString(it) }
            val result = submitter.submit(repo, current, photoBase64)
            if (result == null) {
                creating = false
                return@launch
            }
            result.onSuccess { id ->
                creating = false
                PhotoCache.delete(current.photoPath)
                if (submitter.olderVersion) snackbar.show("This event was already created before your last changes. Check it, or cancel it and make a new one.")
                navigator.replaceWith(Route.EventDetail(id))
            }.onFailure { error ->
                creating = false
                serverError = error.serverText()
                snackbar.show(error.serverText(), "Retry") { submit() }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val jpeg = Photos.jpeg(context, uri, Photos.UPLOAD_EDGE, quality = 85)
                if (jpeg == null) {
                    snackbar.show("Couldn't use that photo.")
                    return@launch
                }
                val file = PhotoCache.newFile(context, "event_covers", "cover-${UUID.randomUUID()}.jpg")
                if (!PhotoCache.write(file, jpeg)) {
                    snackbar.show("Couldn't save that photo.")
                    return@launch
                }
                updateForm(form.copy(photoPath = file.absolutePath))
            }
        }
    }

    val appState = state
    val uiState = NewEventUiState(
        friends = appState?.friends.orEmpty(),
        isDemo = repo.isDemo,
        creating = creating,
        nameError = invalid?.nameError,
        placeError = invalid?.placeError,
        dateError = invalid?.dateError,
        error = if (appState == null) (sync as? SyncStatus.Error)?.message else null,
        coverBitmap = coverBitmap,
        sync = sync,
    )

    val syncError = sync as? SyncStatus.Error
    if (appState == null && syncError != null) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = { ApolloTopBar(title = "New event", close = true, onBack = { navigator.back() }) },
        ) { inner ->
            Column(Modifier.fillMaxSize().padding(inner)) {
                OfflineBanner(sync = sync, onRetry = retry)
                EmptyState(
                    icon = R.drawable.ic_error,
                    shape = MaterialShapes.SoftBurst,
                    title = "Couldn't load your friends",
                    body = uiState.error ?: "Check your connection and try again.",
                    button = "Try again",
                    onButton = retry,
                    isError = true,
                )
            }
        }
        return
    }

    NewEventContent(
        state = uiState,
        form = form,
        onFormChange = { updateForm(it) },
        initialForm = initial,
        onBack = {
            PhotoCache.delete(form.photoPath)
            navigator.back()
        },
        onCreate = { submit() },
        onPickPhoto = {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onRetry = retry,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewEventContent(
    state: NewEventUiState,
    form: NewEventForm,
    onFormChange: (NewEventForm) -> Unit,
    onBack: () -> Unit = {},
    onCreate: () -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onRetry: () -> Unit = {},
    initialForm: NewEventForm = form,
) {
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val uriHandler = LocalUriHandler.current
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var showInviteSheet by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }

    val date = LocalDate.ofEpochDay(form.dateEpochDay)
    val dateLabel = date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK))
    val timeLabel = "%02d:%02d".format(form.hour, form.minute)
    val helper = missingEventHelper(form.title, form.location) ?: state.dateError
    val dirty = form != initialForm
    val coverBitmap: Bitmap? = state.coverBitmap

    fun requestClose() {
        if (dirty) showDiscard = true else onBack()
    }

    PageBackHandler(enabled = dirty && !showDatePicker && !showTimePicker && !showLocationSheet && !showInviteSheet && !showDiscard) {
        showDiscard = true
    }

    if (showDiscard) {
        ConfirmDialog(
            title = "Discard event?",
            body = "Your changes won't be saved.",
            confirm = "Discard",
            destructive = true,
            onConfirm = {
                showDiscard = false
                onBack()
            },
            onDismiss = { showDiscard = false },
        )
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = datePickerUtcMillis(date))
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        onFormChange(form.copy(dateEpochDay = localDateFromPickerUtcMillis(millis).toEpochDay()))
                    }
                    showDatePicker = false
                }, shapes = ButtonDefaults.shapes()) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
        ) { DatePicker(state = pickerState) }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(initialHour = form.hour, initialMinute = form.minute, is24Hour = true)
        TimePickerDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select time", style = MaterialTheme.typography.labelMedium) },
            confirmButton = {
                TextButton(onClick = {
                    onFormChange(form.copy(hour = timeState.hour, minute = timeState.minute))
                    showTimePicker = false
                }, shapes = ButtonDefaults.shapes()) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
        ) { TimePicker(state = timeState) }
    }

    if (showLocationSheet) {
        LocationSheet(
            initial = form.location,
            onDismiss = { showLocationSheet = false },
            onConfirm = { location ->
                onFormChange(form.copy(location = location))
                showLocationSheet = false
            },
            onOpenMaps = { text ->
                runCatching { uriHandler.openUri("geo:0,0?q=${encodeGeoQuery(text)}") }
            },
        )
    }

    if (showInviteSheet) {
        FriendPickerSheet(
            title = "Invite people",
            friends = state.friends,
            initialSelected = form.invitees,
            onDismiss = { showInviteSheet = false },
            onConfirm = { ids ->
                onFormChange(form.copy(invitees = ids))
                showInviteSheet = false
            },
        )
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = scheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ApolloTopBar(
                title = "New event",
                scrollBehavior = scrollBehavior,
                close = true,
                onBack = { requestClose() },
                actions = { if (state.isDemo) DemoChip() },
            )
        },
        bottomBar = {
            Surface(color = scheme.surface) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = pageInset + 16.dp, vertical = 8.dp),
                ) {
                    if (helper != null) {
                        Text(
                            text = helper,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    Button(
                        onClick = onCreate,
                        enabled = !state.creating,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .semantics { if (state.creating) contentDescription = "Creating event" },
                        contentPadding = PaddingValues(horizontal = 24.dp),
                    ) {
                        if (state.creating) ButtonLoading() else Text("Create event")
                    }
                }
            }
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
        ) {
            OfflineBanner(sync = state.sync, onRetry = onRetry)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = pagePadding(bottom = 24.dp),
            ) {
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        val shapes = listOf(
                            ListItemDefaults.segmentedShapes(0, 2),
                            ListItemDefaults.segmentedShapes(1, 2),
                        )
                        val colors = ListItemDefaults.segmentedColors(
                            containerColor = scheme.surfaceContainerHigh,
                        )
                        LabeledField(
                            label = "Event name",
                            value = form.title,
                            onValueChange = { onFormChange(form.copy(title = it)) },
                            placeholder = "What are you planning?",
                            error = state.nameError,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        )
                        Spacer(Modifier.height(14.dp))
                        SegmentedListItem(
                            shapes = shapes[0],
                            colors = colors,
                            contentPadding = PaddingValues(12.dp),
                        ) {
                            Column {
                                Text(
                                    text = "Date and time",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface,
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(onClick = { showDatePicker = true }, shapes = ButtonDefaults.shapes()) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_calendar_month),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(dateLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    FilledTonalButton(onClick = { showTimePicker = true }, shapes = ButtonDefaults.shapes()) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_schedule),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(timeLabel, maxLines = 1)
                                    }
                                }
                                if (state.dateError != null) {
                                    Row(
                                        modifier = Modifier.padding(top = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_error),
                                            contentDescription = null,
                                            tint = scheme.error,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = state.dateError,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.error,
                                        )
                                    }
                                }
                            }
                        }
                        SegmentedListItem(
                            onClick = { showLocationSheet = true },
                            shapes = shapes[1],
                            colors = colors,
                            leadingContent = { SegIcon(R.drawable.ic_location_on) },
                            trailingContent = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_right),
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                )
                            },
                        ) {
                            Column {
                                Text(
                                    text = "Location",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                                Text(
                                    text = form.location.ifBlank { "Choose a place" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (form.location.isBlank()) scheme.onSurfaceVariant else scheme.onSurface,
                                )
                                if (state.placeError != null) {
                                    Text(
                                        text = state.placeError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    Text(
                        text = "Guest access",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
                    )
                }
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        ConnectedChoice(
                            options = listOf(
                                Choice("Private", R.drawable.ic_lock),
                                Choice("Friends", R.drawable.ic_group),
                                Choice("Public", R.drawable.ic_public),
                            ),
                            selected = VISIBILITY_OPTIONS.indexOf(form.visibility).coerceAtLeast(0),
                            onSelect = { index ->
                                onFormChange(form.copy(visibility = VISIBILITY_OPTIONS[index]))
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = visibilityHelper(form.visibility),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .padding(top = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        val colors = ListItemDefaults.segmentedColors(containerColor = scheme.surfaceContainerHigh)
                        SegmentedListItem(
                            onClick = { showInviteSheet = true },
                            shapes = ListItemDefaults.segmentedShapes(0, 2),
                            colors = colors,
                            leadingContent = { SegIcon(R.drawable.ic_group_add) },
                            trailingContent = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_right),
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                )
                            },
                        ) {
                            Column {
                                Text("Invite people", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (form.invitees.isEmpty()) "Optional" else "${form.invitees.size} invited",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                        SegmentedListItem(
                            onClick = onPickPhoto,
                            shapes = ListItemDefaults.segmentedShapes(1, 2),
                            colors = colors,
                            leadingContent = { SegIcon(R.drawable.ic_photo_library) },
                            trailingContent = {
                                if (form.photoPath != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (coverBitmap != null) {
                                            Image(
                                                bitmap = coverBitmap.asImageBitmap(),
                                                contentDescription = "Cover photo",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(56.dp)
                                                    .clip(RoundedCornerShape(12.dp)),
                                            )
                                        }
                                        IconButton(onClick = { onFormChange(form.copy(photoPath = null)) }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_close),
                                                contentDescription = "Remove cover photo",
                                            )
                                        }
                                    }
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = null,
                                        tint = scheme.onSurfaceVariant,
                                    )
                                }
                            },
                        ) {
                            Column {
                                Text("Add cover photo", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (form.photoPath == null) "Optional" else "Cover added",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocationSheet(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onOpenMaps: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    ApolloSheet(
        title = "Location",
        onDismiss = onDismiss,
        action = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Use") }
        },
    ) {
        LabeledField(
            label = "Place",
            value = text,
            onValueChange = { text = it },
            placeholder = "Where is it?",
        )
        Spacer(Modifier.height(12.dp))
        TextButton(
            onClick = { onConfirm(text.trim()) },
            enabled = text.isNotBlank(),
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (text.isBlank()) "Use a place" else "Use '${text.trim()}'")
        }
        if (text.isNotBlank()) {
            TextButton(
                onClick = { onOpenMaps(text.trim()) },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Open Maps to check") }
        }
    }
}
