package dev.blahaj.apollo.ui.profile

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.nav.LocalPaneBack
import dev.blahaj.apollo.ui.nav.PageBackHandler
import dev.blahaj.apollo.client.ProfileDetailResponse
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.events.datePickerUtcMillis
import dev.blahaj.apollo.ui.events.localDateFromPickerUtcMillis
import dev.blahaj.apollo.ui.events.serverText
import dev.blahaj.apollo.ui.nav.PaneBack
import dev.blahaj.apollo.ui.nav.pageInset
import dev.blahaj.apollo.ui.theme.Space
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.launch

data class EditProfileUiState(
    val snapshot: EditProfileSnapshot? = null,
    val userId: String = "",
    val name: String = "",
    val revision: String? = null,
    val ownStories: List<Story> = emptyList(),
    val pinnedIds: Set<String> = emptySet(),
    val isDemo: Boolean = false,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val birthdayServerError: String? = null,
    val error: String? = null,
    val avatarBitmap: Bitmap? = null,
    val sync: SyncStatus = SyncStatus.Idle,
)

internal val EditProfileFormSaver = listSaver<EditProfileForm, Any>(
    save = {
        listOf(
            it.name,
            it.username,
            it.birthday.orEmpty(),
            it.bio,
            it.avatarPath.orEmpty(),
        )
    },
    restore = {
        EditProfileForm(
            name = it[0] as String,
            username = it[1] as String,
            birthday = (it[2] as String).takeIf { value -> value.isNotEmpty() },
            bio = it[3] as String,
            avatarPath = (it[4] as String).takeIf { value -> value.isNotEmpty() },
        )
    },
)

@Composable
fun EditProfileScreen() {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val me by repo.me.collectAsStateWithLifecycle()
    val appState by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()

    var detail by remember { mutableStateOf<ProfileDetailResponse?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var bioBaseline by remember { mutableStateOf<String?>(null) }
    var pinOverrides by rememberSaveable { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var attempted by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var serverBirthdayError by remember { mutableStateOf<String?>(null) }
    var initialized by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable(stateSaver = EditProfileFormSaver) {
        mutableStateOf(EditProfileForm(name = "", username = "", birthday = null, bio = ""))
    }

    LaunchedEffect(repo) { if (repo.state.value == null) repo.refresh() }
    LaunchedEffect(me?.id, reloadKey) {
        val id = me?.id
        if (id == null) {
            loaded = false
            return@LaunchedEffect
        }
        loaded = false
        loadError = null
        repo.getProfile(id)
            .onSuccess {
                detail = it
                bioBaseline = it.bio.orEmpty()
                loaded = true
            }
            .onFailure {
                loadError = it.serverText()
                loaded = false
            }
    }

    val snapshot = if (loaded && loadError == null && me != null && detail != null && bioBaseline != null) {
        val profile = me!!
        EditProfileSnapshot(
            name = profile.name,
            username = profile.username,
            birthday = profile.birthday,
            bio = bioBaseline.orEmpty(),
        )
    } else {
        null
    }
    LaunchedEffect(snapshot) {
        if (!initialized && snapshot != null) {
            form = EditProfileForm(
                name = snapshot.name,
                username = snapshot.username,
                birthday = snapshot.birthday,
                bio = snapshot.bio,
            )
            initialized = true
        }
    }
    LaunchedEffect(form.avatarPath) {
        val path = form.avatarPath ?: return@LaunchedEffect
        if (PhotoCache.usable(path) == null) {
            form = form.copy(avatarPath = null)
            snackbar.show(PhotoCache.AVATAR_LOST)
        }
    }
    val avatarBitmap by produceState<Bitmap?>(initialValue = null, form.avatarPath) {
        value = form.avatarPath?.let { path -> PhotoCache.usable(path)?.let { Photos.decode(it, 512) } }
    }

    fun save() {
        val base = snapshot ?: return
        if (saving) return
        attempted = true
        val error = form.validate()
        if (error != null) return
        saving = true
        serverBirthdayError = null
        scope.launch {
            when (val outcome = saveProfileChanges(repo, base, form)) {
                SaveOutcome.Success -> {
                    saving = false
                    bioBaseline = form.bio
                    PhotoCache.delete(form.avatarPath)
                    form = form.copy(avatarPath = null)
                    val suffix = if (repo.isDemo) " (demo)" else ""
                    snackbar.show("Profile updated$suffix")
                    navigator.back()
                }
                is SaveOutcome.Partial -> {
                    saving = false
                    if (outcome.profileSaved) {
                        // Profile (and any new photo) saved; bio failed, keep baseline for retry.
                        PhotoCache.delete(form.avatarPath)
                        form = form.copy(avatarPath = null)
                        if (outcome.message.contains("Check your age.")) serverBirthdayError = "Check your age."
                        snackbar.show(outcome.message, "Retry") { save() }
                    } else {
                        bioBaseline = form.bio
                        if (outcome.message.contains("Check your age.")) serverBirthdayError = "Check your age."
                        snackbar.show(outcome.message, "Retry") { save() }
                    }
                }
                is SaveOutcome.Failed -> {
                    saving = false
                    if (outcome.message.contains("Check your age.")) serverBirthdayError = "Check your age."
                    if (outcome.message.startsWith("Your new photo is no longer available")) {
                        PhotoCache.delete(form.avatarPath)
                        form = form.copy(avatarPath = null)
                        snackbar.show(outcome.message)
                    } else {
                        snackbar.show(outcome.message, "Retry") { save() }
                    }
                }
            }
        }
    }

    fun togglePin(storyId: String, pinned: Boolean) {
        val previous = pinOverrides[storyId]
        pinOverrides = pinOverrides + (storyId to pinned)
        scope.launch {
            repo.setStoryPinned(storyId, pinned)
                .onFailure { failure ->
                    pinOverrides = if (previous == null) {
                        pinOverrides - storyId
                    } else {
                        pinOverrides + (storyId to previous)
                    }
                    snackbar.show(failure.serverText(), "Retry") { togglePin(storyId, pinned) }
                }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val jpeg = ImageProcessing.processAvatar(context, uri)
                if (jpeg == null) {
                    snackbar.show("Couldn't use that photo.")
                    return@launch
                }
                val file = PhotoCache.newFile(context, "avatars", "avatar-${UUID.randomUUID()}.jpg")
                if (!PhotoCache.write(file, jpeg)) {
                    snackbar.show("Couldn't save that photo.")
                    return@launch
                }
                val previous = form.avatarPath
                form = form.copy(avatarPath = file.absolutePath)
                if (previous != null && previous != file.absolutePath) PhotoCache.delete(previous)
            }
        }
    }

    val basePins = detail?.pins?.map { it.id }.orEmpty().toSet()
    val pinnedIds = basePins.toMutableSet().apply {
        pinOverrides.forEach { (id, pinned) -> if (pinned) add(id) else remove(id) }
    }
    val ownStories = appState?.stories?.filter { it.author == me?.id }.orEmpty()
    val currentSync = sync
    val uiState = when {
        loadError != null -> EditProfileUiState(
            isDemo = repo.isDemo,
            error = loadError,
            sync = currentSync,
        )
        snapshot != null -> EditProfileUiState(
            snapshot = snapshot,
            userId = me?.id.orEmpty(),
            name = me?.name.orEmpty(),
            revision = me?.revision,
            ownStories = ownStories,
            pinnedIds = pinnedIds,
            isDemo = repo.isDemo,
            loading = false,
            saving = saving,
            birthdayServerError = serverBirthdayError,
            avatarBitmap = avatarBitmap,
            sync = currentSync,
        )
        currentSync is SyncStatus.Error && me == null -> EditProfileUiState(
            isDemo = repo.isDemo,
            error = currentSync.message,
            sync = currentSync,
        )
        else -> EditProfileUiState(isDemo = repo.isDemo, loading = true, sync = currentSync)
    }

    EditProfileContent(
        state = uiState,
        form = form,
        onFormChange = { form = it },
        onBack = {
            PhotoCache.delete(form.avatarPath)
            navigator.back()
        },
        onRetry = {
            reloadKey++
            scope.launch { repo.refresh() }
        },
        onSave = { save() },
        onPickPhoto = {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onTogglePin = { storyId, pinned -> togglePin(storyId, pinned) },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditProfileContent(
    state: EditProfileUiState,
    form: EditProfileForm,
    onFormChange: (EditProfileForm) -> Unit,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onSave: () -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onTogglePin: (String, Boolean) -> Unit = { _, _ -> },
) {
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showDiscard by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showPins by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }

    val snapshot = state.snapshot
    val changed = snapshot != null && (profileChanged(snapshot, form) || bioChanged(snapshot, form))
    val formError = form.validate()
    val valid = formError == null
    val avatarBitmap: Bitmap? = state.avatarBitmap
    val birthday = parseBirthday(form.birthday)
    val birthdayMessage = state.birthdayServerError
        ?: if (attempted || form.birthday == null) birthdayError(form.birthday) else null

    PageBackHandler(enabled = changed && !showDatePicker && !showPins && !showDiscard) {
        showDiscard = true
    }

    if (showDiscard) {
        ConfirmDialog(
            title = "Discard changes?",
            body = "Your edits won't be saved.",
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
        val initial = birthday ?: LocalDate.of(2000, 1, 1)
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = datePickerUtcMillis(initial))
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val date = localDateFromPickerUtcMillis(millis)
                        onFormChange(form.copy(birthday = date.toString()))
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { showDatePicker = false }) { Text("Cancel") } },
        ) { DatePicker(state = pickerState) }
    }

    if (showPins) {
        ApolloSheet(
            title = "Pinned stories",
            onDismiss = { showPins = false },
            fullHeight = state.ownStories.size > 4,
        ) {
            if (state.ownStories.isEmpty()) {
                Text(
                    text = "You haven't posted a story yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    state.ownStories.forEachIndexed { index, story ->
                        val pinned = story.id in state.pinnedIds
                        SegItem(
                            index = index,
                            count = state.ownStories.size,
                            title = story.text?.takeIf { it.isNotBlank() } ?: "Story",
                            supporting = if (pinned) "Pinned" else "Not pinned",
                            leading = { SegIcon(R.drawable.ic_keep) },
                            trailing = { Switch(checked = pinned, onCheckedChange = null) },
                            onClick = { onTogglePin(story.id, !pinned) },
                            inSheet = true,
                        )
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = scheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ApolloTopBar(
                title = "Edit profile",
                large = false,
                // There must always be a way out of the changes.
                close = LocalPaneBack.current != PaneBack.Back,
                scrollBehavior = scrollBehavior,
                onBack = { if (changed) showDiscard = true else onBack() },
                actions = {
                    if (state.isDemo) DemoChip()
                    if (state.snapshot != null && !state.loading) {
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            onClick = {
                                attempted = true
                                if (valid) onSave()
                            },
                            enabled = changed && valid && !state.saving,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .height(40.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                        ) {
                            if (state.saving) ButtonLoading() else Text("Save")
                        }
                    }
                },
            )
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
        ) {
            OfflineBanner(sync = state.sync, onRetry = onRetry)
            when {
                state.loading || snapshot == null -> {
                    if (state.error != null) {
                        EmptyState(
                            icon = R.drawable.ic_error,
                            shape = MaterialShapes.SoftBurst,
                            title = "Couldn't load your profile",
                            body = state.error,
                            button = "Try again",
                            onButton = onRetry,
                            isError = true,
                        )
                    } else {
                        CenterLoading(modifier = Modifier.fillMaxSize())
                    }
                }
                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(horizontal = pageInset + 16.dp)
                        .padding(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Spacer(Modifier.height(8.dp))
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(modifier = Modifier.size(120.dp)) {
                            if (avatarBitmap != null) {
                                Image(
                                    bitmap = avatarBitmap.asImageBitmap(),
                                    contentDescription = "New profile photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape),
                                )
                            } else {
                                Avatar(
                                    userId = state.userId,
                                    name = form.name.ifBlank { state.name },
                                    size = 120.dp,
                                    revision = state.revision,
                                )
                            }
                            FilledIconButton(
                                onClick = onPickPhoto,
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .semantics { contentDescription = "Change profile photo" },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_photo_camera),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    LabeledField(
                        label = "Display name",
                        value = form.name,
                        onValueChange = { onFormChange(form.copy(name = it)) },
                        error = form.nameError(),
                    )
                    val unameError = when {
                        form.username.isNotEmpty() && !isValidUsername(form.username) -> USERNAME_HELPER
                        attempted && !isValidUsername(form.username) -> USERNAME_HELPER
                        else -> null
                    }
                    LabeledField(
                        label = "Username",
                        value = form.username,
                        onValueChange = { onFormChange(form.copy(username = it)) },
                        prefix = "@",
                        helper = USERNAME_HELPER,
                        error = unameError,
                    )
                    Column {
                        Text(
                            text = "Birthday",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(scheme.surfaceContainerHigh)
                                .clickable { showDatePicker = true }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_calendar_month),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = birthday?.let { formatBirthday(it) } ?: "Pick your birthday",
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (birthday != null) scheme.onSurface else scheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_unfold_more),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (birthdayMessage != null) {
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
                                    text = birthdayMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.error,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lock),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = BIRTHDAY_HELPER,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    LabeledField(
                        label = "Bio",
                        value = form.bio,
                        onValueChange = { value ->
                            if (value.length <= 160) onFormChange(form.copy(bio = value))
                        },
                        singleLine = false,
                        counter = "${form.bio.length}/160",
                        helper = BIO_HELPER,
                    )
                    SegItem(
                        index = 0,
                        count = 1,
                        title = "Pinned stories",
                        supporting = "Changes save immediately.",
                        leading = { SegIcon(R.drawable.ic_keep) },
                        trailing = {
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                            )
                        },
                        onClick = { showPins = true },
                    )
                }
            }
        }
    }
}
