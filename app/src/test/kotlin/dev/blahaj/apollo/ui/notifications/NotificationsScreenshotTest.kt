package dev.blahaj.apollo.ui.notifications

import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Test

class NotificationsScreenshotTest : ScreenshotTest() {
    @Test
    fun notifications() = shot("notifications") {
        val repo = demoRepo()
        val state = repo.state.value!!
        UiEnv(repo = repo) {
            NotificationsContent(
                incoming = state.incoming,
                items = state.notifications,
                openedIds = emptySet(),
                loading = false,
                error = null,
                more = false,
                loadingMore = false,
                sync = SyncStatus.Idle,
                now = FIXED_NOW,
                isDemo = true,
            )
        }
    }
}
