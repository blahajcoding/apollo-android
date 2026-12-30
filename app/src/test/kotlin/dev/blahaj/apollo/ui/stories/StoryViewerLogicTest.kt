package dev.blahaj.apollo.ui.stories

import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.StoryPollReadResult
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryPoll
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryViewerLogicTest {
    private val now = 1_800_000_000L

    private fun repo() = DemoApolloRepository(CoroutineScope(Dispatchers.Unconfined), clock = { now })

    private fun story(
        id: String,
        author: String,
        viewed: Boolean = false,
        poll: Boolean = false,
    ) = Story(
        id = id,
        author = author,
        text = "Text $id",
        viewed = viewed,
        public = true,
        created = ApolloTime(now - 3600),
        poll = if (poll) StoryPoll(question = "Q?", options = listOf("A", "B")) else null,
    )

    @Test
    fun queueWalksStoriesAndPeople() {
        val stories = listOf(
            story("a1", "A"),
            story("a2", "A"),
            story("b1", "B"),
            story("c1", "C"),
            story("c2", "C"),
        )
        val start = StoryQueue.build(stories, "A", null)
        assertNotNull(start)
        assertEquals("a1", start!!.currentStory?.id)
        val a2 = start.nextStory()!!
        assertEquals("a2", a2.currentStory?.id)
        val b1 = a2.nextStory()!!
        assertEquals("b1", b1.currentStory?.id)
        assertEquals("B", b1.currentAuthorId)
        val c1 = b1.nextStory()!!
        assertEquals("c1", c1.currentStory?.id)
        val c2 = c1.nextStory()!!
        assertEquals("c2", c2.currentStory?.id)
        assertNull(c2.nextStory())
        val backToC1 = c2.previousStory()!!
        assertEquals("c1", backToC1.currentStory?.id)
        val backToB1 = backToC1.previousStory()!!
        assertEquals("b1", backToB1.currentStory?.id)
        val backToA2 = backToB1.previousStory()!!
        assertEquals("a2", backToA2.currentStory?.id)

        val nextPerson = b1.nextPerson()!!
        assertEquals("C", nextPerson.currentAuthorId)
        assertEquals("c1", nextPerson.currentStory?.id)
        assertNull(c2.nextPerson())
        val previousPerson = nextPerson.previousPerson()!!
        assertEquals("B", previousPerson.currentAuthorId)
        assertEquals("b1", previousPerson.currentStory?.id)
        assertNull(start.previousPerson())
        assertNull(start.previousStory())

        val fromStory = StoryQueue.build(stories, "B", "b1")!!
        assertEquals("b1", fromStory.currentStory?.id)
        val unseenStart = StoryQueue.build(
            listOf(story("x1", "X", viewed = true), story("x2", "X", viewed = false)),
            "X",
            null,
        )!!
        assertEquals("x2", unseenStart.currentStory?.id)
        assertNull(StoryQueue.build(stories, "missing", null))
    }

    @Test
    fun timerPausesForOverlaysKeyboardTalkBackHoldAndLoading() {
        assertFalse(
            shouldPauseStory(
                menuOpen = false,
                sheetOpen = false,
                imeVisible = false,
                talkBack = false,
                holding = false,
                mediaReady = true,
                appActive = true,
            ),
        )
        val base = listOf(
            arrayOf(true, false, false, false, false, true, true),
            arrayOf(false, true, false, false, false, true, true),
            arrayOf(false, false, true, false, false, true, true),
            arrayOf(false, false, false, true, false, true, true),
            arrayOf(false, false, false, false, true, true, true),
            arrayOf(false, false, false, false, false, false, true),
            arrayOf(false, false, false, false, false, true, false),
        )
        for (row in base) {
            assertTrue(
                shouldPauseStory(
                    menuOpen = row[0],
                    sheetOpen = row[1],
                    imeVisible = row[2],
                    talkBack = row[3],
                    holding = row[4],
                    mediaReady = row[5],
                    appActive = row[6],
                ),
            )
        }
        assertEquals(6_000L, storyDurationMs(story("s", "A")))
        assertEquals(10_000L, storyDurationMs(story("p", "A", poll = true)))
        assertEquals(12_000L, storyDurationMs(Story(id = "v", author = "A", video = true), videoDurationMs = 12_000L))
    }

    @Test
    fun tapZonesMirrorInRtl() {
        assertEquals(StoryTapZone.Previous, storyTapZone(0.10f, 1f, rtl = false))
        assertEquals(StoryTapZone.Previous, storyTapZone(0.34f, 1f, rtl = false))
        assertEquals(StoryTapZone.Next, storyTapZone(0.35f, 1f, rtl = false))
        assertEquals(StoryTapZone.Next, storyTapZone(0.70f, 1f, rtl = false))
        assertEquals(StoryTapZone.Next, storyTapZone(0.10f, 1f, rtl = true))
        assertEquals(StoryTapZone.Next, storyTapZone(0.65f, 1f, rtl = true))
        assertEquals(StoryTapZone.Previous, storyTapZone(0.66f, 1f, rtl = true))
        assertEquals(StoryTapZone.Previous, storyTapZone(0.90f, 1f, rtl = true))
    }

    @Test
    fun pollVoteSuccessUpdatesCountsAndFailureKeepsNoFill() = runTest {
        val repo = repo()
        val success = submitPollVote(repo, "story-suki-poll", 0)
        assertTrue(success is PollVoteOutcome.Success)
        val result = (success as PollVoteOutcome.Success).result
        assertEquals(0, result.choice)
        assertEquals(listOf(5, 2, 1), result.counts)
        assertFalse(result.closed)

        val ownFailure = submitPollVote(repo, "story-me-1", 0)
        assertTrue(ownFailure is PollVoteOutcome.Failure)
        assertEquals("You can't vote in your own poll.", (ownFailure as PollVoteOutcome.Failure).message)

        val invalidFailure = submitPollVote(repo, "story-suki-poll", 99)
        assertTrue(invalidFailure is PollVoteOutcome.Failure)
        assertEquals("Choose an answer.", (invalidFailure as PollVoteOutcome.Failure).message)
        val unchanged = repo.state.value!!.stories.first { it.id == "story-suki-poll" }.poll!!
        assertEquals(0, unchanged.choice)

        assertEquals(listOf(57, 29, 14), pollPercentages(listOf(4, 2, 1), 3))
        assertNull(pollPercentages(null, 3))
        assertEquals(7, pollTotalVotes(listOf(4, 2, 1)))
    }

    private class ReplyRepo(private val base: DemoApolloRepository) : ApolloRepository by base {
        var createCalls = 0
        val sentClientIds = mutableListOf<String>()
        val sentTexts = mutableListOf<String?>()
        val sentRooms = mutableListOf<String>()
        var failSend = true

        override suspend fun createRoom(members: List<String>): Result<String> {
            createCalls++
            return Result.success("room-reply-$createCalls")
        }

        override suspend fun sendMessage(
            roomId: String,
            text: String?,
            photoJpeg: ByteArray?,
            snap: Boolean?,
            gifId: String?,
            reply: MessageQuote?,
            mentions: List<UserMention>?,
            clientId: String,
        ): Result<Long?> {
            sentRooms += roomId
            sentTexts += text
            sentClientIds += clientId
            return if (failSend) Result.failure(IOException("timeout")) else Result.success(1L)
        }
    }

    @Test
    fun replyRetryReusesClientIdAndRoomAndChangesOnlyWithText() = runTest {
        val repo = ReplyRepo(repo())
        val draft = StoryReplyDraft()
        assertTrue(sendStoryReply(repo, draft, "user-mina", "hi").isFailure)
        assertEquals(1, repo.createCalls)
        val firstId = repo.sentClientIds.single()
        assertEquals("Replying to your story: hi", repo.sentTexts.single())

        assertTrue(sendStoryReply(repo, draft, "user-mina", "hi").isFailure)
        assertEquals(1, repo.createCalls)
        assertEquals(firstId, repo.sentClientIds[1])
        assertEquals("room-reply-1", repo.sentRooms[1])

        assertTrue(sendStoryReply(repo, draft, "user-mina", "hello").isFailure)
        assertEquals(1, repo.createCalls)
        assertNotEquals(firstId, repo.sentClientIds[2])

        repo.failSend = false
        assertTrue(sendStoryReply(repo, draft, "user-mina", "hello").isSuccess)
        assertEquals(repo.sentClientIds[2], repo.sentClientIds[3])
        assertEquals(1, repo.createCalls)

        assertTrue(sendStoryReply(repo, draft, "user-mina", "hello").isSuccess)
        assertNotEquals(repo.sentClientIds[3], repo.sentClientIds[4])
        assertEquals(1, repo.createCalls)
    }

    @Test
    fun viewerSourceKeepsLatestFourKeysAndMergeLetsStateWin() {
        val stories = (1..5).map { story("s$it", "A") }
        for ((index, item) in stories.withIndex()) {
            StoryViewerSource.put("key$index", listOf(item))
        }
        assertNull(StoryViewerSource.get("key0"))
        assertEquals("s2", StoryViewerSource.get("key1")?.single()?.id)
        assertEquals("s5", StoryViewerSource.get("key4")?.single()?.id)

        val state = story("same", "A", poll = true)
        val fromSource = story("same", "A").copy(text = "old copy")
        val extra = story("extra", "B")
        val merged = mergeStorySources(listOf(state), listOf(fromSource, extra))
        assertEquals(listOf("same", "extra"), merged.map { it.id })
        assertEquals("Text same", merged.first().text)
        assertEquals(2, merged.first().poll?.options?.size)

        val poll = PollUi(
            question = "Q?",
            options = listOf("A", "B"),
            x = 0.5,
            y = 0.5,
            scale = 1.0,
            rotation = 0.0,
            closed = false,
            choice = 1,
            counts = listOf(1, 2),
            checkingResults = true,
        )
        val mergedPoll = mergePollResult(poll, StoryPollReadResult(closed = true, choice = null, counts = null))!!
        assertEquals(1, mergedPoll.choice)
        assertEquals(listOf(1, 2), mergedPoll.counts)
        assertEquals(true, mergedPoll.closed)
        assertFalse(mergedPoll.checkingResults)
    }

    @Test
    fun storiesPlayOldestFirstWhateverTheServerOrder() {
        val newestFirst = listOf(3L, 2L, 1L).map {
            dev.blahaj.apollo.client.Story(id = "s$it", author = "A", created = dev.blahaj.apollo.client.ApolloTime(it), viewed = it == 1L)
        }
        val queue = StoryQueue.build(newestFirst, "A", null)!!
        assertEquals("s2", queue.currentStory!!.id)
        assertEquals("s3", queue.nextStory()!!.currentStory!!.id)
    }

    @Test
    fun fittedImageSizeStaysInsideFrameKeepingAspect() {
        val frameWidth = 411.dp
        val frameHeight = 411.dp * 16f / 9f
        val tall = fittedImageSize(0.45f, frameWidth, frameHeight)
        assertEquals(frameHeight.value, tall.height.value, 0.01f)
        assertEquals(frameHeight.value * 0.45f, tall.width.value, 0.01f)
        assertTrue(tall.width <= frameWidth)

        val wide = fittedImageSize(16f / 9f, frameWidth, frameHeight)
        assertEquals(frameWidth.value, wide.width.value, 0.01f)
        assertEquals(frameWidth.value / (16f / 9f), wide.height.value, 0.01f)
        assertTrue(wide.height <= frameHeight)
    }
}
