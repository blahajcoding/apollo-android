package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

/** Short relative label for an epoch-seconds timestamp; "now" for anything under a minute. */
fun relativeTime(epoch: Long, now: Long): String {
    val diff = max(0L, now - epoch)
    return when {
        diff < 60 -> "now"
        diff < 3_600 -> "${diff / 60}m"
        diff < 86_400 -> "${diff / 3_600}h"
        diff < 7 * 86_400 -> "${diff / 86_400}d"
        else -> "${diff / (7 * 86_400)}w"
    }
}

fun relativeTime(time: ApolloTime, now: Long): String = relativeTime(time.epochSeconds, now)

private val SEPARATOR_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

/** Day label for a message time separator: Today, Yesterday, or a short date. */
fun daySeparator(epoch: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val date = Instant.ofEpochSecond(epoch).atZone(zone).toLocalDate()
    val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(SEPARATOR_FORMAT)
    }
}

private val EVENT_DATE_FORMAT = DateTimeFormatter.ofPattern("EEE d MMMM, HH:mm", Locale.UK)

/** Full event date label, e.g. "Wed 30 December, 19:00". */
fun eventDateLabel(epoch: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochSecond(epoch).atZone(zone).format(EVENT_DATE_FORMAT)

fun eventDateLabel(time: ApolloTime, zone: ZoneId = ZoneId.systemDefault()): String =
    eventDateLabel(time.epochSeconds, zone)

private fun profileName(members: List<Pair<String, UserProfile?>>, meId: String?, friends: List<UserProfile>): String? {
    val ref = members.firstOrNull { it.first != meId } ?: return null
    val embedded = ref.second
    val friend = friends.firstOrNull { it.id == ref.first }
    return embedded?.name?.takeIf { it.isNotBlank() }
        ?: friend?.name?.takeIf { it.isNotBlank() }
}

/** Chat row title: group name or member names, or the other person's name in a DM. */
fun roomTitle(room: Room, me: UserProfile?, friends: List<UserProfile>): String {
    val members = room.members.map { it.id to it.profile }
    val group = room.group
    if (group != null) {
        group.name?.takeIf { it.isNotBlank() }?.let { return it }
        val names = members.filter { it.first != me?.id }.mapNotNull { (id, profile) ->
            profile?.name?.takeIf { it.isNotBlank() }
                ?: friends.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() }
        }
        if (names.isNotEmpty()) return names.joinToString(", ")
        return "Group"
    }
    return profileName(members, me?.id, friends) ?: "Chat"
}

/** Messages with the answer to a collaboration invitation filled in, for the person who was invited. */
internal fun List<Room>.withInvitationAnswer(storyId: String, meId: String?, shown: Boolean): List<Room> = map { room ->
    room.copy(messages = room.messages.map { message ->
        val card = message.storyCard
        if (card == null || !card.isInvitation || message.sender == meId || !card.id.equals(storyId, ignoreCase = true)) {
            message
        } else {
            message.copy(storyCard = card.copy(status = if (shown) CARD_LISTED else CARD_HIDDEN))
        }
    })
}

/** What an invitation's card says once it's answered. */
const val CARD_LISTED = "listed"
const val CARD_HIDDEN = "hidden"

/** The other people in a chat, as far as their profiles are known. */
fun roomPeople(room: Room, meId: String?, friends: List<UserProfile>): List<UserProfile> = room.members
    .filter { it.id != meId }
    .mapNotNull { ref -> ref.profile ?: friends.firstOrNull { it.id == ref.id } }

/** Everyone in a group, with you: the server leaves you out of `members`. */
fun groupSize(room: Room, meId: String?): Int = room.members.count { it.id != meId } + if (room.pastGroup == true) 0 else 1

fun lastMessage(room: Room): Message? = room.messages.maxByOrNull { it.seq }

/** Whether this account tells others that their messages arrived and were read. */
fun sendsReceipts(state: AppState?): Boolean = state?.receiptRoutes == true && state.chatActivity?.receipts != false

/** Supporting line under a chat row title. */
fun roomPreview(room: Room, me: UserProfile?): String {
    if (room.typing.isNotEmpty()) return "typing..."
    val message = lastMessage(room) ?: return "Tap to start chatting"
    if (message.unsent == true) return "Message unsent"
    if (message.storyCard?.isInvitation == true && message.sender == me?.id) return "You invited them to collaborate"
    val text = message.text
    val body = when {
        !text.isNullOrBlank() -> text.trim()
        message.videoDuration != null -> "Video"
        message.image != null || message.snap == true -> "Photo"
        message.gifID != null -> "GIF"
        message.voiceDuration != null -> "Voice message"
        else -> "Message"
    }
    if (message.blast == true) return "Blast to friends · $body"
    return if (message.sender == me?.id) "You: $body" else body
}

/** One or two uppercase initials from a display name. */
fun initials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return ""
    fun firstGrapheme(word: String): String {
        val iterator = java.text.BreakIterator.getCharacterInstance()
        iterator.setText(word)
        val end = iterator.next()
        return if (end == java.text.BreakIterator.DONE) "" else word.substring(0, end)
    }
    return if (words.size == 1) {
        firstGrapheme(words.first()).uppercase(Locale.UK)
    } else {
        (firstGrapheme(words.first()) + firstGrapheme(words.last())).uppercase(Locale.UK)
    }
}

/**
 * Whether [meId] is going: true, false, or null when they have not answered. In `/state` the `going` field is only the attendee count,
 * so the attendee list decides.
 */
fun MeetupEvent.goingStatus(meId: String?): Boolean? = when {
    meId == null -> null
    attendees.any { it.id.equals(meId, ignoreCase = true) } -> true
    else -> going.me
}

enum class GroupPosition { Single, First, Middle, Last }

data class GroupedMessage(val message: Message, val position: GroupPosition)

private const val GROUP_WINDOW_SECONDS = 5 * 60L

/** Splits messages into same-sender runs (< 5 minutes apart, not across unsent rows). */
fun groupMessages(messages: List<Message>): List<GroupedMessage> {
    fun continues(earlier: Message, later: Message): Boolean {
        if (earlier.unsent == true || later.unsent == true) return false
        if (earlier.sender != later.sender) return false
        val gap = later.created.epochSeconds - earlier.created.epochSeconds
        return gap in 0..GROUP_WINDOW_SECONDS
    }
    return messages.mapIndexed { index, message ->
        val joinedPrev = index > 0 && continues(messages[index - 1], message)
        val joinedNext = index < messages.lastIndex && continues(message, messages[index + 1])
        val position = when {
            joinedPrev && joinedNext -> GroupPosition.Middle
            joinedPrev -> GroupPosition.Last
            joinedNext -> GroupPosition.First
            else -> GroupPosition.Single
        }
        GroupedMessage(message, position)
    }
}
