package dev.blahaj.apollo.ui.stories

import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StorySend
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.AppSnackbar
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ConfirmDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What I can change about my own story. Changes show at once and go back if the server refuses them. */
@Stable
class OwnStoryActions(private val repo: ApolloRepository, private val snackbar: AppSnackbar, private val scope: CoroutineScope) {
    private var pinnedIds by mutableStateOf<Set<String>>(emptySet())
    private var audiences by mutableStateOf<Map<String, Boolean>>(emptyMap())

    fun isPinned(story: Story): Boolean = story.id in pinnedIds

    fun isPublic(story: Story): Boolean = audiences[story.id] ?: story.public

    suspend fun loadPins(myId: String) {
        repo.getProfile(myId).onSuccess { detail -> pinnedIds = detail.pins.mapTo(HashSet()) { it.id } }
    }

    fun togglePinned(story: Story) {
        val before = isPinned(story)
        fun show(pinned: Boolean) {
            pinnedIds = if (pinned) pinnedIds + story.id else pinnedIds - story.id
        }
        show(!before)
        scope.launch {
            repo.setStoryPinned(story.id, !before).onFailure { error ->
                show(before)
                snackbar.show(error.userMessage())
            }
        }
    }

    fun toggleAudience(story: Story) {
        val target = !isPublic(story)
        audiences = audiences + (story.id to target)
        scope.launch {
            repo.setStoryAudience(story.id, target).onFailure { error ->
                audiences = audiences - story.id
                snackbar.show(error.userMessage())
            }
        }
    }

    fun delete(story: Story, onDeleted: () -> Unit) {
        scope.launch {
            repo.deleteStory(story.id).fold(onSuccess = { onDeleted() }, onFailure = { snackbar.show(it.userMessage()) })
        }
    }
}

@Composable
fun DeleteStoryDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = "Delete this story?",
        body = "It disappears for everyone. This can't be undone.",
        confirm = "Delete",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
    )
}

/** The menu of my story outside the viewer, with everything it opens. [scope] must outlive the menu. */
@Composable
fun OwnStoryMenuHost(story: Story, expanded: Boolean, scope: CoroutineScope, onDismiss: () -> Unit) {
    val repo = LocalRepo.current
    val snackbar = LocalSnackbar.current
    val actions = remember(repo, story.id) { OwnStoryActions(repo, snackbar, scope) }
    var people by remember(story.id) { mutableStateOf<StorySend?>(null) }
    var deleting by remember(story.id) { mutableStateOf(false) }
    LaunchedEffect(expanded, story.id) { if (expanded) actions.loadPins(story.author) }
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        fun then(action: () -> Unit): () -> Unit = {
            onDismiss()
            action()
        }
        OwnStoryMenu(
            pinned = actions.isPinned(story),
            isPublic = actions.isPublic(story),
            onViewers = null,
            onTogglePin = then { actions.togglePinned(story) },
            onToggleAudience = then { actions.toggleAudience(story) },
            onShare = then { people = StorySend.Share },
            onCollaborators = then { people = StorySend.Invite },
            onDelete = then { deleting = true },
        )
    }
    people?.let { mode -> StoryPeopleSheet(story, mode, scope, onDismiss = { people = null }) }
    if (deleting) {
        DeleteStoryDialog(
            onConfirm = {
                deleting = false
                actions.delete(story) { snackbar.show(if (repo.isDemo) "Story deleted (demo)" else "Story deleted") }
            },
            onDismiss = { deleting = false },
        )
    }
}
