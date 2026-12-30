package dev.blahaj.apollo.ui.compose_story

import dev.blahaj.apollo.client.CreateStoryOptions
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryPollInput
import dev.blahaj.apollo.client.StorySend
import dev.blahaj.apollo.data.ApolloRepository
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object StoryPoster {
    fun buildOptions(draft: StoryDraft, photoBase64: String?, videoBase64: String? = null): CreateStoryOptions {
        val textOnly = shouldSendTextOnly(draft)
        val baseText = draft.layers.firstOrNull { it.kind == LAYER_TEXT && it.id == "text-base" }?.text?.trim()
            ?: draft.layers.firstOrNull { it.kind == LAYER_TEXT }?.text?.trim()
        val poll = draft.poll?.let { poll ->
            val options = poll.options.map { it.trim() }.filter { it.isNotEmpty() }
            StoryPollInput(
                question = poll.question.trim(),
                options = options,
                x = poll.x,
                y = poll.y,
                scale = poll.scale,
                rotation = poll.rotation,
                aspect = poll.aspect,
            )
        }
        return CreateStoryOptions(
            photo = if (textOnly) null else photoBase64,
            video = videoBase64,
            text = if (textOnly) baseText?.takeIf { it.isNotEmpty() } else null,
            isPublic = draft.isPublic,
            clientID = draft.clientId,
            overlayText = if (textOnly) null else overlayText(draft),
            poll = poll,
            songLink = draft.song?.songLink,
        )
    }

    /** The first try of a post: what was sent, and which of my stories existed before it. */
    data class Attempt(val draft: StoryDraft, val knownIds: Set<String>)

    /** @property olderVersion the first try had arrived after all, so edits made since then are not in the story. */
    data class Posted(val id: String, val olderVersion: Boolean = false)

    private fun myStories(repo: ApolloRepository): List<Story> {
        val me = repo.me.value?.id ?: return emptyList()
        return repo.state.value?.stories.orEmpty().filter { it.author == me }
    }

    fun firstAttempt(repo: ApolloRepository, draft: StoryDraft): Attempt =
        Attempt(draft, myStories(repo).mapTo(HashSet()) { it.id })

    /**
     * Posts [draft]. When an [earlier] try failed, first looks whether it reached Apollo anyway (its reply can be lost), so nothing is
     * posted twice. Either way the story ends up with the audience chosen now, or this reports a failure.
     */
    suspend fun postOrRecover(
        repo: ApolloRepository,
        draft: StoryDraft,
        earlier: Attempt?,
        bake: suspend (StoryDraft) -> StoryMedia,
    ): Result<Posted> {
        if (earlier != null) {
            repo.refresh()
            val arrived = myStories(repo).firstOrNull { it.id !in earlier.knownIds }
            if (arrived != null) {
                val sameContent = earlier.draft.copy(isPublic = draft.isPublic, collaborators = draft.collaborators) == draft
                return withAudience(repo, arrived.id, arrived.public, draft.isPublic).map { Posted(it, olderVersion = !sameContent) }
            }
        }
        var shownPublic: Boolean? = null
        val id = post(repo, draft, onAudience = { shownPublic = it }, bake = bake).getOrElse { return Result.failure(it) }
        return withAudience(repo, id, shownPublic ?: draft.isPublic, draft.isPublic).map { Posted(it) }
    }

    /**
     * Invites the draft's collaborators to the posted story; Apollo takes invitations only for a story that exists. Returns what to tell
     * the user when someone wasn't invited.
     */
    suspend fun inviteCollaborators(repo: ApolloRepository, storyId: String, draft: StoryDraft): String? {
        if (draft.collaborators.isEmpty()) return null
        val failed = "Your story is posted, but the invitations weren't sent. Hold your story to invite people."
        val open = repo.getStoryRecipients(storyId, StorySend.Invite).getOrElse { return failed }
        val eligible = open.recipients.mapTo(HashSet()) { it.lowercase() }
        val sent = open.sent.mapTo(HashSet()) { it.lowercase() }
        val wanted = draft.collaborators.filter { it.lowercase() !in sent }
        val people = wanted.filter { it.lowercase() in eligible }
        if (people.isNotEmpty()) repo.sendStory(storyId, StorySend.Invite, people).getOrElse { return failed }
        val left = wanted.size - people.size
        return if (left == 0) null else "Your story is posted. $left of the people you chose can't be invited."
    }

    private suspend fun withAudience(repo: ApolloRepository, id: String, actual: Boolean, wanted: Boolean): Result<String> {
        if (actual == wanted) return Result.success(id)
        return repo.setStoryAudience(id, wanted).fold(
            onSuccess = { Result.success(id) },
            onFailure = {
                val now = if (actual) "public" else "friends only"
                Result.failure(IllegalStateException("Your story is posted, but it's still $now. Try again to change that."))
            },
        )
    }

    /**
     * Posts [draft]; success is reported only when the server returns a non-blank story id.
     * Every attempt reuses draft.clientId so a retry is idempotent on the server.
     */
    suspend fun post(
        repo: ApolloRepository,
        draft: StoryDraft,
        onAudience: (Boolean?) -> Unit = {},
        bake: suspend (StoryDraft) -> StoryMedia,
    ): Result<String> {
        return try {
            val media = if (shouldSendTextOnly(draft)) null else bake(draft)
            val options = withContext(Dispatchers.Default) {
                val base64 = Base64.getEncoder()
                buildOptions(draft, media?.photo?.let(base64::encodeToString), media?.video?.let(base64::encodeToString))
            }
            val result = repo.createStory(options)
            result.mapCatching { response ->
                val id = response.id.trim()
                if (id.isEmpty()) throw IllegalStateException("Apollo didn't return a story id.")
                onAudience(response.isPublic)
                id
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }
}
