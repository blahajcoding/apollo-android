package dev.blahaj.apollo.ui.foundation

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.auth.OnboardingScreen
import dev.blahaj.apollo.ui.auth.OnboardingSubmitResult
import dev.blahaj.apollo.ui.auth.submitOnboarding
import dev.blahaj.apollo.ui.profile.ImageProcessing
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import java.io.File
import kotlinx.coroutines.runBlocking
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

}
