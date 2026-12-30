package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloJson
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageNoteReply
import dev.blahaj.apollo.client.LenientMessageNoteReply
import dev.blahaj.apollo.client.UserMention
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable

/** Unsent messages on disk, so that none is lost when Android ends the app. */
class Outbox(private val directory: File, private val prepareVideo: suspend (VideoSource) -> PreparedVideo) {
    @Serializable
    private data class Entry(
        val clientId: String,
        val roomId: String,
        val order: Long,
        val createdAt: Long,
        val text: String? = null,
        val snap: Boolean? = null,
        val gifId: String? = null,
        val reply: MessageQuote? = null,
        val mentions: List<UserMention>? = null,
        val photo: Boolean = false,
        val voiceSeconds: Double? = null,
        val videoSeconds: Double? = null,
        val video: VideoSource? = null,
        val batch: String? = null,
        val failed: String? = null,
        @Serializable(with = LenientMessageNoteReply::class) val noteReply: MessageNoteReply? = null,
    )

    private val saved = HashMap<String, Entry>()
    private var lastOrder = 0L
    private var closed = false

    @Synchronized
    fun load(): List<PendingMessage> {
        val entries = directory.listFiles { file -> file.name.endsWith(META) }.orEmpty().mapNotNull { file ->
            runCatching { ApolloJson.decodeFromString(Entry.serializer(), file.readText()) }.getOrNull()
        }.sortedBy { it.order }
        val messages = entries.mapNotNull { entry -> runCatching { entry.toPending() }.getOrNull()?.also { saved[entry.clientId] = entry } }
        lastOrder = entries.lastOrNull()?.order ?: 0
        directory.listFiles().orEmpty().filter { it.name.substringBefore('.') !in saved }.forEach { it.delete() }
        return messages
    }

    /** Makes the disk match [messages]. */
    @Synchronized
    fun sync(messages: List<PendingMessage>) {
        if (closed) return
        val ids = messages.mapTo(HashSet()) { it.clientId }
        (saved.keys - ids).forEach { id ->
            // The entry goes first: without it the rest is only litter.
            for (part in listOf(META, PHOTO, VOICE, POSTER)) File(directory, id + part).delete()
            saved.remove(id)
        }
        for (message in messages) {
            val failed = (message.state as? PendingStatus.Failed)?.message
            val known = saved[message.clientId]
            if (known != null && known.failed == failed) continue
            // A video without a source can't be made again later.
            if (message.video != null && message.video.source == null) continue
            try {
                directory.mkdirs()
                if (known == null) {
                    message.photoJpeg?.let { File(directory, message.clientId + PHOTO).writeBytes(it) }
                    message.voice?.let { File(directory, message.clientId + VOICE).writeBytes(it) }
                    message.video?.let { File(directory, message.clientId + POSTER).writeBytes(it.poster) }
                }
                val entry = known?.copy(failed = failed) ?: message.toEntry(++lastOrder, failed)
                val temp = File(directory, message.clientId + ".tmp")
                temp.writeText(ApolloJson.encodeToString(Entry.serializer(), entry))
                if (!temp.renameTo(File(directory, message.clientId + META))) throw IOException("Couldn't save an unsent message.")
                saved[message.clientId] = entry
            } catch (_: IOException) {
                // A full phone must not stop the message itself.
            }
        }
    }

    /** After this nothing is written, so a signed-out account leaves nothing behind. */
    @Synchronized
    fun close() {
        closed = true
    }

    private fun PendingMessage.toEntry(order: Long, failed: String?) = Entry(
        clientId, roomId, order, createdAt, text, snap, gifId, reply, mentions,
        photo = photoJpeg != null,
        voiceSeconds = voiceSeconds,
        videoSeconds = video?.seconds,
        video = video?.source,
        batch = batch,
        failed = failed,
        noteReply = textNoteReply,
    )

    private fun Entry.toPending(): PendingMessage {
        fun part(name: String) = File(directory, clientId + name).readBytes()
        return PendingMessage(
            clientId = clientId,
            roomId = roomId,
            text = text,
            photoJpeg = if (photo) part(PHOTO) else null,
            snap = snap,
            gifId = gifId,
            reply = reply,
            mentions = mentions,
            voice = if (voiceSeconds != null) part(VOICE) else null,
            voiceSeconds = voiceSeconds,
            video = video?.let { source -> VideoToSend(videoSeconds ?: 0.0, part(POSTER), source) { prepareVideo(source) } },
            batch = batch,
            createdAt = createdAt,
            noteReply = noteReply,
            state = failed?.let { PendingStatus.Failed(it) } ?: PendingStatus.Sending,
        )
    }

    private companion object {
        const val META = ".json"
        const val PHOTO = ".photo"
        const val VOICE = ".voice"
        const val POSTER = ".poster"
    }
}
