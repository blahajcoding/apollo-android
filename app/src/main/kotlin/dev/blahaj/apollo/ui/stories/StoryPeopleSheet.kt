package dev.blahaj.apollo.ui.stories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryRecipients
import dev.blahaj.apollo.client.StorySend
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.SearchField
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.StoryThumbnail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** @property joined the story is on this person's profile. */
data class StoryPerson(val profile: UserProfile, val sent: Boolean = false, val joined: Boolean = false)

data class StoryPeopleUi(
    val mode: StorySend,
    val story: Story? = null,
    val people: List<StoryPerson> = emptyList(),
    val remaining: Int? = null,
    val loading: Boolean = false,
    /** The list couldn't be loaded. */
    val loadError: String? = null,
    val sending: Boolean = false,
    /** Sending or taking back failed. */
    val error: String? = null,
)

/** People who can get the story by name, those who already have it first. Recipients the app has no profile for can't be picked. */
fun storyPeople(story: Story, found: StoryRecipients, state: AppState?): List<StoryPerson> {
    val profiles = buildList {
        addAll(state?.friends.orEmpty())
        addAll(story.collaborators.mapNotNull { it.profile })
        state?.rooms.orEmpty().forEach { room -> addAll(room.members.mapNotNull { it.profile }) }
    }.distinctBy { it.id.lowercase() }.associateBy { it.id.lowercase() }
    val joined = story.collaborators.mapTo(HashSet()) { it.id.lowercase() }
    val sent = found.sent.map { it.lowercase() }.distinct()
    val sentPeople = sent.map { id ->
        StoryPerson(profiles[id] ?: UserProfile(id, "Someone", ""), sent = true, joined = id in joined)
    }
    val open = (found.recipients.map { it.lowercase() }.distinct() - sent.toSet()).mapNotNull { profiles[it] }
    return sentPeople.sortedBy { it.profile.name.lowercase() } + open.sortedBy { it.name.lowercase() }.map { StoryPerson(it) }
}

/** "Mina", "Mina and Theo" or "Mina and 2 others". */
fun peopleNames(names: List<String>): String = when (names.size) {
    0 -> "no one"
    1 -> names[0]
    2 -> "${names[0]} and ${names[1]}"
    else -> "${names[0]} and ${names.size - 1} others"
}

/** Shares a story with friends or invites them to collaborate on it. [scope] outlives the sheet, so closing it doesn't stop a send. */
@Composable
fun StoryPeopleSheet(story: Story, mode: StorySend, scope: CoroutineScope, onDismiss: () -> Unit) {
    val repo = LocalRepo.current
    val snackbar = LocalSnackbar.current
    val appState by repo.state.collectAsStateWithLifecycle()
    var found by remember(story.id, mode) { mutableStateOf<StoryRecipients?>(null) }
    var loadError by remember(story.id, mode) { mutableStateOf<String?>(null) }
    var error by remember(story.id, mode) { mutableStateOf<String?>(null) }
    var sending by remember(story.id, mode) { mutableStateOf(false) }
    var attempt by remember(story.id, mode) { mutableIntStateOf(0) }
    var takeBack by remember { mutableStateOf<StoryPerson?>(null) }

    LaunchedEffect(story.id, mode, attempt) {
        loadError = null
        repo.getStoryRecipients(story.id, mode).fold(onSuccess = { found = it }, onFailure = { loadError = it.userMessage() })
    }
    val current = appState?.stories?.firstOrNull { it.id == story.id } ?: story
    val people = remember(current, found, appState) { found?.let { storyPeople(current, it, appState) }.orEmpty() }

    ApolloSheetWithPeople(
        ui = StoryPeopleUi(
            mode = mode,
            story = current,
            people = people,
            remaining = found?.remaining,
            loading = found == null && loadError == null,
            loadError = loadError.takeIf { found == null },
            sending = sending,
            error = error,
        ),
        onDismiss = onDismiss,
        onRetry = { attempt++ },
        onSend = { ids ->
            val names = ids.mapNotNull { id -> people.firstOrNull { it.profile.id == id }?.profile?.name }
            sending = true
            error = null
            scope.launch {
                repo.sendStory(story.id, mode, ids).fold(
                    onSuccess = {
                        onDismiss()
                        val done = if (mode == StorySend.Invite) "Invited ${peopleNames(names)}" else "Story sent to ${peopleNames(names)}"
                        snackbar.show(if (repo.isDemo) "$done (demo)" else done)
                    },
                    onFailure = { error = it.userMessage() },
                )
                sending = false
            }
        },
        onTakeBack = { takeBack = it },
    )
    takeBack?.let { person ->
        ConfirmDialog(
            title = if (person.joined) "Remove ${person.profile.name}?" else "Take back the invitation?",
            body = if (person.joined) {
                "The story comes off their profile."
            } else {
                "${person.profile.name} can't join this story any more. The message stays in your chat."
            },
            confirm = if (person.joined) "Remove" else "Take back",
            onConfirm = {
                takeBack = null
                error = null
                sending = true
                scope.launch {
                    repo.revokeStoryInvite(story.id, person.profile.id).fold(
                        onSuccess = {
                            found = found?.let { list ->
                                val id = person.profile.id
                                list.copy(
                                    sent = list.sent.filterNot { it.equals(id, ignoreCase = true) },
                                    recipients = (list.recipients + id).distinctBy { it.lowercase() },
                                    remaining = list.remaining?.plus(1),
                                )
                            }
                        },
                        onFailure = { error = it.userMessage() },
                    )
                    sending = false
                }
            },
            onDismiss = { takeBack = null },
            destructive = true,
        )
    }
}

@Composable
private fun ApolloSheetWithPeople(
    ui: StoryPeopleUi,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSend: (List<String>) -> Unit,
    onTakeBack: (StoryPerson) -> Unit,
) {
    var selected by remember { mutableStateOf(emptyList<String>()) }
    val picked = selected.filter { id -> ui.people.any { it.profile.id == id && !it.sent } }
    ApolloSheet(
        title = if (ui.mode == StorySend.Invite) "Collaborators" else "Share story",
        onDismiss = onDismiss,
        action = {
            TextButton(
                onClick = { onSend(picked) },
                enabled = picked.isNotEmpty() && !ui.sending,
                shapes = ButtonDefaults.shapes(),
            ) {
                if (ui.sending) ButtonLoading() else Text(if (ui.mode == StorySend.Invite) "Invite" else "Send")
            }
        },
    ) {
        StoryPeopleContent(ui, picked, onSelected = { selected = it }, onRetry = onRetry, onTakeBack = onTakeBack)
    }
}

@Composable
fun StoryPeopleContent(
    ui: StoryPeopleUi,
    selected: List<String>,
    onSelected: (List<String>) -> Unit = {},
    onRetry: () -> Unit = {},
    onTakeBack: (StoryPerson) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val inviting = ui.mode == StorySend.Invite
    var search by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (ui.story != null) {
                StoryThumbnail(LocalRepo.current.storyModel(ui.story), ui.story.text ?: ui.story.poll?.question, scheme.onSurface)
                Spacer(Modifier.width(16.dp))
            }
            Column {
                Text(if (inviting) "Invite friends to join" else "Send it to friends", style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    text = if (inviting) {
                        "They decide whether it appears on their profile. The original audience stays the same."
                    } else {
                        "It arrives as a chat message. Friends who can't see the story aren't listed."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        if (ui.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = ui.error,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Spacer(Modifier.height(16.dp))
        if (ui.loading) {
            CenterLoading(Modifier.fillMaxWidth().height(160.dp))
            return@Column
        }
        if (ui.loadError != null) {
            Text(ui.loadError, style = MaterialTheme.typography.bodyMedium, color = scheme.error)
            TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text("Try again") }
            return@Column
        }
        val sent = ui.people.filter { it.sent }
        val open = ui.people.filterNot { it.sent }
        if (inviting && sent.isNotEmpty()) {
            PeopleHeading("Invited")
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                sent.forEachIndexed { index, person ->
                    SegItem(
                        index = index,
                        count = sent.size,
                        title = person.profile.name,
                        supporting = if (person.joined) "On their profile" else "Invitation sent",
                        leading = { PersonAvatar(person.profile) },
                        trailing = {
                            IconButton(onClick = { onTakeBack(person) }, enabled = !ui.sending, shapes = IconButtonDefaults.shapes()) {
                                Icon(
                                    painterResource(R.drawable.ic_close),
                                    contentDescription = if (person.joined) {
                                        "Remove ${person.profile.name}"
                                    } else {
                                        "Take back ${person.profile.name}'s invitation"
                                    },
                                )
                            }
                        },
                        inSheet = true,
                        verified = person.profile.verified == true,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
        val listed = if (inviting) open else open + sent
        if (listed.isEmpty()) {
            Text(
                text = if (inviting && sent.isNotEmpty()) "No one else can be invited." else "No friends can get this story right now.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            return@Column
        }
        val left = ui.remaining
        if (inviting) PeopleHeading(if (left != null) "Friends · $left ${if (left == 1) "invitation" else "invitations"} left" else "Friends")
        if (listed.size > SEARCH_FROM || search.isNotEmpty()) {
            SearchField(value = search, onValueChange = { search = it }, placeholder = "Search friends")
            Spacer(Modifier.height(12.dp))
        }
        val shown = listed.filter { person ->
            search.isBlank() || person.profile.name.contains(search.trim(), true) || person.profile.username.contains(search.trim().removePrefix("@"), true)
        }
        if (shown.isEmpty()) Text("No friends match.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            shown.forEachIndexed { index, person ->
                val id = person.profile.id
                val checked = id in selected
                val full = left != null && selected.size >= left
                SegItem(
                    index = index,
                    count = shown.size,
                    title = person.profile.name,
                    supporting = "@${person.profile.username}".takeIf { person.profile.username.isNotEmpty() },
                    leading = { PersonAvatar(person.profile) },
                    trailing = {
                        if (person.sent) {
                            Text("Sent", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                        } else {
                            Checkbox(checked = checked, onCheckedChange = null, enabled = checked || !full)
                        }
                    },
                    onClick = if (person.sent || ui.sending || (full && !checked)) {
                        null
                    } else {
                        { onSelected(if (checked) selected - id else selected + id) }
                    },
                    inSheet = true,
                    verified = person.profile.verified == true,
                )
            }
        }
    }
}

@Composable
private fun PeopleHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun PersonAvatar(profile: UserProfile) = Avatar(profile.id, profile.name, 40.dp, revision = profile.revision)

internal const val SEARCH_FROM = 5
