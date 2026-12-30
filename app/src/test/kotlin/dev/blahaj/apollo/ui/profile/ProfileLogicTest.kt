package dev.blahaj.apollo.ui.profile

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.events.NewEventForm
import dev.blahaj.apollo.ui.events.NewEventFormSaver
import dev.blahaj.apollo.ui.settings.w5Repo
import dev.blahaj.apollo.ui.theme.Space
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileLogicTest {
    @Test
    fun usernameRegex() {
        listOf("abc", "a_b", "a.b", "abc.def", "a1_b2.c3", "A_1.2_3", "ab_cd_").forEach { value ->
            assertTrue("expected valid: $value", isValidUsername(value))
            assertNull(usernameError(value))
        }
        listOf(
            "ab", // too short
            "a".repeat(25),
            "a..b",
            ".abc",
            "abc.",
            "a b",
            "a@b",
            "a-b",
            "a.b.",
            "",
        ).forEach { value ->
            assertFalse("expected invalid: $value", isValidUsername(value))
            assertEquals(USERNAME_HELPER, usernameError(value))
        }
    }

    @Test
    fun birthdayErrorParsesIsoDates() {
        val today = LocalDate.of(2026, 12, 29)
        assertNull(birthdayError("2002-12-04", today))
        assertNotNull(birthdayError(null, today))
        assertNotNull(birthdayError("not-a-date", today))
        assertNotNull(birthdayError("2030-01-01", today))
    }

    @Test
    fun profileBottomPaddingAddsNavInsetOnce() {
        assertEquals(Space.toolbarClearance + 24.dp, profileBottomPadding(isTab = true, navigationBarInset = 24.dp))
        assertEquals(32.dp + 24.dp, profileBottomPadding(isTab = false, navigationBarInset = 24.dp))
    }

    private class RecordingRepo(
        private val base: ApolloRepository,
        private val order: MutableList<String>,
        private val failProfile: Boolean = false,
        private val failBio: Boolean = false,
    ) : ApolloRepository by base {
        override suspend fun setProfile(
            name: String?,
            username: String?,
            birthday: String?,
            avatarJpeg: ByteArray?,
        ): Result<UserProfile> {
            order += "setProfile"
            if (failProfile) return Result.failure(IllegalStateException("Check your age."))
            return base.setProfile(name, username, birthday, avatarJpeg)
        }

        override suspend fun setBio(bio: String): Result<List<UserMention>> {
            order += "setBio"
            if (failBio) return Result.failure(IllegalStateException("Bio is too long."))
            return base.setBio(bio)
        }
    }

    private val snapshot = EditProfileSnapshot(
        name = "Avery Quinn",
        username = "averyq",
        birthday = "1999-04-12",
        bio = "Weekend wanderer.",
    )

    @Test
    fun saveOrderAndPartialFailure() = runTest {
        val base = w5Repo()
        val order = mutableListOf<String>()
        val form = EditProfileForm(
            name = "Avery Q",
            username = "averyq",
            birthday = "1999-04-12",
            bio = "New bio here.",
        )

        val bioFail = saveProfileChanges(RecordingRepo(base, order, failBio = true), snapshot, form)
        assertEquals(listOf("setProfile", "setBio"), order)
        assertTrue(bioFail is SaveOutcome.Partial)
        bioFail as SaveOutcome.Partial
        assertTrue(bioFail.profileSaved)
        assertTrue(bioFail.message.contains("bio didn't update"))
        assertTrue(bioFail.message.contains("Bio is too long."))
        assertEquals("Avery Q", base.me.value!!.name)

        val order2 = mutableListOf<String>()
        val base2 = w5Repo()
        val profileFail = saveProfileChanges(RecordingRepo(base2, order2, failProfile = true), snapshot, form)
        assertEquals(listOf("setProfile", "setBio"), order2)
        assertTrue(profileFail is SaveOutcome.Partial)
        profileFail as SaveOutcome.Partial
        assertFalse(profileFail.profileSaved)
        assertTrue(profileFail.message.contains("profile didn't update"))
        assertTrue(profileFail.message.contains("Check your age."))
        assertEquals("New bio here.", base2.getProfile("user-me").getOrThrow().bio)

        val order3 = mutableListOf<String>()
        val bothFail = saveProfileChanges(
            RecordingRepo(w5Repo(), order3, failProfile = true, failBio = true),
            snapshot,
            form,
        )
        assertTrue(bothFail is SaveOutcome.Failed)
        assertTrue((bothFail as SaveOutcome.Failed).message.contains("Couldn't save"))
    }

    @Test
    fun saveSendsOnlyChangedPartsInOrder() = runTest {
        val order = mutableListOf<String>()
        val unchanged = saveProfileChanges(RecordingRepo(w5Repo(), order), snapshot, EditProfileForm(
            name = snapshot.name,
            username = snapshot.username,
            birthday = snapshot.birthday,
            bio = snapshot.bio,
        ))
        assertEquals(SaveOutcome.Success, unchanged)
        assertTrue(order.isEmpty())

        val profileOnly = saveProfileChanges(RecordingRepo(w5Repo(), order), snapshot, EditProfileForm(
            name = "Avery Q",
            username = snapshot.username,
            birthday = snapshot.birthday,
            bio = snapshot.bio,
        ))
        assertEquals(SaveOutcome.Success, profileOnly)
        assertEquals(listOf("setProfile"), order)

        val otherOrder = mutableListOf<String>()
        val bioOnly = saveProfileChanges(RecordingRepo(w5Repo(), otherOrder), snapshot, EditProfileForm(
            name = snapshot.name,
            username = snapshot.username,
            birthday = snapshot.birthday,
            bio = "New bio here.",
        ))
        assertEquals(SaveOutcome.Success, bioOnly)
        assertEquals(listOf("setBio"), otherOrder)
    }

    @Test
    fun imageSamplingBoundsForLargePhotos() {
        assertEquals(8, ImageProcessing.sampleSizeFor(8000, 6000, 512))
        assertEquals(4, ImageProcessing.sampleSizeFor(8000, 6000, 1600))
        assertEquals(1, ImageProcessing.sampleSizeFor(640, 480, 512))
        assertEquals(3000, ImageProcessing.centerSquareEdge(4000, 3000))
        assertEquals(1600 to 1200, ImageProcessing.fitLongEdge(4000, 3000, 1600))
        assertEquals(800 to 600, ImageProcessing.fitLongEdge(800, 600, 1600))
    }

    @Test
    fun missingAvatarFileFailsWithoutCallingServer() = runTest {
        val order = mutableListOf<String>()
        val file = File.createTempFile("w5-missing-avatar", ".jpg")
        file.delete()
        val form = EditProfileForm(
            name = snapshot.name,
            username = snapshot.username,
            birthday = snapshot.birthday,
            bio = snapshot.bio,
            avatarPath = file.absolutePath,
        )
        val outcome = saveProfileChanges(RecordingRepo(w5Repo(), order), snapshot, form)
        assertTrue(outcome is SaveOutcome.Failed)
        assertTrue((outcome as SaveOutcome.Failed).message.startsWith("Your new photo is no longer available"))
        assertTrue(order.isEmpty())
    }

    @Test
    fun avatarFileIsSentWithProfileOnly() = runTest {
        val file = File.createTempFile("w5-avatar", ".jpg")
        try {
            file.writeBytes(byteArrayOf(1, 2, 3, 4))
            val order = mutableListOf<String>()
            val form = EditProfileForm(
                name = snapshot.name,
                username = snapshot.username,
                birthday = snapshot.birthday,
                bio = snapshot.bio,
                avatarPath = file.absolutePath,
            )
            val outcome = saveProfileChanges(RecordingRepo(w5Repo(), order), snapshot, form)
            assertEquals(SaveOutcome.Success, outcome)
            assertEquals(listOf("setProfile"), order)
        } finally {
            file.delete()
        }
    }

    @Test
    fun photoCacheTreatsDeletedFileAsRemoved() = runTest {
        val file = File.createTempFile("w5-photo", ".jpg")
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertNotNull(PhotoCache.usable(file.absolutePath))
        assertNotNull(PhotoCache.readBytes(file))
        file.delete()
        assertNull(PhotoCache.usable(file.absolutePath))
        assertNull(PhotoCache.readBytes(file))
        assertTrue(PhotoCache.COVER_LOST.isNotBlank())
        assertTrue(PhotoCache.AVATAR_LOST.isNotBlank())
    }

    @Test
    fun savedStateStoresPhotoPathsNotImageBytes() {
        val scope = SaverScope { true }
        val coverPath = "/data/user/0/dev.blahaj.apollo/cache/event_covers/cover-client.jpg"
        val coverForm = NewEventForm(
            title = "Picnic",
            location = "Park",
            dateEpochDay = 20_000L,
            hour = 19,
            photoPath = coverPath,
        )
        val savedCover = with(NewEventFormSaver) { scope.save(coverForm) } as List<*>
        assertEquals(coverPath, savedCover[7])
        assertTrue(savedCover.filterIsInstance<String>().all { it.length < 200 })
        val restoredCover = with(NewEventFormSaver) { restore(savedCover as Any) }
        assertEquals(coverPath, restoredCover?.photoPath)

        val avatarPath = "/data/user/0/dev.blahaj.apollo/cache/avatars/avatar-1.jpg"
        val editForm = EditProfileForm(
            name = "Avery Quinn",
            username = "averyq",
            birthday = "1999-04-12",
            bio = "Bio",
            avatarPath = avatarPath,
        )
        val savedEdit = with(EditProfileFormSaver) { scope.save(editForm) } as List<*>
        assertEquals(avatarPath, savedEdit[4])
        assertTrue(savedEdit.filterIsInstance<String>().all { it.length < 200 })
        val restoredEdit = with(EditProfileFormSaver) { restore(savedEdit as Any) }
        assertEquals(avatarPath, restoredEdit?.avatarPath)
    }
}
