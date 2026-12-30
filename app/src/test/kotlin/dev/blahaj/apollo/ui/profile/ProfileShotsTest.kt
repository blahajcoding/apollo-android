package dev.blahaj.apollo.ui.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.view.WindowCompat
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.settings.W5Providers
import dev.blahaj.apollo.ui.settings.w5Repo
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProfileShotsTest : ScreenshotTest() {
    private fun detail(repo: DemoApolloRepository, id: String) =
        runBlocking { repo.getProfile(id).getOrThrow() }

    @Test
    fun profileSelf() = shot("profile_self") {
        val repo = w5Repo()
        W5Providers(repo) {
            ProfileContent(
                state = ProfileUiState(
                    userId = "user-me",
                    me = repo.me.value,
                    detail = detail(repo, "user-me"),
                    appState = repo.state.value,
                    hasAvatar = true,
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun profileOther() = shot("profile_other") {
        val repo = w5Repo()
        W5Providers(repo) {
            ProfileContent(
                state = ProfileUiState(
                    userId = "user-mina",
                    me = repo.me.value,
                    detail = detail(repo, "user-mina"),
                    appState = repo.state.value,
                    hasAvatar = true,
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun statusIconsFollowTheThemeOnceTheTitleBarCoversThePhoto() {
        val base = w5Repo()
        val white = Bitmap.createBitmap(600, 630, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val repo = object : ApolloRepository by base {
            override fun avatarModel(userId: String, revision: String?): Any? = white
        }
        compose.setContent {
            W5Providers(repo, fontScale = 1.5f) {
                ProfileContent(
                    state = ProfileUiState(
                        userId = "user-me",
                        me = repo.me.value,
                        detail = detail(base, "user-me"),
                        appState = repo.state.value,
                        hasAvatar = true,
                        isDemo = true,
                        isTab = true,
                    ),
                )
            }
        }
        val window = compose.activity.window
        fun blackIcons() = WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
        compose.waitUntil(5_000) { blackIcons() }
        compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Edit"))).performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals("dark bar over the white photo", false, blackIcons())
    }

    @Test
    fun profileLightWhitePhoto() = shot("profile_light_white") {
        val base = w5Repo()
        val white = Bitmap.createBitmap(600, 630, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val repo = object : ApolloRepository by base {
            override fun avatarModel(userId: String, revision: String?): Any? = white
        }
        val detail = detail(base, "user-me").let { it.copy(profile = it.profile.copy(verified = true)) }
        W5Providers(repo, dark = false) {
            ProfileContent(
                state = ProfileUiState(
                    userId = "user-me",
                    me = repo.me.value,
                    detail = detail,
                    appState = repo.state.value,
                    hasAvatar = true,
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun profileNoAvatar() = shot("profile_no_avatar") {
        val repo = w5Repo()
        W5Providers(repo) {
            ProfileContent(
                state = ProfileUiState(
                    userId = "user-mina",
                    me = repo.me.value,
                    detail = detail(repo, "user-mina"),
                    appState = repo.state.value,
                    hasAvatar = false,
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun editProfile() = shot("edit_profile") {
        val repo = w5Repo()
        val snapshot = EditProfileSnapshot(
            name = "Avery Quinn",
            username = "averyq",
            birthday = "1999-04-12",
            bio = "Weekend wanderer. Coffee first, plans later.",
        )
        val form = EditProfileForm(
            name = snapshot.name,
            username = snapshot.username,
            birthday = snapshot.birthday,
            bio = snapshot.bio,
        )
        W5Providers(repo) {
            EditProfileContent(
                state = EditProfileUiState(
                    snapshot = snapshot,
                    userId = "user-me",
                    name = snapshot.name,
                    revision = "1",
                    isDemo = true,
                ),
                form = form,
                onFormChange = {},
            )
        }
    }

    @Test
    fun avatarCropCoverScaleAndExifRotation() {
        val source = Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        val out = ByteArrayOutputStream()
        source.compress(Bitmap.CompressFormat.JPEG, 90, out)
        val bytes = out.toByteArray()

        val avatar = ImageProcessing.avatarJpeg(bytes)
        assertNotNull(avatar)
        val decodedAvatar = BitmapFactory.decodeByteArray(avatar!!, 0, avatar.size)
        assertEquals(512, decodedAvatar.width)
        assertEquals(512, decodedAvatar.height)

        val cover = ImageProcessing.coverJpeg(bytes)
        assertNotNull(cover)
        val decodedCover = BitmapFactory.decodeByteArray(cover!!, 0, cover.size)
        assertEquals(1600, decodedCover.width)
        assertEquals(800, decodedCover.height)

        val file = File.createTempFile("w5-exif", ".jpg")
        try {
            file.writeBytes(bytes)
            ExifInterface(file.absolutePath).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            val rotated = ImageProcessing.coverJpeg(file.readBytes())
            assertNotNull(rotated)
            val decodedRotated = BitmapFactory.decodeByteArray(rotated!!, 0, rotated.size)
            assertEquals(800, decodedRotated.width)
            assertEquals(1600, decodedRotated.height)
        } finally {
            file.delete()
        }
    }
}
