package dev.blahaj.apollo.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import dev.blahaj.apollo.data.RELEASES_PAGE
import dev.blahaj.apollo.data.UpdateState
import dev.blahaj.apollo.data.Updater
import dev.blahaj.apollo.data.release
import dev.blahaj.apollo.ui.components.ApolloSheet

val LocalUpdater = staticCompositionLocalOf<Updater?> { null }

/** Looks for a new version when the app is opened and shows it. [quietPlace] is false where a sheet would interrupt something. */
@Composable
fun UpdatePrompt(updater: Updater, quietPlace: () -> Boolean = { true }) {
    val quiet by rememberUpdatedState(quietPlace)
    LifecycleEventEffect(Lifecycle.Event.ON_START) { updater.checkNowAndThen(surface = quiet()) }
    val shown by updater.shown.collectAsState()
    val state by updater.state.collectAsState()
    if (!shown || state.release == null) return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var waiting by remember { mutableStateOf(false) }
    val ready = state as? UpdateState.Ready
    fun install() {
        try {
            context.startActivity(updater.installer(ready?.file ?: return))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_PAGE)))
        }
    }
    // Whoever watched the download has already said yes to it.
    LaunchedEffect(ready) {
        if (state is UpdateState.Downloading) waiting = true
        if (ready != null && waiting) {
            waiting = false
            lifecycle.withResumed { install() }
        }
    }
    ApolloSheet(title = "Update", onDismiss = updater::hide) {
        UpdateContent(
            state = state,
            onDownload = {
                waiting = true
                updater.download()
            },
            onCancel = updater::cancelDownload,
            onInstall = ::install,
            onLater = updater::hide,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateContent(
    state: UpdateState,
    onDownload: () -> Unit = {},
    onCancel: () -> Unit = {},
    onInstall: () -> Unit = {},
    onLater: () -> Unit = {},
) {
    val release = state.release ?: return
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Text("Apollo ${release.version} is here", style = MaterialTheme.typography.headlineSmallEmphasized)
        if (release.notes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(release.notes, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
        }
        (state as? UpdateState.Available)?.problem?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.error)
        }
        Spacer(Modifier.height(24.dp))
        when (state) {
            is UpdateState.Downloading -> {
                LinearWavyProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Downloading" },
                )
                Spacer(Modifier.height(16.dp))
                TextButton(onCancel, shapes = ButtonDefaults.shapes(), modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel") }
            }
            else -> {
                val ready = state is UpdateState.Ready
                Button(
                    onClick = if (ready) onInstall else onDownload,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Text(
                        if (ready) "Install" else "Update · ${(release.bytes / 1_000_000).coerceAtLeast(1)} MB",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onLater, shapes = ButtonDefaults.shapes(), modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Later") }
            }
        }
    }
}

/** For the row in About. */
fun updateLine(state: UpdateState): String = when (state) {
    UpdateState.Idle -> "Tap to check"
    UpdateState.Checking -> "Checking…"
    UpdateState.UpToDate -> "You have the newest version"
    is UpdateState.CheckFailed -> state.message
    is UpdateState.Available -> "Version ${state.release.version} is available"
    is UpdateState.Downloading -> "Downloading version ${state.release.version}"
    is UpdateState.Ready -> "Version ${state.release.version} is ready to install"
}
