package dev.blahaj.apollo.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.StoryFilter
import dev.blahaj.apollo.data.StorySort
import dev.blahaj.apollo.data.SyncStatus
import org.junit.Test

class HomeScreenshotTest : ScreenshotTest() {
    @Test
    fun home() = shot("home") {
        val repo = demoRepo()
        UiEnv(repo = repo) { HomeScreenFrame(repo = repo) }
    }

    @Test
    fun homeFilterMenu() = shot("home_filter_menu") {
        val repo = demoRepo()
        UiEnv(repo = repo) {
            Box(modifier = Modifier.fillMaxSize()) {
                HomeScreenFrame(repo = repo)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 132.dp, end = 12.dp),
                ) {
                    HomeFilterMenuPanel(
                        filter = StoryFilter.All,
                        sort = StorySort.Recent,
                        onFilterSelect = {},
                        onSortSelect = {},
                        onLeaveNote = {},
                    )
                }
            }
        }
    }

    @Test
    fun homeEmpty() = shot("home_empty") {
        val repo = demoRepo()
        UiEnv(repo = repo) { HomeScreenFrame(repo = repo, empty = true) }
    }

    @Test
    fun homeOffline() = shot("home_offline") {
        val repo = demoRepo()
        UiEnv(repo = repo) {
            HomeScreenFrame(
                repo = repo,
                sync = SyncStatus.Offline("Showing chats from 14:02."),
            )
        }
    }

    @Test
    fun homeFontScale13() = shot("home_font13") {
        val repo = demoRepo()
        UiEnv(repo = repo, fontScale = 1.3f) { HomeScreenFrame(repo = repo) }
    }

    @Test
    fun homeLight() = shot("home_light") {
        val repo = demoRepo()
        UiEnv(repo = repo, dark = false) { HomeScreenFrame(repo = repo) }
    }
}
