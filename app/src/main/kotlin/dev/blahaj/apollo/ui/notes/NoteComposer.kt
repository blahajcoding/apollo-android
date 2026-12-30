package dev.blahaj.apollo.ui.notes

import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.AppSnackbar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NoteComposerState(
    val open: Boolean = false,
    val text: String = "",
    val oldRemoved: Boolean = false,
    val removedId: String? = null,
    val statusMessage: String? = null,
    val submitting: Boolean = false,
)

/**
 * Owns the new/replace-note draft and its publish job so rotation or closing the sheet does not
 * lose the draft or the "old note already deleted" state.
 */
class NoteComposerController(private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(NoteComposerState())
    val state: StateFlow<NoteComposerState> = _state.asStateFlow()
    private var owner: ApolloRepository? = null
    private var job: Job? = null

    /** A draft belongs to one account: switching accounts drops it and stops its publish job. */
    fun bind(repo: ApolloRepository) {
        if (owner === repo) return
        if (owner != null) {
            job?.cancel()
            reset()
        }
        owner = repo
    }

    fun open() {
        _state.update { it.copy(open = true) }
    }

    fun dismiss() {
        _state.update { if (it.oldRemoved || it.submitting) it.copy(open = false) else NoteComposerState() }
    }

    fun onTextChange(value: String) {
        _state.update { it.copy(text = noteInput(value)) }
    }

    fun reset() {
        _state.value = NoteComposerState()
    }

    fun submit(repo: ApolloRepository, existingNote: Note?, snackbar: AppSnackbar) {
        val current = _state.value
        if (current.submitting || !noteCanShare(current.text)) return
        _state.update { it.copy(submitting = true, statusMessage = null) }
        // The note this draft already removed can still be listed for a moment.
        val existing = existingNote?.takeIf { it.id != current.removedId }
        job = scope.launch {
            val outcome = if (current.oldRemoved && existing != null && existing.text.trim() == current.text.trim()) {
                NotePublishOutcome.Posted(existing) // The earlier try arrived; only its reply was lost.
            } else {
                publishNote(
                    existing = existing,
                    text = current.text,
                    deleteNote = { repo.deleteNote(it) },
                    setNote = { repo.setNote(it) },
                )
            }
            when (outcome) {
                is NotePublishOutcome.Posted -> {
                    _state.value = NoteComposerState()
                    snackbar.show(if (repo.isDemo) "Note posted (demo)" else "Note posted")
                }
                is NotePublishOutcome.Failed -> {
                    _state.update {
                        it.copy(
                            submitting = false,
                            statusMessage = if (it.oldRemoved) OLD_REMOVED_MESSAGE else null,
                        )
                    }
                    snackbar.show(outcome.message)
                }
                is NotePublishOutcome.ReplacedButFailed -> {
                    _state.update {
                        it.copy(
                            submitting = false,
                            oldRemoved = true,
                            removedId = existing?.id,
                            statusMessage = OLD_REMOVED_MESSAGE,
                        )
                    }
                    snackbar.show(outcome.message)
                }
            }
        }
    }

    companion object {
        const val OLD_REMOVED_MESSAGE = "Your old note was removed, but the new one didn't post."
        val shared: NoteComposerController by lazy {
            NoteComposerController(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        }
    }
}
