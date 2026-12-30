package dev.blahaj.apollo.ui.foundation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.components.OfflineBanner
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BannerTest : ScreenshotTest() {
    private fun show(sync: SyncStatus, onRetry: () -> Unit = {}) {
        compose.setContent {
            ApolloTheme(accent = ApolloAccent.Mono, dark = true) {
                OfflineBanner(sync = sync, onRetry = onRetry)
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun offlineBannerKeepsCuratedWording() {
        show(SyncStatus.Offline("Showing chats from 14:02."))
        compose.onNodeWithText("You're offline. Showing chats from 14:02.").assertIsDisplayed()
        compose.onNodeWithText("Retry").assertIsDisplayed()
    }

    @Test
    fun offlineBannerNeverShowsRawExceptionText() {
        show(SyncStatus.Offline("Unable to resolve host \"friends-mobile-api\": No address associated with hostname"))
        compose.onNodeWithText("You're offline.").assertIsDisplayed()
        compose.onNodeWithText("Unable to resolve host", substring = true).assertDoesNotExist()
    }

    @Test
    fun errorBannerShowsRefreshMessageAndRetry() {
        var retried = false
        show(SyncStatus.Error("Unable to resolve host \"friends-mobile-api\"")) { retried = true }
        compose.onNodeWithText("Couldn't refresh. Showing older chats.").assertIsDisplayed()
        compose.onNodeWithText("Unable to resolve host", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Retry").performClick()
        assertTrue(retried)
    }

    @Test
    fun sessionExpiredErrorIsNotABanner() {
        show(SyncStatus.Error("Session expired"))
        compose.onNodeWithText("Couldn't refresh. Showing older chats.").assertDoesNotExist()
        compose.onNodeWithText("Session expired").assertDoesNotExist()
        compose.onNodeWithText("Retry").assertDoesNotExist()
    }

    @Test
    fun bannerTextSanitizesRawMessages() {
        assertEquals("You're offline.", dev.blahaj.apollo.ui.components.offlineBannerText("Unable to resolve host"))
        assertEquals(
            "You're offline. Showing chats from 14:02.",
            dev.blahaj.apollo.ui.components.offlineBannerText("Showing chats from 14:02."),
        )
    }
}
