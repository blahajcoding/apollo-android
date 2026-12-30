package dev.blahaj.apollo.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.client.PRIVACY_AUDIENCES
import dev.blahaj.apollo.client.ProfilePrivacy
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.UnsupportedIcon
import dev.blahaj.apollo.ui.events.serverText
import dev.blahaj.apollo.ui.nav.pagePadding
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProfilePrivacyUiState(
    val appState: AppState? = null,
    val isDemo: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val sync: SyncStatus = SyncStatus.Idle,
)

@Composable
fun ProfilePrivacyScreen() {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val appState by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    LaunchedEffect(repo) { if (repo.state.value == null) repo.refresh() }
    var unblocking by remember { mutableStateOf<UserProfile?>(null) }
    val currentSync = sync
    // A change shows at once and goes away again if the server refuses it.
    val edits = remember(repo) { mutableStateMapOf<String, (AppState) -> AppState>() }
    fun change(setting: String, shown: (AppState) -> AppState, save: suspend () -> Result<*>) {
        edits[setting] = shown
        scope.launch {
            // Leaving the page right after a change must not stop it from being saved.
            withContext(NonCancellable) {
                val result = save()
                if (edits[setting] === shown) edits.remove(setting)
                result.onFailure { snackbar.show("Couldn't save. ${it.serverText()}") }
            }
        }
    }
    val uiState = when {
        appState != null -> ProfilePrivacyUiState(
            appState = appState?.let { edits.values.fold(it) { shown, edit -> edit(shown) } },
            isDemo = repo.isDemo,
            sync = currentSync,
        )
        currentSync is SyncStatus.Error -> ProfilePrivacyUiState(
            error = currentSync.message,
            isDemo = repo.isDemo,
            sync = currentSync,
        )
        else -> ProfilePrivacyUiState(loading = true, isDemo = repo.isDemo, sync = currentSync)
    }
    ProfilePrivacyContent(
        state = uiState,
        onBack = { navigator.back() },
        onRetry = { scope.launch { repo.refresh() } },
        onAge = { to -> change("age", { it.privacy { copy(age = to) } }) { repo.setPrivacy(age = to) } },
        onBio = { to -> change("bio", { it.privacy { copy(bio = to) } }) { repo.setPrivacy(bio = to) } },
        onFriendCount = { to -> change("friendCount", { it.privacy { copy(friendCount = to) } }) { repo.setPrivacy(friendCount = to) } },
        onMessages = { to -> change("messages", { it.privacy { copy(messages = to) } }) { repo.setPrivacy(messages = to) } },
        onTyping = { to ->
            change("typing", { it.copy(chatActivity = it.chatActivity?.copy(typing = to)) }) { repo.setChatActivity(typing = to) }
        },
        onReceipts = { to ->
            change("receipts", { it.copy(chatActivity = it.chatActivity?.copy(receipts = to)) }) { repo.setChatActivity(receipts = to) }
        },
        onMuteBlasts = { to -> change("blasts", { it.copy(blast = it.blast?.copy(muted = to)) }) { repo.setBlastsMuted(to) } },
        onUnblock = { unblocking = it },
    )
    unblocking?.let { person ->
        ConfirmDialog(
            title = "Unblock ${person.name}?",
            body = "You won't be friends again until one of you sends a request.",
            confirm = "Unblock",
            onConfirm = {
                unblocking = null
                scope.launch {
                    repo.setBlocked(person.id, false).fold(
                        onSuccess = { snackbar.show(if (repo.isDemo) "Unblocked ${person.name} (demo)" else "Unblocked ${person.name}") },
                        onFailure = { snackbar.show(it.serverText()) },
                    )
                }
            },
            onDismiss = { unblocking = null },
        )
    }
}

private fun AppState.privacy(edit: ProfilePrivacy.() -> ProfilePrivacy): AppState = copy(profilePrivacy = profilePrivacy?.edit())

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProfilePrivacyContent(
    state: ProfilePrivacyUiState,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
    onAge: (String) -> Unit = {},
    onBio: (String) -> Unit = {},
    onFriendCount: (String) -> Unit = {},
    onMessages: (String) -> Unit = {},
    onTyping: (Boolean) -> Unit = {},
    onReceipts: (Boolean) -> Unit = {},
    onMuteBlasts: (Boolean) -> Unit = {},
    onUnblock: (UserProfile) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val unsupported = LocalUnsupported.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val appState = state.appState
    val privacy = appState?.profilePrivacy

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = scheme.surface,
        topBar = {
            ApolloTopBar(
                title = "Profile privacy",
                scrollBehavior = scrollBehavior,
                onBack = onBack,
                actions = { if (state.isDemo) DemoChip() },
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
                state.loading -> CenterLoading(modifier = Modifier.fillMaxSize())
                state.error != null -> EmptyState(
                    icon = R.drawable.ic_error,
                    shape = MaterialShapes.SoftBurst,
                    title = "Couldn't load privacy settings",
                    body = state.error.ifBlank { "Check your connection and try again." },
                    button = "Try again",
                    onButton = onRetry,
                    isError = true,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = pagePadding(bottom = 32.dp),
                ) {
                    item { SectionHeader(title = "Who can see your details") }
                    item {
                        Group {
                            AudienceRow(0, 3, "Age", privacy?.age, onAge)
                            AudienceRow(1, 3, "Bio", privacy?.bio, onBio)
                            AudienceRow(2, 3, "Friend count", privacy?.friendCount, onFriendCount)
                        }
                    }
                    item { Footnote("Your birthday always stays private.", icon = R.drawable.ic_lock) }
                    item { SectionHeader(title = "Chat activity") }
                    item {
                        Group {
                            SwitchRow(0, 2, "Typing indicators", appState?.chatActivity?.typing, onTyping)
                            SwitchRow(1, 2, "Send read receipts", appState?.chatActivity?.receipts, onReceipts)
                        }
                    }
                    item { Footnote("Let people know when you're typing or have read their messages in chats and groups.") }
                    item { SectionHeader(title = "Direct messages") }
                    item {
                        Group {
                            AudienceRow(0, 2, "Who can message you", privacy?.messages, onMessages, forMessages = true)
                            SwitchRow(
                                index = 1,
                                count = 2,
                                title = "Mute blasts",
                                checked = appState?.blast?.muted,
                                onChange = onMuteBlasts,
                                supporting = "Skip blasts from friends without muting regular messages.",
                            )
                        }
                    }
                    item { Footnote("Changes save automatically.") }
                    item { SectionHeader(title = "Apollo marketing") }
                    item {
                        Group {
                            SegItem(
                                index = 0,
                                count = 1,
                                title = "Allow use in Apollo marketing",
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        ValueText("Unknown")
                                        Spacer(Modifier.width(8.dp))
                                        UnsupportedIcon()
                                    }
                                },
                                onClick = { unsupported.show("Allow use in Apollo marketing", MARKETING_BODY) },
                            )
                        }
                    }
                    item { SectionHeader(title = "Blocked people") }
                    val blocked = appState?.blocked.orEmpty()
                    if (blocked.isEmpty()) {
                        item {
                            Text(
                                text = "You haven't blocked anyone.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                        item {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                blocked.forEachIndexed { index, person ->
                                    SegItem(
                                        index = index,
                                        count = blocked.size,
                                        title = person.name,
                                        supporting = "@${person.username}",
                                        leading = {
                                            Avatar(
                                                userId = person.id,
                                                name = person.name,
                                                size = 40.dp,
                                                revision = person.revision,
                                            )
                                        },
                                        trailing = {
                                            Text(text = "Unblock", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                                        },
                                        onClick = {
                                            onUnblock(person)
                                        },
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

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

@Composable
private fun Footnote(text: String, icon: Int? = null) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
private fun ValueText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Opens a menu with the three audiences. */
@Composable
private fun AudienceRow(
    index: Int,
    count: Int,
    title: String,
    value: String?,
    onChange: (String) -> Unit,
    forMessages: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    var open by remember { mutableStateOf(false) }
    SegItem(
        index = index,
        count = count,
        title = title,
        trailing = {
            // The menu hangs from the value, on the right.
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ValueText(audienceLabel(value, forMessages))
                    if (value != null) {
                        Spacer(Modifier.width(4.dp))
                        Icon(painterResource(R.drawable.ic_unfold_more), contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
                DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        PRIVACY_AUDIENCES.forEachIndexed { option, audience ->
                            SelectableDropdownMenuItem(
                                selected = audience == value?.lowercase(),
                                onClick = {
                                    open = false
                                    if (audience != value?.lowercase()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        onChange(audience)
                                    }
                                },
                                text = { Text(audienceLabel(audience, forMessages)) },
                                shapes = MenuDefaults.itemShape(option, PRIVACY_AUDIENCES.size),
                                leadingIcon = { Icon(painterResource(audienceIcon(audience)), contentDescription = null) },
                                selectedLeadingIcon = { Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                            )
                        }
                    }
                }
            }
        },
        onClick = if (value != null) ({ open = true }) else null,
    )
}

private fun audienceIcon(audience: String): Int = when (audience) {
    "everyone" -> R.drawable.ic_public
    "friends" -> R.drawable.ic_group
    else -> R.drawable.ic_lock
}

@Composable
private fun SwitchRow(
    index: Int,
    count: Int,
    title: String,
    checked: Boolean?,
    onChange: (Boolean) -> Unit,
    supporting: String? = null,
) {
    val haptic = LocalHapticFeedback.current
    SegItem(
        index = index,
        count = count,
        title = title,
        supporting = supporting,
        trailing = { if (checked == null) ValueText("Unknown") else Switch(checked = checked, onCheckedChange = null) },
        modifier = if (checked == null) {
            Modifier
        } else {
            Modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            }
        },
        onClick = if (checked == null) {
            null
        } else {
            {
                haptic.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                onChange(!checked)
            }
        },
    )
}
