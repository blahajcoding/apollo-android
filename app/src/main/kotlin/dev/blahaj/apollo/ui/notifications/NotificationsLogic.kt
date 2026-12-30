package dev.blahaj.apollo.ui.notifications

import androidx.annotation.DrawableRes
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.NotificationCursor
import dev.blahaj.apollo.client.NotificationItem
import dev.blahaj.apollo.ui.nav.Route

data class NotificationLabel(
    val name: String?,
    val action: String,
)

private val FRIEND_KINDS = setOf(
    "friend_request",
    "friend_accept",
    "friend_accepted",
    "friend_removed",
    "friend",
)

/** The live server uses short names for some types. */
fun notificationKind(item: NotificationItem): String = when (item.kind) {
    "request" -> "friend_request"
    "accepted" -> "friend_accepted"
    "rsvp" -> "event_rsvp"
    "invite" -> "event_invite"
    "cancelled" -> "event_cancelled"
    else -> item.kind
}

fun notificationLabel(item: NotificationItem): NotificationLabel {
    val name = item.name?.takeIf { it.isNotBlank() }
        ?: item.actor?.profile?.name?.takeIf { it.isNotBlank() }
    val action = when (notificationKind(item)) {
        "reaction" -> "reacted to your message"
        "reply" -> "replied to your message"
        "mention" -> "mentioned you"
        "friend_request" -> "sent you a friend request"
        "friend_accept", "friend_accepted" -> "accepted your friend request"
        "friend_removed" -> "is no longer your friend"
        "event_invite" -> item.eventTitle?.takeIf { it.isNotBlank() }?.let { "invited you to $it" } ?: "invited you to an event"
        "event_rsvp" -> if (name == null) item.eventTitle?.takeIf { it.isNotBlank() }?.let { "New response to $it" } ?: "New response to your event" else item.eventTitle?.takeIf { it.isNotBlank() }?.let { "responded to $it" } ?: "responded to your event"
        "event_cancel", "event_cancelled" -> item.eventTitle?.takeIf { it.isNotBlank() }?.let { "cancelled $it" } ?: "cancelled an event"
        "story_view" -> "viewed your story"
        "story_reaction" -> "reacted to your story"
        "story_reply" -> "replied to your story"
        "note_vote" -> "voted on your note"
        "note_reply" -> "replied to your note"
        "blast" -> "sent you a blast"
        "message" -> "sent you a message"
        else -> item.preview?.takeIf { it.isNotBlank() } ?: "New activity"
    }
    return NotificationLabel(name, action)
}

private val KNOWN_KINDS = setOf(
    "reaction", "reply", "mention", "friend_request", "friend_accept", "friend_accepted",
    "friend_removed", "event_invite", "event_rsvp", "event_cancel", "event_cancelled",
    "story_view", "story_reaction", "story_reply", "note_vote", "note_reply", "blast", "message",
)

fun notificationUnknown(item: NotificationItem): Boolean = notificationKind(item) !in KNOWN_KINDS

@DrawableRes
fun notificationKindIcon(kind: String): Int = when (kind) {
    "reaction" -> R.drawable.ic_add_reaction
    "reply" -> R.drawable.ic_reply
    "mention" -> R.drawable.ic_alternate_email
    "friend_request", "friend_accept", "friend_accepted", "friend_removed", "friend" -> R.drawable.ic_person_add
    "event_invite", "event_rsvp", "event_cancel", "event_cancelled" -> R.drawable.ic_event
    "story_view", "story_reaction", "story_reply" -> R.drawable.ic_play_arrow_filled
    "note_vote" -> R.drawable.ic_keyboard_arrow_up
    "note_reply", "message" -> R.drawable.ic_chat_bubble
    "blast" -> R.drawable.ic_campaign
    else -> R.drawable.ic_notifications
}

fun notificationRoute(item: NotificationItem): Route? {
    item.roomID?.takeIf { it.isNotBlank() }?.let { return Route.Chat(it, item.seq) }
    item.eventID?.takeIf { it.isNotBlank() }?.let { return Route.EventDetail(it) }
    if (notificationKind(item) in FRIEND_KINDS) return Route.FindFriends
    item.actor?.id?.takeIf { it.isNotBlank() }?.let { return Route.Profile(it) }
    return null
}

fun notificationIsEffectiveSeen(item: NotificationItem, openedIds: Set<String>): Boolean =
    item.seen || item.id in openedIds

fun splitNotifications(
    items: List<NotificationItem>,
    openedIds: Set<String>,
): Pair<List<NotificationItem>, List<NotificationItem>> {
    val newItems = items.filter { !notificationIsEffectiveSeen(it, openedIds) }
    val earlier = items.filter { notificationIsEffectiveSeen(it, openedIds) }
    return newItems to earlier
}

/** What to mark as read once [items] are on screen. */
fun unreadNotificationIds(items: List<NotificationItem>): List<Long> =
    items.filterNot { it.seen }.mapNotNull { item -> item.id.toLongOrNull()?.takeIf { it > 0L } }

fun shouldLoadMoreNotifications(more: Boolean, loading: Boolean, loadingMore: Boolean, itemCount: Int): Boolean =
    more && !loading && !loadingMore && itemCount > 0

fun mergeNotificationPages(
    existing: List<NotificationItem>,
    incoming: List<NotificationItem>,
): List<NotificationItem> = (existing + incoming).distinctBy { it.id }

/** Prefer the server cursor; otherwise page from the oldest loaded item's timestamp. */
fun notificationNextBefore(cursor: NotificationCursor?, items: List<NotificationItem>): String? {
    cursor?.before?.takeIf { it.isNotBlank() }?.let { return it }
    return items.minOfOrNull { it.created.epochSeconds }?.toString()
}
