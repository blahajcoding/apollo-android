package dev.blahaj.apollo.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Icon
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalUnsupported
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.UnsupportedIcon
import dev.blahaj.apollo.ui.theme.Space
import kotlinx.coroutines.launch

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
    val scope = rememberCoroutineScope()
    val appState by repo.state.collectAsStateWithLifecycle()
    val sync by repo.sync.collectAsStateWithLifecycle()
    LaunchedEffect(repo) { if (repo.state.value == null) repo.refresh() }
    val currentSync = sync
    val uiState = when {
        appState != null -> ProfilePrivacyUiState(
            appState = appState,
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
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProfilePrivacyContent(
    state: ProfilePrivacyUiState,
    onBack: () -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val unsupported = LocalUnsupported.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val appState = state.appState
    val privacy = appState?.profilePrivacy

    fun explainReadOnly() {
        unsupported.show("Changing privacy settings", PRIVACY_READ_ONLY_BODY)
    }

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
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = scheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = "You can see these settings here. Change them in the iPhone app.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    item { SectionHeader(title = "Who can see your details") }
                    item {
                        ReadOnlyGroup(
                            rows = listOf(
                                "Age" to privacyValue(privacy?.age),
                                "Bio" to privacyValue(privacy?.bio),
                                "Friend count" to privacyValue(privacy?.friendCount),
                            ),
                            onRow = { explainReadOnly() },
                        )
                    }
                    item { SectionHeader(title = "Chat activity") }
                    item {
                        ReadOnlyGroup(
                            rows = listOf(
                                "Typing indicators" to "Unknown",
                                "Send read receipts" to "Unknown",
                            ),
                            onRow = { explainReadOnly() },
                        )
                    }
                    item { SectionHeader(title = "Direct messages") }
                    item {
                        ReadOnlyGroup(
                            rows = listOf(
                                "Who can message you" to privacyValue(privacy?.messages),
                                "Mute blasts" to blastValue(appState?.blast?.muted),
                            ),
                            onRow = { explainReadOnly() },
                        )
                    }
                    item { SectionHeader(title = "Apollo marketing") }
                    item {
                        ReadOnlyGroup(
                            rows = listOf("Allow use in Apollo marketing" to "Unknown"),
                            onRow = { explainReadOnly() },
                        )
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
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "Unblock",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = scheme.onSurfaceVariant,
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                UnsupportedIcon()
                                            }
                                        },
                                        onClick = {
                                            unsupported.show("Unblocking", UNBLOCK_BODY)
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
private fun ReadOnlyGroup(
    rows: List<Pair<String, String>>,
    onRow: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        rows.forEachIndexed { index, (title, value) ->
            SegItem(
                index = index,
                count = rows.size,
                title = title,
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(8.dp))
                        UnsupportedIcon()
                    }
                },
                onClick = onRow,
            )
        }
    }
}
