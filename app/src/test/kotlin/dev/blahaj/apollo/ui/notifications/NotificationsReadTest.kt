package dev.blahaj.apollo.ui.notifications

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.NotificationItem
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationsReadTest : ScreenshotTest() {
    @Test
    fun openingTheListReadsItButShowsWhatWasNewUntilTheNextVisit() {
        val repo = demoRepo()
        var open by mutableStateOf(true)
        assertTrue(repo.state.value!!.unseenNotifications > 0)
        compose.setContent { UiEnv(repo = repo) { if (open) NotificationsScreen() } }
        compose.waitForIdle()
        assertEquals(0, repo.state.value!!.unseenNotifications)
        compose.onNodeWithText("New").assertIsDisplayed()

        open = false
        compose.waitForIdle()
        open = true
        compose.waitForIdle()
        compose.onNodeWithText("New").assertDoesNotExist()
        compose.onNodeWithText("Earlier").assertExists()
    }

    @Test
    fun onlyUnreadOnesWithARealIdAreMarked() {
        val items = listOf(
            NotificationItem("7", "like"),
            NotificationItem("8", "like", seen = true),
            NotificationItem("local", "like"),
            NotificationItem("0", "like"),
        )
        assertEquals(listOf(7L), unreadNotificationIds(items))
    }
}
