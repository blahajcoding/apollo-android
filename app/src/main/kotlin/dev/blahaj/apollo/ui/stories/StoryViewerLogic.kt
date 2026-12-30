package dev.blahaj.apollo.ui.stories

import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryPollReadResult
import dev.blahaj.apollo.client.StoryPollResult
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.userMessage
import java.util.UUID
import kotlin.math.roundToInt

data class StoryGroup(val authorId: String, val stories: List<Story>)

/** Queue across all authors in state order; taps walk stories, swipes walk people. */
data class StoryQueue(
    val groups: List<StoryGroup>,
    val groupIndex: Int,
    val storyIndex: Int,
) {
    val currentGroup: StoryGroup? get() = groups.getOrNull(groupIndex)
    val currentStory: Story? get() = currentGroup?.stories?.getOrNull(storyIndex)
    val currentAuthorId: String? get() = currentGroup?.authorId

    fun nextStory(): StoryQueue? {
        val group = currentGroup ?: return null
        if (storyIndex + 1 < group.stories.size) return copy(storyIndex = storyIndex + 1)
        if (groupIndex + 1 < groups.size) return copy(groupIndex = groupIndex + 1, storyIndex = 0)
        return null
    }

    fun previousStory(): StoryQueue? {
        val group = currentGroup ?: return null
        if (storyIndex > 0) return copy(storyIndex = storyIndex - 1)
        if (groupIndex > 0) {
            val previous = groups[groupIndex - 1]
            return copy(groupIndex = groupIndex - 1, storyIndex = (previous.stories.size - 1).coerceAtLeast(0))
        }
        return null
    }

    fun nextPerson(): StoryQueue? {
        if (groupIndex + 1 >= groups.size) return null
        return copy(groupIndex = groupIndex + 1, storyIndex = 0)
    }

    fun previousPerson(): StoryQueue? {
        if (groupIndex <= 0) return null
        return copy(groupIndex = groupIndex - 1, storyIndex = 0)
    }

    companion object {
        fun build(stories: List<Story>, authorId: String, storyId: String?): StoryQueue? {
            if (stories.isEmpty()) return null
            val grouped = LinkedHashMap<String, MutableList<Story>>()
            for (story in stories) {
                grouped.getOrPut(story.author) { mutableListOf() }.add(story)
            }
            val groups = grouped.map { (author, list) -> StoryGroup(author, list.sortedBy { it.created.epochSeconds }) }
            val groupIndex = groups.indexOfFirst { it.authorId == authorId }
            if (groupIndex < 0) return null
            val groupStories = groups[groupIndex].stories
            val requested = if (storyId != null) groupStories.indexOfFirst { it.id == storyId } else -1
            val storyIndex = when {
                requested >= 0 -> requested
                else -> groupStories.indexOfFirst { !it.viewed }.let { if (it >= 0) it else 0 }
            }
            return StoryQueue(groups, groupIndex, storyIndex)
        }
    }
}

const val STORY_PHOTO_MS = 6_000L
const val STORY_POLL_MS = 10_000L

fun storyDurationMs(story: Story, videoDurationMs: Long = 0L): Long = when {
    story.video -> videoDurationMs.coerceAtLeast(0L)
    story.poll != null -> STORY_POLL_MS
    else -> STORY_PHOTO_MS
}

/** Timer stops for chrome overlays, the keyboard, TalkBack, a finger hold, loading and backgrounding. */
fun shouldPauseStory(
    menuOpen: Boolean,
    sheetOpen: Boolean,
    imeVisible: Boolean,
    talkBack: Boolean,
    holding: Boolean,
    mediaReady: Boolean,
    appActive: Boolean,
): Boolean = menuOpen || sheetOpen || imeVisible || talkBack || holding || !mediaReady || !appActive

enum class StoryTapZone { Next, Previous }

/** Right 65% is next and left 35% previous in LTR; mirrored in RTL. */
fun storyTapZone(offsetX: Float, width: Float, rtl: Boolean): StoryTapZone {
    if (width <= 0f) return StoryTapZone.Next
    val fraction = (offsetX / width).coerceIn(0f, 1f)
    return if (!rtl) {
        if (fraction < 0.35f) StoryTapZone.Previous else StoryTapZone.Next
    } else {
        if (fraction <= 0.65f) StoryTapZone.Next else StoryTapZone.Previous
    }
}

fun pollPercentages(counts: List<Int>?, optionCount: Int): List<Int>? {
    if (counts == null) return null
    val values = List(optionCount) { index -> counts.getOrElse(index) { 0 }.coerceAtLeast(0) }
    val total = values.sum()
    if (total <= 0) return List(optionCount) { 0 }
    return values.map { (it * 100f / total).roundToInt().coerceIn(0, 100) }
}

fun pollTotalVotes(counts: List<Int>?): Int = counts?.sumOf { it.coerceAtLeast(0) } ?: 0

sealed interface PollVoteOutcome {
    data class Success(val result: StoryPollResult) : PollVoteOutcome
    data class Failure(val message: String) : PollVoteOutcome
}

/** Server confirms the vote; on failure nothing is filled in and the server text is returned. */
suspend fun submitPollVote(
    repo: ApolloRepository,
    storyId: String,
    choice: Int,
): PollVoteOutcome {
    val result = repo.votePoll(storyId, choice)
    return result.fold(
        onSuccess = { PollVoteOutcome.Success(it) },
        onFailure = { PollVoteOutcome.Failure(it.userMessage()) },
    )
}


/** One client id per reply draft until the text changes or the send succeeds. */
class StoryReplyDraft {
    var roomId: String? = null
    private var clientId: String? = null
    private var clientText: String? = null

    fun clientIdFor(body: String): String {
        if (clientId == null || clientText != body) {
            clientId = UUID.randomUUID().toString()
            clientText = body
        }
        return clientId!!
    }

    fun markSent() {
        clientId = null
        clientText = null
    }
}

suspend fun sendStoryReply(
    repo: ApolloRepository,
    draft: StoryReplyDraft,
    authorId: String,
    storyId: String,
    text: String,
): Result<String> {
    val clientId = draft.clientIdFor(text)
    val roomId = draft.roomId ?: repo.createRoom(listOf(authorId)).getOrElse { return Result.failure(it) }
    draft.roomId = roomId
    val result = repo.replyToStory(roomId, storyId, text, clientId)
    return result.fold(
        onSuccess = {
            draft.markSent()
            Result.success(roomId)
        },
        onFailure = { Result.failure(it) },
    )
}

/** State stories win on the same id; extra source stories (e.g. expired pinned ones) stay visible. */
fun mergeStorySources(stateStories: List<Story>, sourceStories: List<Story>): List<Story> {
    val merged = LinkedHashMap<String, Story>()
    for (story in stateStories) merged[story.id] = story
    for (story in sourceStories) {
        if (!merged.containsKey(story.id)) merged[story.id] = story
    }
    return merged.values.toList()
}

/**
 * Resolves the stories visible to the viewer for [source].
 * - "home" (or blank) uses the full stories feed.
 * - Any scoped source (e.g. chat card, profile pins, profile active stories) stays strictly within
 *   [sourceStories] while refreshing matching ids from [stateStories] so live vote/viewed state updates.
 */
fun resolveViewerStories(
    source: String,
    stateStories: List<Story>,
    sourceStories: List<Story>,
    requestedStoryId: String? = null,
    requestedAuthorId: String? = null,
): List<Story> {
    if (source.isBlank() || source == "home") {
        return mergeStorySources(stateStories, sourceStories)
    }
    val stateById = stateStories.associateBy { it.id }
    if (sourceStories.isNotEmpty()) {
        return sourceStories.map { stateById[it.id] ?: it }
    }
    if (source.startsWith("profile-stories-") && requestedAuthorId != null) {
        val authorStories = stateStories.filter { it.author == requestedAuthorId }
        if (authorStories.isNotEmpty()) return authorStories
    }
    return requestedStoryId?.let { id -> stateById[id]?.let(::listOf) }.orEmpty()
}

/** Merge /poll results without wiping a known choice when the server omits it. */
fun mergePollResult(current: PollUi?, result: StoryPollReadResult): PollUi? {
    val base = current ?: return null
    return base.copy(
        closed = result.closed,
        choice = result.choice ?: base.choice,
        counts = result.counts ?: base.counts,
        voting = false,
        checkingResults = false,
    )
}
