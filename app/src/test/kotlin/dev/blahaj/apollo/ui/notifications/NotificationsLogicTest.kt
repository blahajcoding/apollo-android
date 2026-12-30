package dev.blahaj.apollo.ui.notifications

import kotlinx.serialization.json.JsonPrimitive
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.NotificationCursor
import dev.blahaj.apollo.client.NotificationItem
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.nav.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationsLogicTest {
    private val mina = UserProfile("u-mina", "Mina Okafor", "minao")

    private fun item(
        id: String = "n1",
        kind: String = "reaction",
        roomID: String? = null,
        eventID: String? = null,
        seq: Long? = null,
        preview: String? = null,
        seen: Boolean = false,
        actor: PersonRef? = PersonRef(mina.id, mina),
        created: Long = 1_000,
    ) = NotificationItem(
        id = id,
        kind = kind,
        actor = actor,
        name = actor?.profile?.name,
        created = ApolloTime(created),
        seen = seen,
        roomID = roomID,
        eventID = eventID,
        seq = seq,
        preview = preview,
    )

    @Test
    fun labelsKnownAndUnknownKinds() {
        assertEquals(NotificationLabel("Mina Okafor", "reacted to your message"), notificationLabel(item()))
        assertEquals(
            NotificationLabel("Mina Okafor", "sent you a friend request"),
            notificationLabel(item(kind = "friend_request")),
        )
        assertEquals(
            NotificationLabel("Mina Okafor", "invited you to Soup supper"),
            notificationLabel(item(kind = "event_invite").copy(eventTitle = "Soup supper")),
        )
        val unknownWithPreview = item(kind = "future_thing", preview = "Something new happened")
        assertEquals(NotificationLabel("Mina Okafor", "Something new happened"), notificationLabel(unknownWithPreview))
        assertTrue(notificationUnknown(unknownWithPreview))
        val unknownNoPreview = item(kind = "future_thing", preview = null)
        assertEquals(NotificationLabel("Mina Okafor", "New activity"), notificationLabel(unknownNoPreview))
    }

    @Test
    fun routesFollowSpecification() {
        assertEquals(Route.Chat("room-mina", 42L), notificationRoute(item(roomID = "room-mina", seq = 42L)))
        assertEquals(Route.EventDetail("event-1"), notificationRoute(item(kind = "event_rsvp", eventID = "event-1")))
        assertEquals(Route.FindFriends, notificationRoute(item(kind = "friend_request")))
        assertEquals(Route.Profile(mina.id), notificationRoute(item(kind = "story_view")))
        assertNull(notificationRoute(item(actor = null, kind = "unknown")))
    }

    @Test
    fun openingClearsDotLocallyAndSplitsGroups() {
        val unseen = item(id = "a", seen = false)
        val seen = item(id = "b", seen = true)
        val before = splitNotifications(listOf(unseen, seen), emptySet())
        assertEquals(listOf(unseen), before.first)
        assertEquals(listOf(seen), before.second)
        val after = splitNotifications(listOf(unseen, seen), setOf("a"))
        assertTrue(after.first.isEmpty())
        assertEquals(listOf(unseen, seen), after.second)
    }

    @Test
    fun pagingTriggerRequiresMoreAndNotLoading() {
        assertTrue(shouldLoadMoreNotifications(more = true, loading = false, loadingMore = false, itemCount = 3))
        assertTrue(!shouldLoadMoreNotifications(more = false, loading = false, loadingMore = false, itemCount = 3))
        assertTrue(!shouldLoadMoreNotifications(more = true, loading = true, loadingMore = false, itemCount = 3))
        assertTrue(!shouldLoadMoreNotifications(more = true, loading = false, loadingMore = true, itemCount = 3))
        assertTrue(!shouldLoadMoreNotifications(more = true, loading = false, loadingMore = false, itemCount = 0))
    }

    @Test
    fun pagesDeduplicateByAndContinueFromOldestItemOrCursor() {
        val newest = item(id = "a", created = 300)
        val oldest = item(id = "b", created = 100)
        val middle = item(id = "c", created = 200)
        val duplicate = item(id = "b", created = 100)
        val firstPage = mergeNotificationPages(emptyList(), listOf(newest, oldest, duplicate))
        assertEquals(listOf("a", "b"), firstPage.map { it.id })
        val merged = mergeNotificationPages(firstPage, listOf(duplicate, middle))
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })

        assertEquals("100", notificationNextBefore(null, listOf(newest, oldest, middle)))
        val cursor = NotificationCursor(before = "77", skip = JsonPrimitive(2))
        assertEquals("77", notificationNextBefore(cursor, listOf(newest, oldest, middle)))
        assertEquals("100", notificationNextBefore(NotificationCursor(before = null, skip = JsonPrimitive(2)), listOf(newest, oldest, middle)))
    }

    @Test
    fun liveServerTypeNames() {
        fun item(kind: String, name: String?) = NotificationItem(id = "x", kind = kind, name = name, eventTitle = "Picnic")
        assertEquals("sent you a friend request", notificationLabel(item("request", "Ann")).action)
        assertEquals("accepted your friend request", notificationLabel(item("accepted", "Ann")).action)
        assertEquals("responded to Picnic", notificationLabel(item("rsvp", "Ann")).action)
        assertEquals(NotificationLabel(null, "New response to Picnic"), notificationLabel(item("rsvp", null)))
        assertEquals("sent you a message", notificationLabel(item("message", "Ann")).action)
    }
}
