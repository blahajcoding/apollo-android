package dev.blahaj.apollo.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.BuildConfig
import dev.blahaj.apollo.R
import dev.blahaj.apollo.data.UpdateState
import dev.blahaj.apollo.data.release
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.nav.pagePadding

data class AboutUiState(
    val isDemo: Boolean = false,
    val version: String = BuildConfig.VERSION_NAME,
    val update: UpdateState = UpdateState.Idle,
)

@Composable
fun AboutScreen() {
    val navigator = LocalNavigator.current
    val repo = LocalRepo.current
    val updater = LocalUpdater.current
    val update = updater?.state?.collectAsState()?.value ?: UpdateState.Idle
    AboutContent(
        state = AboutUiState(isDemo = repo.isDemo, update = update),
        onBack = { navigator.back() },
        onUpdate = { if (update.release != null) updater?.show() else updater?.check() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutContent(
    state: AboutUiState,
    onBack: () -> Unit = {},
    onUpdate: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showFontLicence by remember { mutableStateOf(false) }
    var fontLicence by remember { mutableStateOf("") }

    LaunchedEffect(showFontLicence) {
        if (showFontLicence && fontLicence.isEmpty()) {
            fontLicence = runCatching {
                context.assets.open("licenses/GoogleSansFlex-OFL.txt").bufferedReader().use { it.readText() }
            }.getOrDefault("Google Sans Flex is licensed under the SIL Open Font License 1.1.")
        }
    }

    if (showFontLicence) {
        ApolloSheet(
            title = "Google Sans Flex licence",
            onDismiss = { showFontLicence = false },
            fullHeight = true,
        ) {
            Text(
                text = fontLicence,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = scheme.surface,
        topBar = {
            ApolloTopBar(
                title = "About",
                scrollBehavior = scrollBehavior,
                onBack = onBack,
                actions = { if (state.isDemo) DemoChip() },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = pagePadding(bottom = 32.dp),
        ) {
            item {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Apollo for Android", style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(
                        text = "Version ${state.version} · Unofficial app",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = scheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = "Unofficial app. Not affiliated with Apollo Social.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp)) {
                    SegItem(
                        index = 0,
                        count = 1,
                        title = "Updates",
                        supporting = updateLine(state.update),
                        leading = { SegIcon(R.drawable.ic_arrow_downward) },
                        onClick = onUpdate,
                    )
                }
            }
            item { SectionHeader(title = "Built with") }
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val items = listOf(
                        "Apollo SDK" to "Kotlin port of the unofficial TypeScript SDK",
                        "Jetpack Compose" to "Material 3 Expressive",
                        "Kotlin" to "2.5",
                        "Android" to "minSdk 31",
                    )
                    items.forEachIndexed { index, (title, supporting) ->
                        SegItem(
                            index = index,
                            count = items.size,
                            title = title,
                            supporting = supporting,
                            leading = { SegIcon(R.drawable.ic_info) },
                        )
                    }
                }
            }
            item { SectionHeader(title = "Licences") }
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SegItem(
                        index = 0,
                        count = 2,
                        title = "Google Sans Flex",
                        supporting = "SIL Open Font License 1.1",
                        leading = { SegIcon(R.drawable.ic_text_fields) },
                        trailing = {
                            androidx.compose.material3.Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                            )
                        },
                        onClick = { showFontLicence = true },
                    )
                    SegItem(
                        index = 1,
                        count = 2,
                        title = "Open-source libraries",
                        supporting = "Compose, OkHttp, Coil, kotlinx.serialization",
                        leading = { SegIcon(R.drawable.ic_layers) },
                    )
                }
            }
        }
    }
}
