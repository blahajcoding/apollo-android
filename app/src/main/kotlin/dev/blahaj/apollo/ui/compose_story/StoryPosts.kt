package dev.blahaj.apollo.ui.compose_story

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.NotSent
import dev.blahaj.apollo.data.SendingItem
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.video.VideoTools
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

/** How posting one draft is going. */
class StoryPost internal constructor(val draftId: String) {
    var posting by mutableStateOf(false)
        internal set
    var posted by mutableStateOf(false)
        internal set
    var error by mutableStateOf<String?>(null)
    internal var attempt: StoryPoster.Attempt? = null

    /** Converting a video takes seconds; trying again with the same draft must not repeat it. */
    internal var baked: Pair<StoryDraft, StoryMedia>? = null
}

/** Posts stories. It belongs to the app, not to the editor: closing that one, or the whole app, doesn't stop a post. Main thread only. */
object StoryPosts {
    private val posts = HashMap<String, StoryPost>()
    private val _finished = MutableSharedFlow<StoryPost>(extraBufferCapacity = 8)

    /** Every post that got through or gave up. */
    val finished: SharedFlow<StoryPost> = _finished

    fun of(draftId: String): StoryPost = posts.getOrPut(draftId) { StoryPost(draftId) }

    fun isPosting(draftId: String): Boolean = posts[draftId]?.posting == true

    /** The editor closed; a post that is still running stays. */
    fun forget(draftId: String) {
        if (!isPosting(draftId)) posts.remove(draftId)
    }

    fun start(
        context: Context,
        repo: ApolloRepository,
        store: StoryDraftStore,
        audience: StoryAudiencePreference,
        tools: VideoTools,
        draft: StoryDraft,
        onNotice: (String) -> Unit,
    ) {
        val app = context.applicationContext
        val post = of(draft.id)
        if (post.posting || post.posted) return
        post.posting = true
        post.error = null
        store.setUnsent(draft.id, true)
        repo.launchSending {
            repo.sending.during(SendingItem("Posting your story", large = true)) {
                var tries = 0
                var result: Result<StoryPoster.Posted>
                do {
                    val attempt = post.attempt ?: StoryPoster.firstAttempt(repo, draft)
                    result = StoryPoster.postOrRecover(repo, draft, post.attempt) { value ->
                        val content = value.copy(isPublic = false, collaborators = emptyList())
                        post.baked?.takeIf { it.first == content }?.second
                            ?: StoryBakery.bake(app, tools, value).also { post.baked = content to it }
                    }
                    if (result.isFailure) post.attempt = attempt
                } while (result.isFailure && repo.sending.waitToTryAgain(result.exceptionOrNull(), tries++))
                result.fold(
                    onSuccess = { story ->
                        store.setUnsent(draft.id, false)
                        audience.lastPublic = draft.isPublic
                        post.posted = true
                        post.baked = null
                        post.posting = false
                        _finished.tryEmit(post)
                        if (story.olderVersion) onNotice("Your story was already posted before your last changes.")
                        launch {
                            // The editor still shows it for a moment.
                            delay(POSTED_MOMENT_MS)
                            store.delete(draft)
                        }
                        StoryPoster.inviteCollaborators(repo, story.id, draft)?.let(onNotice)
                    },
                    onFailure = { error ->
                        post.error = error.userMessage()
                        post.posting = false
                        _finished.tryEmit(post)
                        repo.sending.notSent(NotSent.Story(draft.id))
                    },
                )
            }
        }
    }
}
