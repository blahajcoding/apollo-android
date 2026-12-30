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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.theme.ApolloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    /** Being composed isn't enough: the pulled tab must not cover the one behind it. */
    @Test
    fun swipingShowsThePreviousTabAndLettingGoSwitchesAtOnce() {
        var history by mutableStateOf(listOf(Tab.Chats, Tab.Events))
        compose.setContent {
            ApolloTheme {
                TabBackHost(history = history, enabled = true, onPopTab = { history = popTabHistory(history) }) { tab ->
                    Box(Modifier.fillMaxSize().background(if (tab == Tab.Chats) Color.Red else Color.Blue))
                }
            }
        }
        compose.waitForIdle()
        fun leftEdge(): Color {
            val pixels = compose.onRoot().captureToImage().toPixelMap()
            return pixels[pixels.width / 12, pixels.height / 2]
        }
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(swipe(0f))
            dispatcher.dispatchOnBackProgressed(swipe(0.6f))
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("../.crew/shots/tab_back_swipe.png")
        leftEdge().let { assertTrue("$it", it.red > 0.8f && it.blue < 0.1f) }

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { dispatcher.onBackPressed() }
        assertEquals(listOf(Tab.Chats), history)
        compose.mainClock.advanceTimeBy(250)
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        assertEquals(Color.Red, pixels[pixels.width / 2, pixels.height / 2])
    }

    @Test
    fun aSecondSwipeRightAfterTheFirstIsNotIgnored() {
        var history by mutableStateOf(listOf(Tab.Chats, Tab.Events, Tab.Search))
        compose.setContent {
            ApolloTheme {
                TabBackHost(history = history, enabled = true, onPopTab = { history = popTabHistory(history) }) { tab -> Text(tab.name) }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        repeat(2) {
            compose.runOnUiThread {
                dispatcher.dispatchOnBackStarted(swipe(0f))
                dispatcher.dispatchOnBackProgressed(swipe(0.6f))
                dispatcher.onBackPressed()
            }
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeByFrame()
        }
        assertEquals(listOf(Tab.Chats), history)
        // Still fading: a third one is swallowed instead of closing the app.
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf(Tab.Chats), history)
        assertFalse(compose.activity.isFinishing)
    }
}
