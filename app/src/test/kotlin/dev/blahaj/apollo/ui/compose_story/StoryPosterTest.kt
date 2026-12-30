package dev.blahaj.apollo.ui.compose_story

import dev.blahaj.apollo.client.CreateStoryOptions
import dev.blahaj.apollo.client.CreateStoryResponse
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryPosterTest {
    private class CapturingRepo(private val base: DemoApolloRepository) : ApolloRepository by base {
        val calls = mutableListOf<CreateStoryOptions>()
        var fail = false
        var blankId = false
        var bakeCalls = 0

        override suspend fun createStory(options: CreateStoryOptions): Result<CreateStoryResponse> {
            calls += options
            if (fail) return Result.failure(IllegalStateException("Network down"))
            if (blankId) return Result.success(CreateStoryResponse(id = "   "))
            return base.createStory(options)
        }
    }

    private fun repo(): CapturingRepo =
        CapturingRepo(DemoApolloRepository(CoroutineScope(Dispatchers.Unconfined), clock = { 1_800_000_000L }))

    private fun photoDraft() = StoryDraft(
        id = "draft-1",
        clientId = "client-xyz",
        backgroundImagePath = "photo.jpg",
        layers = listOf(StoryLayer("t1", LAYER_TEXT, text = "Hello")),
        poll = DraftPoll(question = "Coffee?", options = listOf("Yes", "No"), x = 0.4, y = 0.6, rotation = -6.0, aspect = 0.8),
    )

    @Test
    fun postSucceedsOnlyWithServerId() = runTest {
        val repo = repo()
        val draft = photoDraft()
        repo.blankId = true
        val missing = StoryPoster.post(repo, draft) { StoryMedia(byteArrayOf(1, 2, 3)) }
        assertTrue(missing.isFailure)
        assertEquals("Apollo didn't return a story id.", missing.exceptionOrNull()?.message)

        repo.blankId = false
        var bakes = 0
        val success = StoryPoster.post(repo, draft) {
            bakes += 1
            StoryMedia(byteArrayOf(1, 2, 3))
        }
        assertTrue(success.isSuccess)
        assertTrue(success.getOrThrow().isNotBlank())
        assertEquals(1, bakes)
        assertEquals(2, repo.calls.size)
        val options = repo.calls.last()
        assertEquals("client-xyz", options.clientID)
        assertNotNull(options.photo)
        assertEquals("Hello", options.overlayText)
        assertNull(options.text)
        assertEquals("Coffee?", options.poll?.question)
        assertEquals(-6.0, options.poll?.rotation)
    }

    @Test
    fun retryKeepsClientIdAndFailureShowsServerMessage() = runTest {
        val repo = repo()
        val draft = photoDraft()
        repo.fail = true
        val first = StoryPoster.post(repo, draft) { StoryMedia(byteArrayOf(4, 5)) }
        assertTrue(first.isFailure)
        assertEquals("Network down", first.exceptionOrNull()?.message)
        repo.fail = false
        val second = StoryPoster.post(repo, draft) { StoryMedia(byteArrayOf(4, 5)) }
        assertTrue(second.isSuccess)
        assertEquals(2, repo.calls.size)
        assertEquals("client-xyz", repo.calls[0].clientID)
        assertEquals("client-xyz", repo.calls[1].clientID)
        assertEquals(repo.calls[0].clientID, repo.calls[1].clientID)
    }

    @Test
    fun plainTextSendsTextOnlyAndStyledTextBakesOverlay() {
        val plain = StoryDraftFactory.textDraft("d1", "c1", "Hello", font = 0, align = 1, ink = 0)
        val plainOptions = StoryPoster.buildOptions(plain, photoBase64 = null)
        assertNull(plainOptions.photo)
        assertEquals("Hello", plainOptions.text)
        assertNull(plainOptions.overlayText)

        val styled = StoryDraftFactory.textDraft("d2", "c2", "Hello", font = 1, align = 1, ink = 0)
        val styledOptions = StoryPoster.buildOptions(styled, photoBase64 = "JVBERi0=")
        assertEquals("JVBERi0=", styledOptions.photo)
        assertNull(styledOptions.text)
        assertEquals("Hello", styledOptions.overlayText)
        assertFalse(shouldSendTextOnly(styled))
        assertEquals("c2", styledOptions.clientID)
    }

    @Test
    fun unreadablePhotoNeverCallsCreateStory() = runTest {
        val repo = repo()
        val draft = photoDraft()
        val result = StoryPoster.post(repo, draft) {
            throw IllegalStateException(StoryBakery.UNREADABLE_PHOTO)
        }
        assertTrue(result.isFailure)
        assertEquals(StoryBakery.UNREADABLE_PHOTO, result.exceptionOrNull()?.message)
        assertEquals(0, repo.calls.size)
    }

    /** The server saves the story but the reply never arrives. */
    private class LostReplyRepo(private val base: DemoApolloRepository) : ApolloRepository by base {
        var creates = 0
        var lose = true
        override suspend fun createStory(options: CreateStoryOptions): Result<CreateStoryResponse> {
            creates += 1
            val real = base.createStory(options)
            return if (lose) Result.failure(java.io.IOException("timeout")) else real
        }
        fun mine() = state.value!!.stories.filter { it.author == me.value!!.id }
    }

    @Test
    fun aLostReplyIsNotPostedTwiceAndTheNewAudienceApplies() = runTest {
        val repo = LostReplyRepo(DemoApolloRepository(CoroutineScope(Dispatchers.Unconfined), clock = { 1_800_000_000L }))
        val before = repo.mine().map { it.id }
        val public = photoDraft().copy(isPublic = true)
        val attempt = StoryPoster.firstAttempt(repo, public)
        assertTrue(StoryPoster.postOrRecover(repo, public, null) { StoryMedia(byteArrayOf(1)) }.isFailure)

        val posted = StoryPoster.postOrRecover(repo, public.copy(isPublic = false), attempt) { StoryMedia(byteArrayOf(1)) }.getOrThrow()
        assertEquals(1, repo.creates)
        val mine = repo.mine().single { it.id !in before }
        assertEquals(posted.id, mine.id)
        assertFalse("friends only was chosen last", mine.public)
        assertFalse(posted.olderVersion)
    }

    @Test
    fun editsMadeAfterALostReplyAreReported() = runTest {
        val repo = LostReplyRepo(DemoApolloRepository(CoroutineScope(Dispatchers.Unconfined), clock = { 1_800_000_000L }))
        val draft = photoDraft()
        val attempt = StoryPoster.firstAttempt(repo, draft)
        StoryPoster.postOrRecover(repo, draft, null) { StoryMedia(byteArrayOf(1)) }
        val posted = StoryPoster.postOrRecover(repo, draft.copy(poll = null), attempt) { StoryMedia(byteArrayOf(1)) }.getOrThrow()
        assertTrue(posted.olderVersion)
        assertEquals(1, repo.creates)
    }

    @Test
    fun collaboratorsAreInvitedOnceTheStoryIsUp() = runTest {
        val repo = repo()
        val draft = photoDraft().copy(collaborators = listOf("user-mina", "user-theo"))
        val id = StoryPoster.post(repo, draft) { StoryMedia(byteArrayOf(1)) }.getOrThrow()
        assertNull(StoryPoster.inviteCollaborators(repo, id, draft))
        fun sent() = repo.state.value!!.rooms.flatMap { it.messages }.count { it.storyCard?.id == id }
        assertEquals(2, sent())
        // A second try sends nothing twice, and says who can't be asked.
        val message = StoryPoster.inviteCollaborators(repo, id, draft.copy(collaborators = draft.collaborators + "user-nobody"))
        assertEquals("Your story is posted. 1 of the people you chose can't be invited.", message)
        assertEquals(2, sent())
        assertTrue(StoryPoster.inviteCollaborators(repo, "gone", draft)!!.contains("invitations weren't sent"))
    }
}
