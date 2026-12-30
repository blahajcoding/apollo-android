package dev.blahaj.apollo.ui.notes

import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.userMessage
import kotlin.math.max

sealed interface NotePublishOutcome {
    data class Posted(val note: Note) : NotePublishOutcome
    data class Failed(val message: String) : NotePublishOutcome
    data class ReplacedButFailed(val message: String) : NotePublishOutcome
}

/**
 * Publishes a note, deleting an existing own note first when replacing it.
 * A failed replace is reported separately because the old note is already gone.
 */
suspend fun publishNote(
    existing: Note?,
    text: String,
    deleteNote: suspend (String) -> Result<Unit>,
    setNote: suspend (String) -> Result<Note>,
): NotePublishOutcome {
    if (existing != null) {
        val deleted = deleteNote(existing.id)
        if (deleted.isFailure) {
            return NotePublishOutcome.Failed(deleted.exceptionOrNull()?.userMessage() ?: "Couldn't remove your old note.")
        }
        val posted = setNote(text)
        return posted.fold(
            onSuccess = { NotePublishOutcome.Posted(it) },
            onFailure = { NotePublishOutcome.ReplacedButFailed(it.userMessage()) },
        )
    }
    return setNote(text).fold(
        onSuccess = { NotePublishOutcome.Posted(it) },
        onFailure = { NotePublishOutcome.Failed(it.userMessage()) },
    )
}

/** Retries only the setNote call after a replace already removed the old note. */
suspend fun retryPublishNote(
    text: String,
    setNote: suspend (String) -> Result<Note>,
): NotePublishOutcome = setNote(text).fold(
    onSuccess = { NotePublishOutcome.Posted(it) },
    onFailure = { NotePublishOutcome.Failed(it.userMessage()) },
)

fun noteExpiryLabel(expires: Long, now: Long): String {
    val minutes = max(0L, expires - now) / 60
    val hours = minutes / 60
    val mins = minutes % 60
    return if (hours > 0) "Expires in $hours h $mins min" else "Expires in $mins min"
}

fun noteInput(value: String): String = value.take(60)

fun noteCanShare(text: String): Boolean = text.trim().length in 1..60

data class NoteReplyAttempt(
    val clientId: String,
    val roomId: String?,
    val sent: Boolean,
    val error: Throwable?,
)

/**
 * Sends a private reply to a note. One clientId per draft is reused across retries until the text
 * changes or the send succeeds, and the room is created at most once once its id is known.
 */
suspend fun attemptNoteReply(
    ownerId: String,
    message: String,
    clientId: String,
    roomId: String?,
    newClientId: () -> String = { java.util.UUID.randomUUID().toString() },
    createRoom: suspend (String) -> Result<String>,
    sendMessage: suspend (String, String, String) -> Result<Long?>,
): NoteReplyAttempt {
    var knownRoom = roomId
    if (knownRoom == null) {
        val created = createRoom(ownerId)
        val id = created.getOrNull()
        if (id == null) {
            return NoteReplyAttempt(
                clientId = clientId,
                roomId = null,
                sent = false,
                error = created.exceptionOrNull() ?: IllegalStateException("Couldn't start a chat."),
            )
        }
        knownRoom = id
    }
    val sent = sendMessage(knownRoom, message, clientId)
    return if (sent.isSuccess) {
        NoteReplyAttempt(clientId = newClientId(), roomId = knownRoom, sent = true, error = null)
    } else {
        NoteReplyAttempt(
            clientId = clientId,
            roomId = knownRoom,
            sent = false,
            error = sent.exceptionOrNull() ?: IllegalStateException("Message not sent."),
        )
    }
}

fun firstName(profile: UserProfile?): String =
    profile?.name?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() } ?: "them"
