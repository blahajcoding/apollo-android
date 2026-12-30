package dev.blahaj.apollo.ui.foundation

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.AppGraph
import dev.blahaj.apollo.data.MemorySecretStore
import dev.blahaj.apollo.data.ReversingCipher
import dev.blahaj.apollo.data.SessionStore
import dev.blahaj.apollo.ui.auth.OnboardingContent
import dev.blahaj.apollo.ui.auth.OnboardingUiState
import dev.blahaj.apollo.ui.nav.AppRoot
import dev.blahaj.apollo.ui.auth.OnboardingScreen
import dev.blahaj.apollo.ui.auth.OnboardingSubmitResult
import dev.blahaj.apollo.ui.auth.submitOnboarding
import dev.blahaj.apollo.ui.profile.ImageProcessing
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTest : ScreenshotTest() {
    @Test
    fun processAvatarHandlesLargeNonSquarePhoto(): Unit = runBlocking {
        val context = compose.activity
        val source = Bitmap.createBitmap(1400, 900, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(200, 90, 60))
        }
        val file = File(context.cacheDir, "onboarding_large_test.jpg")
        file.outputStream().use { source.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val jpeg = ImageProcessing.processAvatar(context, Uri.fromFile(file))
        assertNotNull(jpeg)
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg!!.size)
        assertEquals(512, decoded.width)
        assertEquals(512, decoded.height)
        file.delete()
    }

    @Test
    fun submitRefreshesAndSkipsPutWhenProfileAlreadyExists(): Unit = runBlocking {
        val repo = FakeApolloRepository(initialMe = null, initialState = null)
        repo.onRefresh = { repo.me.value = FakeData.me }
        val result = submitOnboarding(repo, "Avery", "averyq", "1999-04-12", avatarPath = null)
        assertTrue(result is OnboardingSubmitResult.AlreadyHasProfile)
        assertEquals(1, repo.refreshCalls)
        assertEquals(0, repo.setProfileCalls)
    }

    @Test
    fun submitReadsAvatarFileAndSendsIt(): Unit = runBlocking {
        val repo = FakeApolloRepository(initialMe = null, initialState = null)
        val file = File(compose.activity.cacheDir, "onboarding_upload_test.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        var sent: ByteArray? = null
        repo.onSetProfile = { name, username, birthday, avatar ->
            sent = avatar
            assertEquals("Avery", name)
            assertEquals("averyq", username)
            assertEquals("1999-04-12", birthday)
            Result.success(UserProfile(id = "u-test", name = name ?: "", username = username ?: ""))
        }
        val result = submitOnboarding(repo, "Avery", "averyq", "1999-04-12", avatarPath = file.absolutePath)
        assertTrue(result is OnboardingSubmitResult.Done)
        assertNull((result as OnboardingSubmitResult.Done).error)
        assertEquals(1, repo.refreshCalls)
        assertEquals(1, repo.setProfileCalls)
        assertTrue(sent?.contentEquals(byteArrayOf(1, 2, 3, 4)) == true)
        file.delete()
    }

    @Test
    fun submitRejectsMissingAvatarFile(): Unit = runBlocking {
        val repo = FakeApolloRepository(initialMe = null, initialState = null)
        val missing = File(compose.activity.cacheDir, "does_not_exist_avatar.jpg")
        val result = submitOnboarding(repo, "Avery", "averyq", "1999-04-12", avatarPath = missing.absolutePath)
        assertTrue(result is OnboardingSubmitResult.AvatarUnreadable)
        assertEquals(0, repo.setProfileCalls)
    }

    private fun submitRefusedWith(error: Throwable, onRefresh: (FakeApolloRepository) -> Unit = {}): OnboardingSubmitResult = runBlocking {
        val repo = FakeApolloRepository(initialMe = null, initialState = null)
        repo.onSetProfile = { _, _, _, _ ->
            repo.onRefresh = { onRefresh(repo) }
            Result.failure(error)
        }
        submitOnboarding(repo, "Avery", "averyq", "1999-04-12", avatarPath = null)
    }

    private fun refusal(message: String) = ApolloApiException(400, "/me", message, null)

    @Test
    fun refusalsLandOnTheFieldTheyAreAbout() {
        assertEquals(OnboardingSubmitResult.Done(birthdayError = "Check your age."), submitRefusedWith(refusal("Check your age.")))
        assertEquals(OnboardingSubmitResult.Done(usernameError = "Username taken."), submitRefusedWith(refusal("Username taken.")))
        assertEquals(OnboardingSubmitResult.Done(error = "Slow down."), submitRefusedWith(refusal("Slow down.")))
    }

    @Test
    fun aLostReplyStillCountsWhenTheProfileWasMade() {
        val result = submitRefusedWith(java.io.IOException("timeout")) { it.me.value = FakeData.me }
        assertEquals(OnboardingSubmitResult.AlreadyHasProfile, result)
    }

    /** The whole way in: Apollo refuses /state until the profile exists, which used to end on an error page. */
    @Test
    fun aNewAccountSetsUpItsProfileAndGetsIn() {
        val made = AtomicBoolean(false)
        val sent = AtomicReference("")
        val profile = """{"id":"u-new","name":"Avery","username":"averyq"}"""
        val server = Interceptor { chain ->
            val request = chain.request()
            val (code, body) = when {
                request.url.encodedPath == "/me" && request.method == "PUT" -> {
                    sent.set(Buffer().also { request.body!!.writeTo(it) }.readUtf8())
                    made.set(true)
                    200 to """{"profile":$profile}"""
                }
                request.url.encodedPath == "/me" -> 200 to """{"profile":${if (made.get()) profile else "null"}}"""
                !made.get() -> 403 to """{"error":"Complete your profile."}"""
                request.url.encodedPath == "/state" -> 200 to "{}"
                else -> 404 to "{}"
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("x")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }
        val session = SessionStore(MemorySecretStore(), ReversingCipher())
        session.saveToken("token-new")
        val graph = AppGraph(compose.activity, session, server)
        compose.setContent { AppRoot(graph) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Set up your profile").fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithText("Your name").performTextInput("Avery")
        compose.onNodeWithText("username").performTextInput("@averyq")
        compose.onNodeWithContentDescription("Pick birthday").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("04121999")
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("12 April 1999").assertExists()
        compose.onNodeWithText("Create profile").performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Set up your profile").fetchSemanticsNodes().isEmpty() }
        assertEquals("""{"name":"Avery","username":"averyq","birthday":"1999-04-12"}""", sent.get())
        graph.signOut()
    }

    @Test
    fun newAccountPage() {
        shot("onboarding-empty") {
            ApolloTheme(accent = ApolloAccent.HotPink, dark = true) { OnboardingContent(OnboardingUiState(usernameError = "Username taken.", username = "avery")) }
        }
    }
}
