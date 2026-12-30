package dev.blahaj.apollo.ui.chat

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.data.GroupPosition
import dev.blahaj.apollo.data.PendingMessage
import dev.blahaj.apollo.data.daySeparator
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

data class BubbleCorners(
    val topStart: Dp,
    val topEnd: Dp,
    val bottomStart: Dp,
    val bottomEnd: Dp,
)

/**
 * Corner grouping from design.md 3.9: sender-side corners are 6 when bubbles touch,
 * and the bottom sender-side corner is always 6.
 */
fun bubbleCorners(position: GroupPosition, mine: Boolean): BubbleCorners {
    val round = 20.dp
    val joined = 6.dp
    val topJoined = position == GroupPosition.Middle || position == GroupPosition.Last
    return if (mine) {
        BubbleCorners(
            topStart = round,
            topEnd = if (topJoined) joined else round,
            bottomStart = round,
            bottomEnd = joined,
        )
    } else {
        BubbleCorners(
            topStart = if (topJoined) joined else round,
            topEnd = round,
            bottomStart = joined,
            bottomEnd = round,
        )
    }
}

fun bubbleShape(position: GroupPosition, mine: Boolean): RoundedCornerShape {
    val corners = bubbleCorners(position, mine)
    return RoundedCornerShape(
        topStart = corners.topStart,
        topEnd = corners.topEnd,
        bottomStart = corners.bottomStart,
        bottomEnd = corners.bottomEnd,
    )
}

enum class MediaKind { Photo, Gif, Voice, Video }

fun mediaKindFor(
    image: String?,
    gifId: String?,
    voiceDuration: Double?,
    videoDuration: Double?,
    snap: Boolean?,
    expired: Boolean?,
    localPhoto: Boolean = false,
): MediaKind? = when {
    expired == true -> MediaKind.Photo
    // A video comes with a still picture of itself.
    videoDuration != null -> MediaKind.Video
    localPhoto || image != null || snap == true -> MediaKind.Photo
    gifId != null -> MediaKind.Gif
    voiceDuration != null -> MediaKind.Voice
    else -> null
}

fun mediaTileLabel(
    kind: MediaKind,
    voiceDuration: Double?,
    videoDuration: Double?,
    expired: Boolean?,
    snap: Boolean?,
): String = when (kind) {
    MediaKind.Photo -> if (expired == true) "Photo expired" else "Photo"
    MediaKind.Gif -> "GIF"
    MediaKind.Voice -> "Voice message ${formatDuration(voiceDuration ?: 0.0)}"
    MediaKind.Video -> "Video ${formatDuration(videoDuration ?: 0.0)}"
}

fun formatDuration(seconds: Double): String {
    val total = max(0, seconds.toInt())
    return String.format(Locale.UK, "%d:%02d", total / 60, total % 60)
}

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)

fun chatTimeLabel(epoch: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochSecond(epoch).atZone(zone).format(TIME_FORMAT)

fun quotePreview(quote: MessageQuote): String {
    val text = quote.text?.trim()
    if (!text.isNullOrEmpty()) return text
    val voice = quote.voiceDuration
    val video = quote.videoDuration
    return when {
        video != null -> "Video ${formatDuration(video)}"
        quote.image != null -> "Photo"
        quote.gifID != null -> "GIF"
        voice != null -> "Voice message ${formatDuration(voice)}"
        else -> "Message"
    }
}

/** True for inline/base64 image data, as opposed to an https URL or an opaque server media id. */
fun isInlineImage(value: String?): Boolean {
    val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    if (v.startsWith("http://") || v.startsWith("https://")) return false
    if (v.startsWith("data:image/", ignoreCase = true) || v.contains(";base64,", ignoreCase = true)) return true
    if (v.startsWith("/9j/") || v.startsWith("iVBOR") || v.startsWith("R0lGOD")) return true
    return v.length > 128 && v.all { it.isLetterOrDigit() || it in "+/=\r\n" }
}

/** Only words can be changed, and only in what I wrote myself: a blast or a sent story has text of its own. */
fun canEdit(message: Message): Boolean =
    message.unsent != true && message.blast != true && message.storyCard?.isReply != false && !message.text.isNullOrBlank()

fun messageToQuote(message: Message): MessageQuote = MessageQuote(
    seq = message.seq,
    sender = message.sender,
    text = message.text,
    image = message.image?.takeIf { !isInlineImage(it) },
    gifID = message.gifID,
    voiceDuration = message.voiceDuration,
    videoDuration = message.videoDuration,
)

fun reactionTarget(current: List<MessageReaction>, emoji: String): String =
    if (current.any { it.mine && it.emoji == emoji }) "" else emoji

fun applyReaction(current: List<MessageReaction>, emoji: String): List<MessageReaction> {
    val next = current
        .mapNotNull { reaction ->
            val count = reaction.count - if (reaction.mine) 1 else 0
            if (count <= 0) null else reaction.copy(count = count, mine = false)
        }
        .toMutableList()
    if (emoji.isNotEmpty()) {
        val index = next.indexOfFirst { it.emoji == emoji }
        if (index >= 0) {
            next[index] = next[index].copy(count = next[index].count + 1, mine = true)
        } else {
            next.add(MessageReaction(emoji, 1, true))
        }
    }
    return next
}

sealed interface ChatItem {
    data class Separator(val day: String, val time: String) : ChatItem
    data class MessageItem(
        val message: Message,
        val position: GroupPosition,
        val mine: Boolean,
        val showSender: Boolean,
        val showAvatar: Boolean,
    ) : ChatItem
    data class PendingItem(
        val pending: PendingMessage,
        val position: GroupPosition,
        val showSender: Boolean,
        val showAvatar: Boolean,
    ) : ChatItem
}

private data class RawChatItem(
    val message: Message?,
    val pending: PendingMessage?,
    val sender: String,
    val createdAt: Long,
    val unsent: Boolean,
)

const val GROUP_WINDOW_SECONDS = 5 * 60L
const val SEPARATOR_GAP_SECONDS = 60 * 60L

private fun continues(previous: RawChatItem, next: RawChatItem): Boolean {
    if (previous.unsent || next.unsent) return false
    if (previous.sender != next.sender) return false
    val gap = next.createdAt - previous.createdAt
    return gap in 0..GROUP_WINDOW_SECONDS
}

fun buildChatItems(
    messages: List<Message>,
    pending: List<PendingMessage>,
    meId: String,
    groupRoom: Boolean,
    now: Long,
): List<ChatItem> {
    val raws = buildList {
        messages.sortedBy { it.seq }.forEach { message ->
            add(
                RawChatItem(
                    message = message,
                    pending = null,
                    sender = message.sender,
                    createdAt = message.created.epochSeconds,
                    unsent = message.unsent == true,
                ),
            )
        }
        pending.forEach { item ->
            add(
                RawChatItem(
                    message = null,
                    pending = item,
                    sender = meId,
                    createdAt = item.createdAt,
                    unsent = false,
                ),
            )
        }
    }
    val items = mutableListOf<ChatItem>()
    var lastRealMessageTime: Long? = null
    var lastRawTime: Long? = null
    raws.forEachIndexed { index, raw ->
        val joinedPrev = index > 0 && continues(raws[index - 1], raw)
        val joinedNext = index < raws.lastIndex && continues(raw, raws[index + 1])
        val position = when {
            joinedPrev && joinedNext -> GroupPosition.Middle
            joinedPrev -> GroupPosition.Last
            joinedNext -> GroupPosition.First
            else -> GroupPosition.Single
        }
        val message = raw.message
        if (message != null) {
            val previousTime = lastRealMessageTime ?: lastRawTime
            if (previousTime == null || raw.createdAt - previousTime > SEPARATOR_GAP_SECONDS) {
                items.add(
                    ChatItem.Separator(
                        day = daySeparator(raw.createdAt, now),
                        time = chatTimeLabel(raw.createdAt),
                    ),
                )
            }
            lastRealMessageTime = raw.createdAt
        }
        lastRawTime = raw.createdAt
        if (message != null) {
            val mine = message.sender == meId
            items.add(
                ChatItem.MessageItem(
                    message = message,
                    position = position,
                    mine = mine,
                    showSender = groupRoom && !raw.unsent && (position == GroupPosition.First || position == GroupPosition.Single),
                    showAvatar = groupRoom && !raw.unsent && (position == GroupPosition.Last || position == GroupPosition.Single),
                ),
            )
        } else if (raw.pending != null) {
            items.add(
                ChatItem.PendingItem(
                    pending = raw.pending,
                    position = position,
                    showSender = groupRoom && (position == GroupPosition.First || position == GroupPosition.Single),
                    showAvatar = groupRoom && (position == GroupPosition.Last || position == GroupPosition.Single),
                ),
            )
        }
    }
    return items
}

fun shouldLoadEarlier(
    maxVisibleIndex: Int,
    itemCount: Int,
    hasEarlier: Boolean,
    loading: Boolean,
): Boolean {
    if (!hasEarlier || loading || itemCount <= 0) return false
    return maxVisibleIndex >= itemCount - 1
}

/** Vertical gap above a chat item: 2dp inside a same-sender run, 12dp between runs. */
fun chatGapBefore(position: GroupPosition, hasOlder: Boolean): Dp {
    if (!hasOlder) return 0.dp
    return if (position == GroupPosition.Single || position == GroupPosition.First) 12.dp else 2.dp
}

/** Messages containing [query], newest first. */
fun searchMessages(messages: List<Message>, query: String): List<Long> {
    val wanted = query.trim()
    if (wanted.isEmpty()) return emptyList()
    return messages.filter { it.unsent != true && it.text?.contains(wanted, ignoreCase = true) == true }.map { it.seq }.sortedDescending()
}

data class ChatSearchUi(
    val query: String = "",
    val matches: List<Long> = emptyList(),
    /** Position in [matches], 0 is the newest. */
    val position: Int = 0,
    val loading: Boolean = false,
    /** There are older messages that aren't on the phone yet. */
    val canLookBack: Boolean = false,
) {
    val current: Long? get() = matches.getOrNull(position)
    val canGoOlder: Boolean get() = query.isNotBlank() && !loading && (position < matches.lastIndex || canLookBack)
    val canGoNewer: Boolean get() = position > 0
    val status: String
        get() = when {
            query.isBlank() -> ""
            loading -> "Looking further back…"
            matches.isNotEmpty() -> "${position + 1} of ${matches.size}" + if (canLookBack) " so far" else ""
            canLookBack -> "Not in the latest messages"
            else -> "No messages found"
        }
}
