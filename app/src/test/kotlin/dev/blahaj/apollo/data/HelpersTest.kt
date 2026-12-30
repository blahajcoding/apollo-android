package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.GroupDetails
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class HelpersTest {
    private val now = 1_800_000_000L

    private fun message(seq: Long, sender: String, seconds: Long, text: String? = "hi", unsent: Boolean = false) =
        Message(seq = seq, sender = sender, text = text, created = ApolloTime(seconds), unsent = if (unsent) true else null)

    @Test
    fun relativeTimeBuckets() {
        assertEquals("now", relativeTime(now - 5, now))
        assertEquals("now", relativeTime(now + 30, now))
        assertEquals("5m", relativeTime(now - 5 * 60, now))
        assertEquals("8h", relativeTime(now - 8 * 3600, now))
        assertEquals("2d", relativeTime(now - 2 * 86_400, now))
        assertEquals("3w", relativeTime(now - 3 * 7 * 86_400, now))
    }

    @Test
    fun daySeparatorUsesTodayYesterdayAndDate() {
        val today = 1_800_000_000L // 2027-01-15 08:00 UTC
        assertEquals("Today", daySeparator(today, today, ZoneOffset.UTC))
        assertEquals("Yesterday", daySeparator(today - 86_400, today, ZoneOffset.UTC))
        assertEquals("Wed 13 Jan", daySeparator(today - 2 * 86_400, today, ZoneOffset.UTC))
    }

    @Test
    fun eventDateLabelFormatsDayMonthAndTime() {
        val epoch = 1_798_657_200L // 2026-12-30 19:00 UTC
        assertEquals("Wed 30 December, 19:00", eventDateLabel(epoch, ZoneOffset.UTC))
    }

    @Test
    fun roomTitleAndPreview() {
        val me = UserProfile("me", "Avery Quinn", "averyq")
        val mina = UserProfile("mina", "Mina Okafor", "minao")
        val theo = UserProfile("theo", "Theo Lindqvist", "theol")
        val friends = listOf(mina, theo)
        val dm = Room(
            id = "r1",
            members = listOf(PersonRef(mina.id, mina)),
            messages = listOf(
                Message(seq = 1, sender = "me", text = "Coffee?", created = ApolloTime(now - 200)),
                Message(seq = 2, sender = "mina", text = "Yes!", created = ApolloTime(now - 100)),
            ),
        )
        val group = Room(
            id = "g1",
            members = listOf(PersonRef(mina.id, mina), PersonRef(theo.id, theo)),
            group = GroupDetails(name = "Weekend Crew"),
        )
        val unnamedGroup = group.copy(group = GroupDetails(name = null))
        assertEquals("Mina Okafor", roomTitle(dm, me, friends))
        assertEquals("Weekend Crew", roomTitle(group, me, friends))
        assertEquals("Mina Okafor, Theo Lindqvist", roomTitle(unnamedGroup, me, friends))
        assertEquals("Yes!", roomPreview(dm, me))
        assertEquals(2L, lastMessage(dm)?.seq ?: 0L)

        fun preview(message: Message, typing: List<String> = emptyList()): String =
            roomPreview(dm.copy(messages = listOf(message), typing = typing), me)

        assertEquals("You: Coffee?", preview(Message(seq = 1, sender = "me", text = "Coffee?", created = ApolloTime(now))))
        assertEquals("Photo", preview(Message(seq = 1, sender = "mina", image = "x", created = ApolloTime(now))))
        assertEquals("GIF", preview(Message(seq = 1, sender = "mina", gifID = "g", created = ApolloTime(now))))
        assertEquals("Voice message", preview(Message(seq = 1, sender = "mina", voiceDuration = 3.0, created = ApolloTime(now))))
        assertEquals("Blast to friends · hi", preview(Message(seq = 1, sender = "mina", text = "hi", blast = true, created = ApolloTime(now))))
        assertEquals("Message unsent", preview(Message(seq = 1, sender = "mina", text = null, unsent = true, created = ApolloTime(now))))
        assertEquals("typing...", preview(Message(seq = 1, sender = "me", text = "x", created = ApolloTime(now)), listOf("mina")))
        assertEquals("Tap to start chatting", roomPreview(dm.copy(messages = emptyList()), me))
    }

    @Test
    fun initialsTakesOneOrTwoLetters() {
        assertEquals("MO", initials("Mina Okafor"))
        assertEquals("S", initials("  suki  "))
        assertEquals("MW", initials("mary jane watson"))
        assertEquals("", initials("   "))
    }

    @Test
    fun groupMessagesRunsAndBreaks() {
        val start = now - 1000
        val messages = listOf(
            message(1, "a", start),
            message(2, "a", start + 60),
            message(3, "a", start + 180),
            message(4, "b", start + 300),
            message(5, "a", start + 600),
            message(6, "a", start + 601, unsent = true),
            message(7, "a", start + 602),
            message(8, "a", start + 1000),
        )
        val positions = groupMessages(messages).map { it.position }
        assertEquals(
            listOf(
                GroupPosition.First,
                GroupPosition.Middle,
                GroupPosition.Last,
                GroupPosition.Single,
                GroupPosition.Single,
                GroupPosition.Single,
                GroupPosition.Single,
                GroupPosition.Single,
            ),
            positions,
        )
    }
}
