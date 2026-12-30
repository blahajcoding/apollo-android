package dev.blahaj.apollo.ui.chat

import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.data.GroupPosition
import dev.blahaj.apollo.data.groupMessages
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatLogicTest {
    private fun message(seq: Long, sender: String, minutesAgo: Long, text: String? = null) = Message(
        seq = seq,
        sender = sender,
        text = text,
        created = ApolloTime(1_000_000 - minutesAgo * 60),
    )

    @Test
    fun bubbleCornersFollowGroupPosition() {
        val theirSingle = bubbleCorners(GroupPosition.Single, mine = false)
        assertEquals(20.dp, theirSingle.topStart)
        assertEquals(20.dp, theirSingle.topEnd)
        assertEquals(6.dp, theirSingle.bottomStart)
        assertEquals(20.dp, theirSingle.bottomEnd)

        val mineSingle = bubbleCorners(GroupPosition.Single, mine = true)
        assertEquals(20.dp, mineSingle.topStart)
        assertEquals(20.dp, mineSingle.topEnd)
        assertEquals(20.dp, mineSingle.bottomStart)
        assertEquals(6.dp, mineSingle.bottomEnd)

        val theirFirst = bubbleCorners(GroupPosition.First, mine = false)
        assertEquals(20.dp, theirFirst.topStart)
        assertEquals(6.dp, theirFirst.bottomStart)

        val mineMiddle = bubbleCorners(GroupPosition.Middle, mine = true)
        assertEquals(6.dp, mineMiddle.topEnd)
        assertEquals(6.dp, mineMiddle.bottomEnd)
        assertEquals(20.dp, mineMiddle.topStart)
        assertEquals(20.dp, mineMiddle.bottomStart)

        val theirLast = bubbleCorners(GroupPosition.Last, mine = false)
        assertEquals(6.dp, theirLast.topStart)
        assertEquals(6.dp, theirLast.bottomStart)
        assertEquals(20.dp, theirLast.topEnd)
    }

    @Test
    fun groupedMessagesProduceExpectedRuns() {
        val msgs = listOf(
            message(1, "mina", 30, "one"),
            message(2, "mina", 28, "two"),
            message(3, "mina", 26, "three"),
            message(4, "mina", 20, "later"),
            message(5, "me", 19, "mine"),
        )
        val positions = groupMessages(msgs).map { it.position }
        assertEquals(
            listOf(
                GroupPosition.First,
                GroupPosition.Middle,
                GroupPosition.Last,
                GroupPosition.Single,
                GroupPosition.Single,
            ),
            positions,
        )
    }

    @Test
    fun historyPagingTriggerAtTopEdge() {
        assertFalse(shouldLoadEarlier(maxVisibleIndex = 4, itemCount = 5, hasEarlier = false, loading = false))
        assertFalse(shouldLoadEarlier(maxVisibleIndex = 4, itemCount = 5, hasEarlier = true, loading = true))
        assertFalse(shouldLoadEarlier(maxVisibleIndex = -1, itemCount = 0, hasEarlier = true, loading = false))
        assertFalse(shouldLoadEarlier(maxVisibleIndex = 3, itemCount = 5, hasEarlier = true, loading = false))
        assertTrue(shouldLoadEarlier(maxVisibleIndex = 4, itemCount = 5, hasEarlier = true, loading = false))
        assertTrue(shouldLoadEarlier(maxVisibleIndex = 5, itemCount = 5, hasEarlier = true, loading = false))
    }

    @Test
    fun reactionAndMediaHelpers() {
        val current = listOf(MessageReaction("👍", 1, true), MessageReaction("❤️", 2, false))
        assertEquals("", reactionTarget(current, "👍"))
        assertEquals("🔥", reactionTarget(current, "🔥"))
        val cleared = applyReaction(current, "")
        assertEquals(listOf(MessageReaction("❤️", 2, false)), cleared)
        val added = applyReaction(current, "🔥")
        assertEquals(listOf(MessageReaction("❤️", 2, false), MessageReaction("🔥", 1, true)), added)
        assertEquals("Photo", mediaTileLabel(MediaKind.Photo, null, null, expired = false, snap = null))
        assertEquals("Photo expired", mediaTileLabel(MediaKind.Photo, null, null, expired = true, snap = true))
        assertEquals("Voice message 0:08", mediaTileLabel(MediaKind.Voice, 8.0, null, null, null))
        assertEquals("0:08", formatDuration(8.0))
        assertEquals("1:05", formatDuration(65.4))
    }

    @Test
    fun demoSeedGroupsConsecutiveMessagesAndUsesGroupGaps() {
        val repo = demoRepo()
        val me = repo.me.value!!
        val room = repo.state.value!!.rooms.first { it.id == "room-suki" }
        val items = buildChatItems(room.messages, emptyList(), me.id, groupRoom = false, now = FIXED_NOW)
            .filterIsInstance<ChatItem.MessageItem>()
        val photo = items.first { it.message.image != null }
        val caption = items.first { it.message.text == "Look at these!" }
        assertEquals(GroupPosition.First, photo.position)
        assertEquals(GroupPosition.Last, caption.position)
        assertEquals(2.dp, chatGapBefore(GroupPosition.Last, hasOlder = true))
        assertEquals(2.dp, chatGapBefore(GroupPosition.Middle, hasOlder = true))
        assertEquals(12.dp, chatGapBefore(GroupPosition.First, hasOlder = true))
        assertEquals(12.dp, chatGapBefore(GroupPosition.Single, hasOlder = true))
        assertEquals(0.dp, chatGapBefore(GroupPosition.First, hasOlder = false))
        // Demo seed: Suki's photo and caption are 1 minute apart, so they group; other demo runs are > 5 min.
        assertTrue(caption.message.created.epochSeconds - photo.message.created.epochSeconds in 0..300)
    }

    @Test
    fun quoteOmitsInlineBase64ImagesButKeepsUrlsAndOpaqueIds() {
        val base64 = "/9j/" + "A".repeat(200)
        val inline = message(1, "me", 5, "Look").copy(image = base64)
        assertNull(messageToQuote(inline).image)
        assertTrue(isInlineImage(base64))

        val url = message(2, "me", 5, "Look").copy(image = "https://cdn.example/photo.jpg")
        assertEquals("https://cdn.example/photo.jpg", messageToQuote(url).image)
        assertFalse(isInlineImage(url.image))

        val opaque = message(3, "me", 5, "Look").copy(image = "demo-photo")
        assertEquals("demo-photo", messageToQuote(opaque).image)
        assertFalse(isInlineImage(opaque.image))
    }
}
