package dev.blahaj.apollo.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.GROUP_LINK_HELP
import dev.blahaj.apollo.client.GroupPreview
import dev.blahaj.apollo.client.groupInviteCode
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.Tab
import kotlinx.coroutines.launch

/** Shows which group a link is for and joins it. Without a [link] it asks for one first. */
@Composable
fun JoinGroupSheet(link: String? = null, onDismiss: () -> Unit) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var typed by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf(groupInviteCode(link)) }
    var preview by remember { mutableStateOf<GroupPreview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var joining by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(code, attempt) {
        val current = code ?: return@LaunchedEffect
        error = null
        repo.previewGroup(current).fold(onSuccess = { preview = it }, onFailure = { error = it.userMessage() })
    }

    ApolloSheet(title = "Join a group", onDismiss = onDismiss) {
        if (code == null) {
            LabeledField(
                label = "Group link",
                value = typed,
                onValueChange = {
                    typed = it
                    error = null
                },
                placeholder = "Paste the link",
                error = error,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { groupInviteCode(typed)?.let { code = it } ?: run { error = GROUP_LINK_HELP } },
                enabled = typed.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Next") }
        } else {
            JoinGroupPreview(
                preview = preview,
                error = error,
                joining = joining,
                onRetry = { attempt++ },
                onOther = {
                    code = null
                    error = null
                    typed = ""
                },
                onJoin = {
                    val current = code.orEmpty()
                    joining = true
                    error = null
                    scope.launch {
                        repo.joinGroup(current).fold(
                            onSuccess = { roomId ->
                                onDismiss()
                                if (roomId != null) {
                                    navigator.go(Route.Chat(roomId))
                                } else {
                                    navigator.selectTab(Tab.Chats)
                                    snackbar.show("You're in the group. It's in your chats.")
                                }
                            },
                            onFailure = { error = it.userMessage() },
                        )
                        joining = false
                    }
                },
            )
        }
    }
}

@Composable
fun JoinGroupPreview(
    preview: GroupPreview?,
    error: String? = null,
    joining: Boolean = false,
    onRetry: () -> Unit = {},
    onOther: () -> Unit = {},
    onJoin: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (preview != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = preview.name?.takeIf { it.isNotBlank() } ?: "Group chat",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
            )
            Text(peopleCount(preview.count), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
        }
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodyMedium, color = scheme.error, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
        }
        when {
            preview != null -> Button(
                onClick = onJoin,
                enabled = !joining,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) { if (joining) ButtonLoading() else Text(if (preview.member) "Open chat" else "Join group") }
            error != null -> {
                Button(onClick = onRetry, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                TextButton(onClick = onOther, shapes = ButtonDefaults.shapes()) { Text("Use another link") }
            }
            else -> CenterLoading(Modifier.fillMaxWidth().height(120.dp))
        }
    }
}
