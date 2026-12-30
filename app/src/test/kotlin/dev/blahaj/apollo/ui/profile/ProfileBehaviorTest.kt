package dev.blahaj.apollo.ui.profile

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.ProfileDetailResponse
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryPoll
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.AppSnackbar
import dev.blahaj.apollo.ui.components.StoryThumb
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.settings.W5Navigator
import dev.blahaj.apollo.ui.settings.W5Providers
import dev.blahaj.apollo.ui.settings.W5_NOW
import dev.blahaj.apollo.ui.settings.rememberW5Snackbar
import dev.blahaj.apollo.ui.settings.w5Repo
import dev.blahaj.apollo.ui.stories.StoryViewerSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileBehaviorTest : ScreenshotTest() {
    private class LoadThenProfileRepo(private val base: ApolloRepository) : ApolloRepository by base {
        var getProfileCalls = 0
        val order = mutableListOf<String>()
        var bioSent: String? = null

        override suspend fun getProfile(userId: String): Result<ProfileDetailResponse> {
            getProfileCalls++
            return if (getProfileCalls == 1) {
                Result.failure(IllegalStateException("Offline"))
            } else {
                base.getProfile(userId)
            }
        }

        override suspend fun setProfile(
            name: String?,
            username: String?,
            birthday: String?,
            avatarJpeg: ByteArray?,
        ): Result<UserProfile> {
            order += "setProfile"
            return base.setProfile(name, username, birthday, avatarJpeg)
        }

        override suspend fun setBio(bio: String): Result<List<UserMention>> {
            order += "setBio"
            bioSent = bio
            return base.setBio(bio)
        }
    }

    @Test
    fun editProfileLoadsRealBioBeforeFormAndNameOnlySaveSkipsBio() {
        val base = w5Repo()
        val repo = LoadThenProfileRepo(base)
        val nav = W5Navigator()
        compose.setContent {
            W5Providers(repo, navigator = nav) { EditProfileScreen() }
        }
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Couldn't load your profile").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(compose.onAllNodesWithText("Display name").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Save").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Try again").performClick()
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Display name").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasSetTextAction() and hasText("Avery Quinn")).performTextReplacement("Avery Q")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5000) { repo.order.isNotEmpty() }
        compose.waitForIdle()
        assertEquals(listOf("setProfile"), repo.order)
        assertNull(repo.bioSent)
        assertEquals("Avery Q", base.me.value!!.name)
        assertEquals(
            "Weekend wanderer. Coffee first, plans later.",
            runBlocking { base.getProfile("user-me").getOrThrow().bio },
        )
    }

    @Test
    fun editProfileSystemBackAsksBeforeDiscard() {
        val snapshot = EditProfileSnapshot(
            name = "Avery Quinn",
            username = "averyq",
            birthday = "1999-04-12",
            bio = "Weekend wanderer. Coffee first, plans later.",
        )
        val form = EditProfileForm(
            name = "Avery Q",
            username = snapshot.username,
            birthday = snapshot.birthday,
            bio = snapshot.bio,
        )
        compose.setContent {
            W5Providers(w5Repo()) {
                EditProfileContent(
                    state = EditProfileUiState(
                        snapshot = snapshot,
                        userId = "user-me",
                        name = snapshot.name,
                        revision = "1",
                    ),
                    form = form,
                    onFormChange = {},
                )
            }
        }
        compose.waitForIdle()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Discard changes?").assertExists()
    }

    private class FailAcceptRepo(base: ApolloRepository) : ApolloRepository by base {
        var count = 0

        override suspend fun acceptFriend(userId: String): Result<Unit> {
            count++
            return Result.failure(IllegalStateException("Accept fail $count"))
        }
    }

    @Test
    fun profileAcceptRetryShowsSecondFailure() {
        val repo = FailAcceptRepo(w5Repo())
        val holder = arrayOfNulls<SnackbarHostState>(1)
        compose.setContent {
            val snack = rememberW5Snackbar()
            holder[0] = snack.hostState
            W5Providers(repo, snackbar = snack.snackbar) { ProfileScreen("user-zara") }
        }
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Accept").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Accept").performClick()
        compose.waitUntil(5000) { holder[0]?.currentSnackbarData?.visuals?.message == "Accept fail 1" }
        compose.runOnIdle { holder[0]?.currentSnackbarData?.performAction() }
        compose.waitUntil(5000) { holder[0]?.currentSnackbarData?.visuals?.message == "Accept fail 2" }
        assertTrue(repo.count >= 2)
    }

    @Test
    fun profileShareButtonSits16dpFromEdge() {
        val repo = w5Repo()
        compose.setContent {
            W5Providers(repo) {
                ProfileContent(
                    state = ProfileUiState(
                        userId = "user-me",
                        me = repo.me.value,
                        detail = runBlocking { repo.getProfile("user-me").getOrThrow() },
                        appState = repo.state.value,
                        hasAvatar = false,
                        isDemo = true,
                    ),
                )
            }
        }
        compose.waitForIdle()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val share = compose.onNodeWithContentDescription("Share profile").fetchSemanticsNode().boundsInRoot
        val density = compose.activity.resources.displayMetrics.density
        val margin = (root.right - share.right) / density
        assertEquals(16f, margin, 1f)
    }

    private class ExpiredPinRepo(
        private val base: ApolloRepository,
        private val expired: Story,
    ) : ApolloRepository by base {
        override suspend fun getProfile(userId: String): Result<ProfileDetailResponse> =
            base.getProfile(userId).map { detail ->
                detail.copy(stories = emptyList(), pins = listOf(expired))
            }
    }

    @Test
    fun profileStorySourceCarriesExpiredPinnedStories() {
        val expired = Story(
            id = "expired-pin",
            author = "user-me",
            text = "Old pin",
            created = ApolloTime(W5_NOW - 999_999),
            public = true,
        )
        val repo = ExpiredPinRepo(w5Repo(), expired)
        val nav = W5Navigator()
        compose.setContent {
            W5Providers(repo, navigator = nav) { ProfileScreen("user-me") }
        }
        compose.waitUntil(5000) {
            compose.onAllNodesWithContentDescription("Old pin").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Old pin").performScrollTo().performClick()
        compose.waitForIdle()
        val route = nav.routes.last() as Route.StoryViewer
        assertEquals("profile-pins-user-me", route.source)
        assertEquals("expired-pin", route.storyId)
        val passed = StoryViewerSource.get("profile-pins-user-me")
        assertNotNull(passed)
        assertTrue(passed!!.any { it.id == "expired-pin" })
    }

    @Test
    fun storyTileKeepsCaptionAndPollApart() {
        val caption = "32 blocks of render distance, one lighthouse, no excuses"
        val question = "which block got the best 8x8 inventory ever made"
        compose.setContent {
            W5Providers(w5Repo()) {
                StoryThumb(Story("s", "u-1", text = caption, poll = StoryPoll(question, listOf("A", "B")))) {}
            }
        }
        compose.waitForIdle()
        val captionBottom = compose.onNodeWithText(caption, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.bottom
        val questionTop = compose.onNodeWithText(question, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        assertTrue("caption ends at $captionBottom, question starts at $questionTop", captionBottom <= questionTop)
    }
}
