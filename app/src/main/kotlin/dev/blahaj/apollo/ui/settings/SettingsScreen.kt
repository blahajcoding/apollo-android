package dev.blahaj.apollo.ui.settings

import androidx.compose.ui.graphics.Color
import dev.blahaj.apollo.ui.theme.pageBackground
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.BuildConfig
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalAuthActions
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.UnsupportedIcon
import dev.blahaj.apollo.data.release
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.pagePadding
import kotlinx.coroutines.launch

data class SettingsUiState(
    val me: UserProfile? = null,
    val appState: AppState? = null,
    val showScores: Boolean = true,
    val isDemo: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val sync: SyncStatus = SyncStatus.Idle,
    /** A newer version of the app. */
    val newVersion: String? = null,
)

@Composable
fun SettingsScreen() {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val unsupported = LocalUnsupported.current
    val snackbar = dev.blahaj.apollo.ui.LocalSnackbar.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deletingAccount by remember { mutableStateOf(false) }
    val auth = LocalAuthActions.current
    val store = rememberSettingsStore()
    val scope = rememberCoroutineScope()
    val me by repo.me.collectAsStateWithLifecycle()
    val appState by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    val settings by store.settings.collectAsStateWithLifecycle()

    LaunchedEffect(repo) { if (repo.state.value == null) repo.refresh() }

    val currentSync = sync
    val uiState = when {
        appState != null -> SettingsUiState(
            me = me,
            appState = appState,
            showScores = settings.showScores,
            isDemo = repo.isDemo,
            sync = currentSync,
            newVersion = LocalUpdater.current?.state?.collectAsStateWithLifecycle()?.value?.release?.version,
        )
        currentSync is SyncStatus.Error -> SettingsUiState(
            error = currentSync.message,
            isDemo = repo.isDemo,
            sync = currentSync,
        )
        else -> SettingsUiState(loading = true, isDemo = repo.isDemo, sync = currentSync)
    }

    if (showDeleteConfirm) {
        var confirmText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!deletingAccount) showDeleteConfirm = false },
            title = { Text("Delete your account?") },
            text = {
                Column {
                    Text(DELETE_ACCOUNT_BODY)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = confirmText,
                        onValueChange = { confirmText = it },
                        label = { Text("Type DELETE to confirm") },
                        singleLine = true,
                        enabled = !deletingAccount,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !deletingAccount && confirmText.trim() == "DELETE",
                    onClick = {
                        deletingAccount = true
                        scope.launch {
                            auth.deleteAccount()
                                .onSuccess {
                                    deletingAccount = false
                                    showDeleteConfirm = false
                                }
                                .onFailure { err ->
                                    deletingAccount = false
                                    snackbar.show(err.message ?: "Couldn't delete account.")
                                }
                        }
                    },
                ) {
                    Text(
                        if (deletingAccount) "Deleting..." else "Delete account",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !deletingAccount,
                    onClick = { showDeleteConfirm = false },
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    SettingsContent(
        state = uiState,
        onBack = { navigator.back() },
        onEdit = { navigator.go(Route.EditProfile) },
        onFriends = { navigator.go(Route.FindFriends) },
        onCustomize = { navigator.go(Route.Customize) },
        onPrivacy = { navigator.go(Route.ProfilePrivacy) },
        onAbout = { navigator.go(Route.About) },
        onFeedback = {
            unsupported.show(
                "Sending feedback",
                "Beta feedback goes through TestFlight on iPhone.",
            )
        },
        onToggleScores = { value -> scope.launch { store.setShowScores(value) } },
        onSignOut = {
            if (repo.isDemo) auth.exitDemo() else auth.signOut()
        },
        onDeleteAccount = {
            if (repo.isDemo) {
                snackbar.show("Account deletion is disabled in demo mode.")
            } else {
                showDeleteConfirm = true
            }
        },
        onRetry = { scope.launch { repo.refresh() } },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsContent(
    state: SettingsUiState,
    onBack: () -> Unit = {},
    onEdit: () -> Unit = {},
    onFriends: () -> Unit = {},
    onCustomize: () -> Unit = {},
    onPrivacy: () -> Unit = {},
    onAbout: () -> Unit = {},
    onFeedback: () -> Unit = {},
    onToggleScores: (Boolean) -> Unit = {},
    onSignOut: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showSignOut by remember { mutableStateOf(false) }
    val me = state.me

    if (showSignOut) {
        ConfirmDialog(
            title = "Sign out?",
            body = SIGN_OUT_BODY,
            confirm = "Sign out",
            destructive = true,
            onConfirm = {
                showSignOut = false
                onSignOut()
            },
            onDismiss = { showSignOut = false },
        )
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .pageBackground()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        contentColor = scheme.onSurface,
        topBar = {
            ApolloTopBar(
                title = "Settings",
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
                    title = "Couldn't load settings",
                    body = state.error.ifBlank { "Check your connection and try again." },
                    button = "Try again",
                    onButton = onRetry,
                    isError = true,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = pagePadding(bottom = 32.dp),
                ) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(28.dp),
                            color = scheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (me != null) {
                                    Avatar(
                                        userId = me.id,
                                        name = me.name,
                                        size = 72.dp,
                                        revision = me.revision,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = me?.name ?: "Your profile",
                                        style = MaterialTheme.typography.titleLargeEmphasized,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (me != null) {
                                        Text(
                                            text = "@${me.username}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onEdit) { Text("Edit") }
                            }
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                        ) {
                            val friendsCount = state.appState?.friends?.size ?: 0
                            val requestsCount = state.appState?.incoming?.size ?: 0
                            SegItem(
                                index = 0,
                                count = 3,
                                title = "Friends and requests",
                                supporting = "$friendsCount friends · $requestsCount requests",
                                leading = { SegIcon(R.drawable.ic_group) },
                                trailing = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = null,
                                    )
                                },
                                onClick = onFriends,
                            )
                            SegItem(
                                index = 1,
                                count = 3,
                                title = "Customize",
                                leading = { SegIcon(R.drawable.ic_palette) },
                                trailing = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = null,
                                    )
                                },
                                onClick = onCustomize,
                            )
                            SegItem(
                                index = 2,
                                count = 3,
                                title = "Profile privacy",
                                leading = { SegIcon(R.drawable.ic_lock) },
                                trailing = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = null,
                                    )
                                },
                                onClick = onPrivacy,
                            )
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .padding(top = 16.dp),
                        ) {
                            SegItem(
                                index = 0,
                                count = 1,
                                title = "Show story and note scores",
                                leading = { SegIcon(R.drawable.ic_swap_vert) },
                                trailing = {
                                    Switch(
                                        checked = state.showScores,
                                        onCheckedChange = null,
                                    )
                                },
                                onClick = { onToggleScores(!state.showScores) },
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
                            SegItem(
                                index = 0,
                                count = 2,
                                title = "About",
                                supporting = state.newVersion?.let { "Version $it is available" } ?: "Version ${BuildConfig.VERSION_NAME} · Unofficial app",
                                leading = { SegIcon(R.drawable.ic_info) },
                                trailing = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = null,
                                    )
                                },
                                onClick = onAbout,
                            )
                            SegItem(
                                index = 1,
                                count = 2,
                                title = "Send feedback",
                                supporting = "Not available on Android yet",
                                leading = { SegIcon(R.drawable.ic_rate_review) },
                                trailing = { UnsupportedIcon() },
                                onClick = onFeedback,
                            )
                        }
                    }
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    if (state.isDemo) onSignOut() else showSignOut = true
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp),
                                contentPadding = ButtonDefaults.contentPaddingFor(56.dp),
                            ) {
                                Text(
                                    text = if (state.isDemo) "Exit demo" else "Sign out",
                                    style = ButtonDefaults.textStyleFor(56.dp),
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDeleteAccount) {
                                androidx.compose.runtime.CompositionLocalProvider(
                                    androidx.compose.material3.LocalContentColor provides scheme.error,
                                ) {
                                    Text("Delete account", color = scheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
