package dev.blahaj.apollo.ui.auth

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.profile.ImageProcessing
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val USERNAME_REGEX = Regex("^(?=.{3,24}$)[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*$")

private val BIRTHDAY_FORMAT = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK)
private const val OFFLINE = "Couldn't reach Apollo. Check your connection and try again."
private const val AVATAR_FILE_NAME = "onboarding_avatar.jpg"

data class OnboardingUiState(
    val name: String = "",
    val username: String = "",
    val birthday: String? = null,
    val birthdayLabel: String? = null,
    val usernameError: String? = null,
    val birthdayError: String? = null,
    val submitting: Boolean = false,
    val error: String? = null,
    val hasAvatar: Boolean = false,
)

internal sealed interface OnboardingSubmitResult {
    data object AlreadyHasProfile : OnboardingSubmitResult
    data object AvatarUnreadable : OnboardingSubmitResult
    data class Done(
        val error: String? = null,
        val birthdayError: String? = null,
        val usernameError: String? = null,
    ) : OnboardingSubmitResult
}

/** Re-checks the server for an existing profile before sending the PUT, so onboarding can never overwrite one. */
internal suspend fun submitOnboarding(
    repo: ApolloRepository,
    name: String,
    username: String,
    birthday: String,
    avatarPath: String?,
): OnboardingSubmitResult {
    repo.refresh()
    if (repo.me.value != null) return OnboardingSubmitResult.AlreadyHasProfile
    when (val sync = repo.sync.value) {
        is SyncStatus.Error -> return OnboardingSubmitResult.Done(error = sync.message)
        is SyncStatus.Offline -> return OnboardingSubmitResult.Done(error = OFFLINE)
        else -> Unit
    }
    val avatarBytes = if (avatarPath != null) {
        withContext(Dispatchers.IO) {
            runCatching { File(avatarPath).takeIf { it.isFile }?.readBytes() }.getOrNull()
        } ?: return OnboardingSubmitResult.AvatarUnreadable
    } else {
        null
    }
    val result = repo.setProfile(
        name = name,
        username = username,
        birthday = birthday,
        avatarJpeg = avatarBytes,
    )
    return result.fold(
        onSuccess = { OnboardingSubmitResult.Done() },
        onFailure = { throwable ->
            val refusal = (throwable as? ApolloApiException)?.apiMessage.orEmpty()
            when {
                refusal.contains("your age", ignoreCase = true) -> OnboardingSubmitResult.Done(birthdayError = refusal)
                refusal.contains("username", ignoreCase = true) -> OnboardingSubmitResult.Done(usernameError = refusal)
                refusal.isNotBlank() -> OnboardingSubmitResult.Done(error = refusal)
                else -> {
                    // The answer may have been lost after Apollo had already made the profile.
                    repo.refresh()
                    when {
                        repo.me.value != null -> OnboardingSubmitResult.AlreadyHasProfile
                        throwable is IOException -> OnboardingSubmitResult.Done(error = OFFLINE)
                        else -> OnboardingSubmitResult.Done(error = "Couldn't create your profile. Try again.")
                    }
                }
            }
        },
    )
}

@Composable
fun OnboardingScreen(
    repo: ApolloRepository,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var birthdayIso by rememberSaveable { mutableStateOf("") }
    var avatarPath by rememberSaveable { mutableStateOf("") }
    var avatarBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var birthdayError by remember { mutableStateOf<String?>(null) }
    var usernameRefusal by remember { mutableStateOf<String?>(null) }
    var showBirthdayPicker by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val birthdayLabel = remember(birthdayIso) {
        birthdayIso.takeIf { it.isNotEmpty() }?.let { iso ->
            runCatching { LocalDate.parse(iso).format(BIRTHDAY_FORMAT) }.getOrNull()
        }
    }
    val usernameError = if (username.isNotEmpty() && !USERNAME_REGEX.matches(username.trim())) {
        "Use 3-24 letters, numbers, underscores or single interior periods."
    } else {
        usernameRefusal
    }
    val state = OnboardingUiState(
        name = name,
        username = username,
        birthday = birthdayIso.takeIf { it.isNotEmpty() },
        birthdayLabel = birthdayLabel,
        usernameError = usernameError,
        birthdayError = birthdayError,
        submitting = submitting,
        error = error,
        hasAvatar = avatarPath.isNotEmpty(),
    )

    LaunchedEffect(avatarPath) {
        val path = avatarPath
        if (path.isEmpty()) {
            avatarBitmap = null
        } else {
            val decoded = Photos.decode(File(path), ImageProcessing.AVATAR_EDGE)
            if (decoded != null) {
                avatarBitmap = decoded.asImageBitmap()
            } else {
                avatarPath = ""
                avatarBitmap = null
                error = "Couldn't load that photo."
            }
        }
    }

    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                error = null
                val jpeg = ImageProcessing.processAvatar(context, uri)
                if (jpeg == null) {
                    error = "Couldn't load that photo."
                    return@launch
                }
                val savedPath = withContext(Dispatchers.IO) {
                    runCatching {
                        val file = File(context.cacheDir, AVATAR_FILE_NAME)
                        val temp = File(context.cacheDir, "$AVATAR_FILE_NAME.tmp")
                        temp.writeBytes(jpeg)
                        if (file.exists()) file.delete()
                        if (!temp.renameTo(file)) {
                            file.writeBytes(jpeg)
                            temp.delete()
                        }
                        file.absolutePath
                    }.getOrNull()
                }
                if (savedPath == null) {
                    error = "Couldn't save that photo."
                } else {
                    avatarPath = savedPath
                }
            }
        }
    }

    BackHandler { showSignOutDialog = true }

    Surface(modifier = modifier.fillMaxSize()) {
        OnboardingContent(
            state = state,
            avatarBitmap = avatarBitmap,
            onNameChange = { value ->
                name = value
                error = null
            },
            onUsernameChange = { value ->
                username = value.trim().removePrefix("@")
                usernameRefusal = null
                error = null
            },
            onPickBirthday = { showBirthdayPicker = true },
            onPickAvatar = {
                pickAvatar.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onSubmit = {
                val trimmedName = name.trim()
                val trimmedUsername = username.trim()
                val birthday = birthdayIso
                if (
                    trimmedName.isNotEmpty() &&
                    USERNAME_REGEX.matches(trimmedUsername) &&
                    birthday.isNotEmpty() &&
                    !submitting
                ) {
                    submitting = true
                    error = null
                    birthdayError = null
                    usernameRefusal = null
                    val fileToDelete = avatarPath
                    scope.launch {
                        when (
                            val result = submitOnboarding(
                                repo = repo,
                                name = trimmedName,
                                username = trimmedUsername,
                                birthday = birthday,
                                avatarPath = avatarPath.takeIf { it.isNotEmpty() },
                            )
                        ) {
                            OnboardingSubmitResult.AlreadyHasProfile -> {
                                submitting = false
                                if (fileToDelete.isNotEmpty()) {
                                    withContext(Dispatchers.IO) { File(fileToDelete).delete() }
                                }
                                avatarPath = ""
                                avatarBitmap = null
                            }
                            OnboardingSubmitResult.AvatarUnreadable -> {
                                submitting = false
                                error = "Couldn't load that photo."
                            }
                            is OnboardingSubmitResult.Done -> {
                                submitting = false
                                if (result.birthdayError != null) birthdayError = result.birthdayError
                                usernameRefusal = result.usernameError
                                if (result.error != null) error = result.error
                                if (result == OnboardingSubmitResult.Done()) {
                                    if (fileToDelete.isNotEmpty()) {
                                        withContext(Dispatchers.IO) { File(fileToDelete).delete() }
                                    }
                                    avatarPath = ""
                                    avatarBitmap = null
                                }
                            }
                        }
                    }
                }
            },
            onUseAnotherSignIn = { showSignOutDialog = true },
        )
    }

    if (showBirthdayPicker) {
        BirthdayPickerDialog(
            initialIso = birthdayIso.takeIf { it.isNotEmpty() },
            onDismiss = { showBirthdayPicker = false },
            onConfirm = { iso, _ ->
                birthdayIso = iso
                birthdayError = null
                showBirthdayPicker = false
            },
        )
    }

    if (showSignOutDialog) {
        ConfirmDialog(
            title = "Sign out?",
            body = "No profile has been made yet. You can sign in with another account, or come back to this one later.",
            confirm = "Sign out",
            onConfirm = {
                showSignOutDialog = false
                onSignOut()
            },
            onDismiss = { showSignOutDialog = false },
            destructive = true,
        )
    }
}

@Composable
fun OnboardingContent(
    state: OnboardingUiState,
    avatarBitmap: ImageBitmap? = null,
    onNameChange: (String) -> Unit = {},
    onUsernameChange: (String) -> Unit = {},
    onPickBirthday: () -> Unit = {},
    onPickAvatar: () -> Unit = {},
    onSubmit: () -> Unit = {},
    onUseAnotherSignIn: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val usernameValid = USERNAME_REGEX.matches(state.username.trim())
    val canSubmit = state.name.trim().isNotEmpty() && usernameValid && state.birthday != null && !state.submitting
    Surface(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text(
                text = "Set up your profile",
                style = MaterialTheme.typography.displaySmallEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "This sign-in is new to Apollo. If you already have an account, for example with Apple on iPhone, " +
                    "use its token instead, or you'll end up with two.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(120.dp)
                    .clickable(role = Role.Button, onClick = onPickAvatar)
                    .semantics { contentDescription = "Add profile photo" },
                contentAlignment = Alignment.Center,
            ) {
                if (avatarBitmap != null) {
                    Image(
                        bitmap = avatarBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(scheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        val initial = state.name.trim().firstOrNull()?.uppercaseChar()?.toString()
                        if (initial != null) {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.displayMediumEmphasized,
                                color = scheme.onSecondaryContainer,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_person),
                                contentDescription = null,
                                tint = scheme.onSecondaryContainer,
                                modifier = Modifier.size(48.dp),
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer)
                        .border(3.dp, scheme.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_photo_camera),
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            LabeledField(
                label = "Display name",
                value = state.name,
                onValueChange = onNameChange,
                placeholder = "Your name",
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                enabled = !state.submitting,
            )
            Spacer(Modifier.height(16.dp))
            LabeledField(
                label = "Username",
                value = state.username,
                onValueChange = onUsernameChange,
                placeholder = "username",
                prefix = "@",
                helper = "Use 3-24 letters, numbers, underscores or single interior periods.",
                error = state.usernameError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                enabled = !state.submitting,
            )
            Spacer(Modifier.height(16.dp))
            Box {
                LabeledField(
                    label = "Birthday",
                    value = state.birthdayLabel.orEmpty(),
                    onValueChange = {},
                    placeholder = "Choose a date",
                    helper = "Only your age can be shown, and Privacy settings decide who sees it.",
                    error = state.birthdayError,
                    singleLine = true,
                    readOnly = true,
                    enabled = !state.submitting,
                    trailing = { Icon(painter = painterResource(R.drawable.ic_calendar_month), contentDescription = null) },
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = !state.submitting, role = Role.Button, onClick = onPickBirthday)
                        .semantics { contentDescription = "Pick birthday" },
                )
            }
            if (state.error != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = state.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(24.dp))
            Button(
                shapes = ButtonDefaults.shapes(),
                onClick = onSubmit,
                enabled = canSubmit && !state.submitting,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                if (state.submitting) {
                    ButtonLoading()
                } else {
                    Text("Create profile", style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = onUseAnotherSignIn,
                enabled = !state.submitting,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Use a different account") }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BirthdayPickerDialog(
    initialIso: String?,
    onDismiss: () -> Unit,
    onConfirm: (iso: String, label: String) -> Unit,
) {
    val initialMillis = remember(initialIso) {
        initialIso?.let { runCatching { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull() }
    }
    val today = remember { LocalDate.now() }
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialMillis,
        yearRange = 1900..today.year,
        // Typing a birthday beats paging back through decades; the calendar is one tap away.
        initialDisplayMode = DisplayMode.Input,
        selectableDates = remember(today) {
            object : SelectableDates {
                private val end = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= end
            }
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = pickerState.selectedDateMillis != null,
                onClick = {
                    val millis = pickerState.selectedDateMillis
                    if (millis != null) {
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onConfirm(date.toString(), date.format(BIRTHDAY_FORMAT))
                    }
                },
            ) { Text("OK") }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
        },
    ) {
        DatePicker(state = pickerState)
    }
}
