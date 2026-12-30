package dev.blahaj.apollo.ui.nav

import androidx.activity.BackEventCompat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.theme.ApolloTheme
import org.junit.Assert.assertEquals
import dev.blahaj.apollo.ui.events.EventDetailScreen
import dev.blahaj.apollo.ui.home.HomeScreen
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test

class PageStackTest : ScreenshotTest() {
    private val stack = mutableStateListOf<Route>(Route.Main)
    private var discardAsked = 0
    private var composed = emptySet<Route>()
    private val dispatcher get() = compose.activity.onBackPressedDispatcher

    private fun start() {
        compose.setContent {
            ApolloTheme {
                PageStack(
                    stack = stack.withIndex().toList(),
                    motionFor = { PageMotion.Slide },
                    zoomKey = { null },
                    onBack = { stack.removeAt(stack.lastIndex) },
                ) { route ->
                    androidx.compose.runtime.DisposableEffect(route) {
                        composed = composed + route
                        onDispose { composed = composed - route }
                    }
                    if (route == Route.EditProfile) PageBackHandler { discardAsked++ }
                    var count by rememberSaveable { mutableIntStateOf(0) }
                    Column {
                        Text("page $route")
                        Button(onClick = { count++ }) { Text("$route count $count") }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun swipe(progress: Float) = BackEventCompat(progress * 300f, 900f, progress, BackEventCompat.EDGE_LEFT)

    private fun frames(count: Int) = repeat(count) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
    }

    @Test
    fun backGestureShowsThePageBelowWhileThePageIsStillArriving() {
        start()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { stack.add(Route.Settings) }
        frames(3)
        compose.runOnUiThread { dispatcher.dispatchOnBackStarted(swipe(0f)) }
        frames(2)
        compose.runOnUiThread { dispatcher.dispatchOnBackProgressed(swipe(0.5f)) }
        frames(40)
        assertEquals("both pages are there after the arrival has finished", setOf(Route.Main, Route.Settings), composed)
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf<Route>(Route.Main), stack.toList())
        assertEquals(setOf<Route>(Route.Main), composed)
    }

    @Test
    fun cancelledGestureStaysAndTheNextOneWorks() {
        start()
        stack.add(Route.Settings)
        compose.waitForIdle()
        assertEquals("a covered page isn't kept", setOf<Route>(Route.Settings), composed)
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(swipe(0f))
            dispatcher.dispatchOnBackProgressed(swipe(0.6f))
        }
        compose.waitForIdle()
        assertEquals(setOf(Route.Main, Route.Settings), composed)
        compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        assertEquals(listOf(Route.Main, Route.Settings), stack.toList())
        assertEquals(setOf<Route>(Route.Settings), composed)
        compose.onNodeWithText("Settings count 0").performClick()
        compose.onNodeWithText("Settings count 1").assertExists()
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(swipe(0f))
            dispatcher.onBackPressed()
        }
        compose.waitForIdle()
        assertEquals(setOf<Route>(Route.Main), composed)
    }

    @Test
    fun pagesKeepTheirStateUnderneathAndLoseItOnceClosed() {
        start()
        compose.onNodeWithText("Main count 0").performClick()
        stack.add(Route.Settings)
        compose.waitForIdle()
        compose.onNodeWithText("Settings count 0").performClick()
        stack.removeAt(1)
        compose.waitForIdle()
        compose.onNodeWithText("Main count 1").assertExists()
        stack.add(Route.Settings)
        compose.waitForIdle()
        compose.onNodeWithText("Settings count 0").assertExists()
    }

    @Test
    fun leavingPageDoesntSwallowTheNextBack() {
        start()
        stack.add(Route.Settings)
        stack.add(Route.EditProfile)
        compose.waitForIdle()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals("the page's own handler goes first", 1, discardAsked)
        assertEquals(3, stack.size)
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { stack.removeAt(2) }
        frames(3)
        compose.runOnUiThread { dispatcher.onBackPressed() }
        frames(3)
        assertEquals(1, discardAsked)
        assertEquals(listOf<Route>(Route.Main), stack.toList())
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun poppingSeveralAndReplacingEndUpOnTheRightPage() {
        start()
        stack.addAll(listOf(Route.Camera, Route.TextStory, Route.PhotoEditor("d")))
        compose.waitForIdle()
        assertEquals(setOf<Route>(Route.PhotoEditor("d")), composed)
        compose.runOnUiThread { stack[3] = Route.Main }
        compose.runOnUiThread { while (stack.size > 1) stack.removeAt(stack.lastIndex) }
        compose.waitForIdle()
        assertEquals(setOf<Route>(Route.Main), composed)
        stack.add(Route.NewEvent())
        compose.waitForIdle()
        stack[1] = Route.EventDetail("e")
        compose.waitForIdle()
        assertEquals(setOf<Route>(Route.EventDetail("e")), composed)
    }

    @Test
    fun pageBehindShrinksWithTheGestureAndGrowsBackOnRelease() {
        var origins: ZoomOrigins? = null
        stack.add(Route.Settings)
        compose.setContent {
            ApolloTheme {
                PageStack(stack.withIndex().toList(), { PageMotion.Slide }, { null }, onBack = { stack.removeAt(stack.lastIndex) }) { route ->
                    origins = LocalZoomOrigins.current
                    Box(Modifier.fillMaxSize().zoomOrigin("$route"))
                }
            }
        }
        compose.waitForIdle()
        fun height(route: Route) = origins!!.bounds.getValue("$route").height
        val full = height(Route.Settings)
        fun pull() {
            compose.runOnUiThread {
                dispatcher.dispatchOnBackStarted(swipe(0f))
                dispatcher.dispatchOnBackProgressed(swipe(1f))
            }
            compose.waitForIdle()
            assertEquals(full * 0.9f, height(Route.Settings), 2f)
            assertEquals("both pages are the same size", height(Route.Settings), height(Route.Main), 2f)
        }
        pull()
        compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        assertEquals(full, height(Route.Settings), 1f)
        pull()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(full, height(Route.Main), 1f)
    }

    @Test
    fun midGestureLook() {
        val repo = demoRepo()
        stack.add(Route.EventDetail("event-1"))
        compose.setContent {
            UiEnv(repo = repo) {
                PageStack(stack.withIndex().toList(), { PageMotion.Rise }, { null }, onBack = {}) { route ->
                    if (route == Route.Main) HomeScreen(rememberLazyListState()) else EventDetailScreen("event-1")
                }
            }
        }
        compose.mainClock.autoAdvance = false
        frames(30)
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(swipe(0f))
            dispatcher.dispatchOnBackProgressed(swipe(0.7f))
        }
        frames(40)
        compose.onRoot().captureRoboImage("../.crew/shots/back_gesture.png")
    }

    @Test
    fun postedStoryLandsInItsRing() {
        var origins: ZoomOrigins? = null
        stack.add(Route.PhotoEditor("d"))
        compose.setContent {
            ApolloTheme {
                PageStack(stack.withIndex().toList(), { PageMotion.Slide }, { null }, onBack = {}) { route ->
                    origins = LocalZoomOrigins.current
                    if (route == Route.Main) {
                        Box(Modifier.fillMaxSize().background(Color.DarkGray)) {
                            Box(Modifier.padding(start = 24.dp, top = 240.dp).size(80.dp).zoomOrigin("story-me"))
                        }
                    } else {
                        Box(Modifier.fillMaxSize().background(Color.Red))
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            origins!!.landing = "story-me"
            stack.removeAt(1)
        }
        frames(18)
        compose.onRoot().captureRoboImage("../.crew/shots/posted_landing.png")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(null, origins!!.landing)
    }

    @Test
    fun risePredictiveBackMovesDownwardAndCancelsCleanly() {
        // Pure geometry check: preview and committed dismissal move downwards (positive Y)
        val previewY = riseBackTranslationY(back = 0.5f, away = 0f, height = 1000f)
        val dismissedY = riseBackTranslationY(back = 0.5f, away = 1f, height = 1000f)
        val settledY = riseBackTranslationY(back = 0f, away = 0f, height = 1000f)
        org.junit.Assert.assertTrue("Preview moves downwards", previewY > 0f)
        org.junit.Assert.assertTrue("Committed dismissal moves further downwards", dismissedY > previewY)
        assertEquals(0f, settledY, 0.001f)

        // Live PageStack check with PageMotion.Rise (Camera popup): preview, cancel, then commit
        val riseStack = mutableStateListOf<Route>(Route.Main, Route.Camera)
        var riseComposed = emptySet<Route>()
        compose.setContent {
            ApolloTheme {
                PageStack(
                    stack = riseStack.withIndex().toList(),
                    motionFor = { if (it == Route.Camera) PageMotion.Rise else PageMotion.Slide },
                    zoomKey = { null },
                    onBack = { riseStack.removeAt(riseStack.lastIndex) },
                ) { route ->
                    androidx.compose.runtime.DisposableEffect(route) {
                        riseComposed = riseComposed + route
                        onDispose { riseComposed = riseComposed - route }
                    }
                    Text("rise $route")
                }
            }
        }
        compose.waitForIdle()
        assertEquals(setOf<Route>(Route.Camera), riseComposed)

        // Swipe from right edge -> reveals Main underneath while Camera previews downwards
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(300f, 900f, 0f, BackEventCompat.EDGE_RIGHT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(150f, 900f, 0.5f, BackEventCompat.EDGE_RIGHT))
        }
        compose.waitForIdle()
        assertEquals(setOf<Route>(Route.Main, Route.Camera), riseComposed)

        // Cancel -> returns cleanly to Camera only
        compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        assertEquals(listOf<Route>(Route.Main, Route.Camera), riseStack.toList())
        assertEquals(setOf<Route>(Route.Camera), riseComposed)

        // Commit -> dismisses Camera cleanly to Main
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(300f, 900f, 0f, BackEventCompat.EDGE_RIGHT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 900f, 0.7f, BackEventCompat.EDGE_RIGHT))
            dispatcher.onBackPressed()
        }
        compose.waitForIdle()
        assertEquals(listOf<Route>(Route.Main), riseStack.toList())
        assertEquals(setOf<Route>(Route.Main), riseComposed)
    }
}
