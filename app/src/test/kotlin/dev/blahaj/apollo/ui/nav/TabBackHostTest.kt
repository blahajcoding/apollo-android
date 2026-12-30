package dev.blahaj.apollo.ui.nav

import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.theme.ApolloTheme
import org.junit.Assert.assertEquals
import org.junit.Test

class TabBackHostTest : ScreenshotTest() {
    private val dispatcher get() = compose.activity.onBackPressedDispatcher

    private fun swipe(progress: Float) =
        BackEventCompat(progress * 300f, 900f, progress, BackEventCompat.EDGE_LEFT)

    @Test
    fun pushAndPopTabHistoryDeduplicatesAndKeepsChatsAsRoot() {
        var h = listOf(Tab.Chats)
        h = pushTabHistory(h, Tab.Events)
        assertEquals(listOf(Tab.Chats, Tab.Events), h)
        h = pushTabHistory(h, Tab.Search)
        assertEquals(listOf(Tab.Chats, Tab.Events, Tab.Search), h)
        h = pushTabHistory(h, Tab.Events)
        assertEquals(listOf(Tab.Chats, Tab.Search, Tab.Events), h)
        h = popTabHistory(h)
        assertEquals(listOf(Tab.Chats, Tab.Search), h)
        h = pushTabHistory(h, Tab.Chats)
        assertEquals(listOf(Tab.Chats), h)
        assertEquals(listOf(Tab.Chats), popTabHistory(h))
    }

    @Test
    fun predictiveBackRevealsPreviousTabAndCommitsOrCancels() {
        var history by mutableStateOf(listOf(Tab.Chats, Tab.Events))
        var composed by mutableStateOf(emptySet<Tab>())

        compose.setContent {
            ApolloTheme {
                TabBackHost(
                    history = history,
                    enabled = true,
                    onPopTab = { history = popTabHistory(history) },
                ) { tab ->
                    DisposableEffect(tab) {
                        composed = composed + tab
                        onDispose { composed = composed - tab }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (tab == Tab.Chats) MaterialTheme.colorScheme.surface
                                else MaterialTheme.colorScheme.secondaryContainer,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Tab: ${tab.name}")
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(setOf(Tab.Events), composed)

        // Start predictive back swipe -> both tabs are composed!
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(swipe(0f))
            dispatcher.dispatchOnBackProgressed(swipe(0.55f))
        }
        compose.waitForIdle()
        assertEquals(setOf(Tab.Chats, Tab.Events), composed)

        // Cancel -> returns to Events only
        compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        assertEquals(listOf(Tab.Chats, Tab.Events), history)
        assertEquals(setOf(Tab.Events), composed)

        // Start again and commit -> pops back to Chats!
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(swipe(0f))
            dispatcher.dispatchOnBackProgressed(swipe(0.6f))
            dispatcher.onBackPressed()
        }
        compose.waitForIdle()
        assertEquals(listOf(Tab.Chats), history)
        assertEquals(setOf(Tab.Chats), composed)
    }
    @Test
    fun predictiveBackPreservesActiveTabStateOnCancel() {
        var history by mutableStateOf(listOf(Tab.Chats, Tab.Events))
        var eventsInitCount = 0

        compose.setContent {
            ApolloTheme {
                TabBackHost(
                    history = history,
                    enabled = true,
                    onPopTab = { history = popTabHistory(history) },
                ) { tab ->
                    if (tab == Tab.Events) {
                        remember {
                            eventsInitCount += 1
                            eventsInitCount
                        }
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Tab: ${tab.name}")
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(1, eventsInitCount)

        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(swipe(0f))
            dispatcher.dispatchOnBackProgressed(swipe(0.45f))
            dispatcher.dispatchOnBackCancelled()
        }
        compose.waitForIdle()
        assertEquals(1, eventsInitCount)
    }
}
