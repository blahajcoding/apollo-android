package dev.blahaj.apollo.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.ApolloApp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.NoteBubble
import dev.blahaj.apollo.ui.home.rememberNow
import dev.blahaj.apollo.ui.theme.LocalExtendedColors
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun NoteViewSheet(
    noteId: String,
    onDismiss: () -> Unit,
    onOpenChat: (String) -> Unit = {},
) {
    val repo = LocalRepo.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val state by repo.state.collectAsStateWithLifecycle()
    val me by repo.me.collectAsStateWithLifecycle()
    val note = state?.notes?.firstOrNull { it.id == noteId }
    if (note == null) {
        LaunchedEffect(noteId) { onDismiss() }
        return
    }
    val owner = remember(note.owner, state, me) {
        resolveNoteProfile(note.owner, me, state?.friends.orEmpty(), state?.rooms.orEmpty(), state?.notifications.orEmpty())
    }
    val isOwn = note.owner == me?.id
    val now = rememberNow()
    var pendingVote by remember(note.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var replyText by rememberSaveable(note.id) { mutableStateOf("") }
    var replyClientId by rememberSaveable(note.id) { mutableStateOf(UUID.randomUUID().toString()) }
    var replyRoomId by rememberSaveable(note.id) { mutableStateOf<String?>(null) }
    var submittingReply by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val app = context.applicationContext as? ApolloApp
    val showScoresFlow = remember(app) { app?.appGraph?.settings?.showScores ?: flowOf(true) }
    val showScores by showScoresFlow.collectAsStateWithLifecycle(initialValue = true)

    LaunchedEffect(note.score, note.vote) {
        pendingVote = null
    }

    fun vote(target: Int) {
        if (pendingVote != null) return
        val optimistic = note.score - note.vote + target
        pendingVote = optimistic to target
        scope.launch {
            val result = repo.voteNote(note.id, target)
            pendingVote = null
            if (result.isFailure) {
                snackbar.show(result.exceptionOrNull()?.userMessage() ?: "Couldn't save your vote.")
            }
        }
    }

    fun sendReply() {
        val body = replyText.trim()
        if (body.isEmpty() || submittingReply) return
        submittingReply = true
        scope.launch {
            val message = "Replying to your note: \"${note.text}\"\n$body"
            val attempt = attemptNoteReply(
                ownerId = note.owner,
                message = message,
                clientId = replyClientId,
                roomId = replyRoomId,
                createRoom = { owner -> repo.createRoom(listOf(owner)) },
                sendMessage = { roomId, text, clientId ->
                    repo.sendMessage(roomId, text = text, clientId = clientId)
                },
            )
            submittingReply = false
            replyClientId = attempt.clientId
            replyRoomId = if (attempt.sent) null else attempt.roomId
            if (attempt.sent) {
                replyText = ""
                onDismiss()
                val target = firstName(owner)
                val suffix = if (repo.isDemo) " (demo)" else ""
                val roomId = attempt.roomId.orEmpty()
                snackbar.show(
                    "Sent to $target$suffix",
                    action = "Open chat",
                    onAction = { if (roomId.isNotEmpty()) onOpenChat(roomId) },
                )
            } else {
                snackbar.show(attempt.error?.userMessage() ?: "Message not sent.")
            }
        }
    }

    fun delete() {
        if (deleting) return
        deleting = true
        scope.launch {
            val result = repo.deleteNote(note.id)
            deleting = false
            if (result.isSuccess) {
                onDismiss()
                snackbar.show(if (repo.isDemo) "Note deleted (demo)" else "Note deleted")
            } else {
                snackbar.show(result.exceptionOrNull()?.userMessage() ?: "Couldn't delete your note.")
            }
        }
    }

    val voteScore = pendingVote?.first ?: note.score
    val currentVote = pendingVote?.second ?: note.vote

    ApolloSheet(title = "Note", onDismiss = onDismiss) {
        NoteViewBody(
            note = note,
            owner = owner,
            isOwn = isOwn,
            now = now,
            showScores = showScores,
            voteScore = voteScore,
            vote = currentVote,
            replyText = replyText,
            onReplyTextChange = { value ->
                if (value != replyText) replyClientId = UUID.randomUUID().toString()
                replyText = value
            },
            submittingReply = submittingReply,
            deleting = deleting,
            onUpvote = { vote(if (currentVote == 1) 0 else 1) },
            onDownvote = { vote(if (currentVote == -1) 0 else -1) },
            onDelete = { confirmDelete = true },
            onReply = { sendReply() },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete note?",
            body = "This removes your note for everyone.",
            confirm = "Delete",
            onConfirm = {
                confirmDelete = false
                delete()
            },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}

@Composable
fun NoteViewBody(
    note: Note,
    owner: UserProfile?,
    isOwn: Boolean,
    now: Long,
    showScores: Boolean,
    voteScore: Int = note.score,
    vote: Int = note.vote,
    replyText: String = "",
    onReplyTextChange: (String) -> Unit = {},
    submittingReply: Boolean = false,
    deleting: Boolean = false,
    onUpvote: () -> Unit = {},
    onDownvote: () -> Unit = {},
    onDelete: () -> Unit = {},
    onReply: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = LocalExtendedColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NoteBubble(text = note.text, large = true)
        Spacer(Modifier.height(12.dp))
        if (owner != null) {
            Avatar(userId = owner.id, name = owner.name, size = 96.dp, revision = owner.revision)
        } else {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .background(scheme.secondaryContainer, CircleShape),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = owner?.name ?: "Someone",
            style = MaterialTheme.typography.titleMediumEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = noteExpiryLabel(note.expires, now),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        if (isOwn) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (showScores) {
                    Text(
                        text = voteScore.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(end = 12.dp),
                    )
                }
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onDelete, enabled = !deleting) {
                    if (deleting) ButtonLoading() else Text("Delete note")
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                IconToggleButton(shapes = IconButtonDefaults.toggleableShapes(), checked = vote == 1, onCheckedChange = { onUpvote() }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyboard_arrow_up),
                        contentDescription = "Upvote",
                        tint = extended.upvote,
                    )
                }
                if (showScores) {
                    Text(
                        text = voteScore.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                IconToggleButton(shapes = IconButtonDefaults.toggleableShapes(), checked = vote == -1, onCheckedChange = { onDownvote() }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                        contentDescription = "Downvote",
                        tint = extended.downvote,
                    )
                }
            }
        }
        if (!isOwn) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = replyText,
                    onValueChange = onReplyTextChange,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    enabled = !submittingReply,
                    placeholder = {
                        Text(
                            "Reply privately...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant,
                        )
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = noteFieldColors(),
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = onReply,
                    enabled = replyText.isNotBlank() && !submittingReply,
                ) {
                    if (submittingReply) {
                        ButtonLoading()
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_upward),
                            contentDescription = "Send reply",
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_lock),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Replies go to your private chat",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun NoteNewSheet(
    existingNote: Note?,
    state: NoteComposerState,
    onTextChange: (String) -> Unit,
    onShare: (Note?) -> Unit,
    onDismiss: () -> Unit,
) {
    val repo = LocalRepo.current
    val me by repo.me.collectAsStateWithLifecycle()
    var confirmReplace by rememberSaveable { mutableStateOf(false) }

    fun share() {
        if (!noteCanShare(state.text) || state.submitting) return
        val current = existingNote?.takeIf { it.id != state.removedId }
        val alreadyPosted = state.oldRemoved && current?.text?.trim() == state.text.trim()
        if (current != null && !alreadyPosted) {
            confirmReplace = true
        } else {
            onShare(current)
        }
    }

    ApolloSheet(
        title = "New note",
        onDismiss = onDismiss,
        fullHeight = true,
        action = {
            Button(
                shapes = ButtonDefaults.shapes(),
                onClick = { share() },
                enabled = noteCanShare(state.text) && !state.submitting,
                modifier = Modifier.width(96.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                if (state.submitting) ButtonLoading() else Text("Share")
            }
        },
    ) {
        NoteNewBody(
            me = me,
            text = state.text,
            onTextChange = onTextChange,
            submitting = state.submitting,
            statusMessage = state.statusMessage,
            onRetry = { share() },
        )
    }
    if (confirmReplace) {
        ConfirmDialog(
            title = "Replace your note?",
            body = "Your current note will be removed and replaced with this one.",
            confirm = "Replace",
            onConfirm = {
                confirmReplace = false
                onShare(existingNote)
            },
            onDismiss = { confirmReplace = false },
            destructive = true,
        )
    }
}

@Composable
fun NoteNewBody(
    me: UserProfile?,
    text: String,
    onTextChange: (String) -> Unit,
    submitting: Boolean,
    statusMessage: String? = null,
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        NoteBubble(
            text = text.ifBlank { "What's on your mind?" },
            large = true,
        )
        Spacer(Modifier.height(12.dp))
        if (me != null) {
            Avatar(userId = me.id, name = me.name, size = 96.dp, revision = me.revision)
        } else {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .background(scheme.secondaryContainer, CircleShape),
            )
        }
        Spacer(Modifier.height(20.dp))
        TextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            enabled = !submitting,
            placeholder = {
                Text(
                    "Share a thought...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                )
            },
            trailingIcon = {
                Text(
                    text = "${text.length}/60",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            },
            singleLine = true,
            shape = CircleShape,
            colors = noteFieldColors(),
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_group),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Visible to mutual friends for 24 hours",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(24.dp))
        if (statusMessage != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.semantics { error(statusMessage) },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_error),
                        contentDescription = null,
                        tint = scheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onRetry, enabled = !submitting) {
                    Text("Retry")
                }
            }
        }
    }
}

@Composable
private fun noteFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    errorContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    disabledTextColor = MaterialTheme.colorScheme.onSurface,
    errorTextColor = MaterialTheme.colorScheme.onSurface,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    disabledPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    errorPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

private fun resolveNoteProfile(
    ownerId: String,
    me: UserProfile?,
    friends: List<UserProfile>,
    rooms: List<dev.blahaj.apollo.client.Room>,
    notifications: List<dev.blahaj.apollo.client.NotificationItem>,
): UserProfile? {
    if (me?.id == ownerId) return me
    friends.firstOrNull { it.id == ownerId }?.let { return it }
    rooms.forEach { room ->
        room.members.firstOrNull { it.id == ownerId }?.profile?.let { return it }
    }
    notifications.forEach { item ->
        val actor = item.actor
        if (actor != null && actor.id == ownerId) actor.profile?.let { return it }
    }
    return null
}
