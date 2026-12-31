package dev.blahaj.apollo.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupAvatarTest : ScreenshotTest() {
    private val people = listOf("Ann", "Ben", "Cam", "Dee", "Eve").map { UserProfile(it, it, it.lowercase()) }

    @Test
    fun fourPeopleAllShow() {
        compose.setContent { UiEnv(repo = demoRepo()) { GroupAvatar(people.take(4), 128.dp) } }
        for (name in listOf("Ann", "Ben", "Cam", "Dee")) compose.onNodeWithContentDescription(name).assertExists()
        assertTrue(compose.onAllNodes(hasText("+", substring = true)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun aLargerGroupCountsTheRest() {
        // The server leaves me out of the members, and one profile is unknown.
        val room = Room("r", people.take(4).map { PersonRef(it.id, it) } + PersonRef("unknown"))
        compose.setContent { UiEnv(repo = demoRepo()) { RoomAvatar(room, people[4], emptyList(), 128.dp) } }
        compose.onNodeWithContentDescription("Eve").assertExists()
        compose.onNodeWithContentDescription("Cam").assertDoesNotExist()
        compose.onNodeWithText("+3").assertExists()
    }

    @Test
    fun aPhotoHasNoFacesBehindIt() {
        val photo = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        compose.setContent { UiEnv(repo = demoRepo()) { GroupAvatar(people, 128.dp, photo = photo) } }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Ann").assertDoesNotExist()
        compose.onNodeWithText("+2").assertDoesNotExist()
    }

    @Test
    fun allSizes() = shot("group_avatars") {
        val photo = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3355AA.toInt()) }
        UiEnv(repo = demoRepo()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (size in listOf(40.dp, 56.dp, 96.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (count in 2..4) GroupAvatar(people.take(count), size)
                        if (size < 90.dp) GroupAvatar(people, size)
                        if (size < 90.dp) GroupAvatar(people, size, photo = photo)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GroupAvatar(people, 128.dp, total = 27)
                    GroupAvatar(people, 128.dp, photo = photo, total = 27)
                }
            }
        }
    }
}
