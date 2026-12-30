package dev.blahaj.apollo.ui.stories

import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.Story
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoryViewerScopeTest {
    private fun story(id: String, author: String, t: Long, viewed: Boolean = false, vote: Int? = null) = Story(
        id = id,
        author = author,
        created = ApolloTime(t),
        viewed = viewed,
        vote = vote,
    )

    private val feedStories = listOf(
        story("alice-1", "alice", 100L),
        story("alice-2", "alice", 200L),
        story("bob-1", "bob", 300L),
        story("carol-1", "carol", 400L),
    )

    @Test
    fun chatSharedStoryShowsOnlyThatStoryAndClosesAtEnd() {
        val shared = story("bob-1", "bob", 300L)
        val scoped = resolveViewerStories(
            source = "card-bob-1",
            stateStories = feedStories,
            sourceStories = listOf(shared),
            requestedStoryId = "bob-1",
        )
        val queue = StoryQueue.build(scoped, authorId = "bob", storyId = "bob-1")!!
        assertEquals(1, queue.groups.size)
        assertEquals(listOf("bob-1"), queue.currentGroup?.stories?.map { it.id })
        assertNull(queue.nextStory())
        assertNull(queue.previousStory())
        assertNull(queue.nextPerson())
        assertNull(queue.previousPerson())
    }

    @Test
    fun profilePinnedStoriesStayStrictlyWithinThatPersonsPins() {
        val pins = listOf(
            story("alice-pin-1", "alice", 10L),
            story("alice-pin-2", "alice", 20L),
        )
        val scoped = resolveViewerStories(
            source = "profile-pins-alice",
            stateStories = feedStories,
            sourceStories = pins,
            requestedStoryId = "alice-pin-1",
        )
        val queue = StoryQueue.build(scoped, authorId = "alice", storyId = "alice-pin-1")!!
        assertEquals(1, queue.groups.size)
        assertEquals(listOf("alice-pin-1", "alice-pin-2"), queue.currentGroup?.stories?.map { it.id })
        val second = queue.nextStory()!!
        assertEquals("alice-pin-2", second.currentStory?.id)
        assertNull(second.nextStory())
        assertNull(queue.nextPerson())
        assertNull(queue.previousPerson())
    }

    @Test
    fun profileActiveStoriesStayStrictlyWithinThatPersonsActiveStories() {
        val aliceActive = listOf(story("alice-1", "alice", 100L), story("alice-2", "alice", 200L))
        val scoped = resolveViewerStories(
            source = "profile-stories-alice",
            stateStories = feedStories,
            sourceStories = aliceActive,
            requestedStoryId = "alice-1",
        )
        val queue = StoryQueue.build(scoped, authorId = "alice", storyId = "alice-1")!!
        assertEquals(1, queue.groups.size)
        assertNull(queue.nextPerson())
        assertNull(queue.nextStory()?.nextStory())
    }

    @Test
    fun scopedSourceStillPicksUpLiveStateUpdatesForMatchingStory() {
        val stale = story("bob-1", "bob", 300L, viewed = false, vote = 0)
        val freshFeed = listOf(
            story("alice-1", "alice", 100L),
            story("bob-1", "bob", 300L, viewed = true, vote = 1),
        )
        val scoped = resolveViewerStories(
            source = "card-bob-1",
            stateStories = freshFeed,
            sourceStories = listOf(stale),
            requestedStoryId = "bob-1",
        )
        assertEquals(1, scoped.size)
        assertEquals(true, scoped.single().viewed)
        assertEquals(1, scoped.single().vote)
    }

    @Test
    fun homeFeedPreservesNormalMultiPersonBehaviour() {
        val resolved = resolveViewerStories(
            source = "home",
            stateStories = feedStories,
            sourceStories = emptyList(),
            requestedStoryId = "alice-1",
        )
        val queue = StoryQueue.build(resolved, authorId = "alice", storyId = "alice-1")!!
        assertEquals(3, queue.groups.size)
        assertEquals("bob", queue.nextPerson()?.currentAuthorId)
    }
    @Test
    fun profileStoriesProcessRestoreStaysScopedToThatAuthor() {
        val scoped = resolveViewerStories(
            source = "profile-stories-alice",
            stateStories = feedStories,
            sourceStories = emptyList(),
            requestedStoryId = null,
            requestedAuthorId = "alice",
        )
        val queue = StoryQueue.build(scoped, authorId = "alice", storyId = null)!!
        assertEquals(1, queue.groups.size)
        assertEquals(listOf("alice-1", "alice-2"), queue.currentGroup?.stories?.map { it.id })
        assertNull(queue.nextPerson())
    }
}
