package dev.blahaj.apollo.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.AppGraph
import dev.blahaj.apollo.data.MemorySecretStore
import dev.blahaj.apollo.data.ReversingCipher
import dev.blahaj.apollo.data.SessionStore
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.events.EventsContent
import dev.blahaj.apollo.ui.events.EventsUiState
import dev.blahaj.apollo.ui.nav.AppRoot
import dev.blahaj.apollo.ui.notifications.NotificationsContent
import dev.blahaj.apollo.ui.search.SearchContent
import dev.blahaj.apollo.ui.search.SearchUiState
import dev.blahaj.apollo.ui.settings.W5Providers
import dev.blahaj.apollo.ui.settings.W5_NOW
import dev.blahaj.apollo.ui.settings.w5Repo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** M1: lists draw behind the gesture bar; their content padding keeps the last row clear of the toolbar. */
class EdgeToEdgeInsetsTest : ScreenshotTest() {
    private val navPx: Int
        get() = (24 * compose.activity.resources.displayMetrics.density).toInt()

    private fun showWithNavInset(content: @Composable () -> Unit) {
        compose.setContent(content)
        compose.waitForIdle()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navPx))
            .build()
        ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets)
        compose.waitForIdle()
    }

    private fun assertTallestListReachesBottomEdge(screenHeightPx: Float) {
        val nodes = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
        assertTrue("expected a scrollable list", nodes.isNotEmpty())
        val tallest = nodes.maxByOrNull { it.boundsInRoot.height }!!
        val bottom = tallest.boundsInRoot.bottom
        val range = tallest.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        assertTrue("expected a vertical list, got $range", range != null)
        assertTrue(
            "list bottom $bottom should reach the screen bottom $screenHeightPx (nav inset $navPx)",
            kotlin.math.abs(bottom - screenHeightPx) <= 2f,
        )
    }

    private fun screenHeight(): Float = compose.activity.window.decorView.height.toFloat()

    @Test
    fun eventsListDrawsBehindNavigationBar() {
        val repo = w5Repo()
        showWithNavInset {
            W5Providers(repo) {
                EventsContent(
                    state = EventsUiState(events = repo.state.value!!.events, meId = repo.me.value?.id),
                )
            }
        }
        assertTallestListReachesBottomEdge(screenHeight())
    }

    @Test
    fun searchListDrawsBehindNavigationBar() {
        val repo = w5Repo()
        showWithNavInset {
            W5Providers(repo) {
                SearchContent(
                    state = SearchUiState(me = repo.me.value, state = repo.state.value),
                )
            }
        }
        assertTallestListReachesBottomEdge(screenHeight())
    }

    @Test
    fun homeListDrawsBehindNavigationBar() {
        val repo = w5Repo()
        showWithNavInset {
            W5Providers(repo) {
                HomeContent(
                    me = repo.me.value,
                    friends = repo.state.value?.friends.orEmpty(),
                    rooms = repo.state.value?.rooms.orEmpty(),
                    stories = repo.state.value?.stories.orEmpty(),
                    notes = repo.state.value?.notes.orEmpty(),
                    sync = SyncStatus.Idle,
                    now = W5_NOW,
                )
            }
        }
        assertTallestListReachesBottomEdge(screenHeight())
    }

    @Test
    fun notificationsListDrawsBehindNavigationBar() {
        val repo = w5Repo()
        val state = repo.state.value!!
        showWithNavInset {
            W5Providers(repo) {
                NotificationsContent(
                    incoming = state.incoming,
                    items = state.notifications,
                    openedIds = emptySet(),
                    loading = false,
                    error = null,
                    more = false,
                    loadingMore = false,
                    sync = SyncStatus.Idle,
                    now = W5_NOW,
                )
            }
        }
        assertTallestListReachesBottomEdge(screenHeight())
    }

    /** The gesture bar and the keyboard each push the message box up by their own height, and never by both. */
    @Test
    fun messageBoxMakesRoomForTheNavigationBarOnce() {
        val graph = AppGraph(compose.activity, SessionStore(MemorySecretStore(), ReversingCipher())).also { it.enterDemo() }
        compose.setContent { AppRoot(graph) }
        val chat = hasClickAction() and hasContentDescription("Weekend Crew", substring = true)
        compose.waitUntil(10_000) { compose.onAllNodes(chat).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(chat).onFirst().performClick()
        compose.waitForIdle()
        fun bottom() = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.bottom
        fun show(keyboardPx: Int) {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navPx))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboardPx))
                .build()
            compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets) }
            compose.waitForIdle()
        }
        val start = bottom()
        show(keyboardPx = 0)
        assertEquals(start - navPx, bottom(), 1f)
        show(keyboardPx = navPx * 10)
        assertEquals(start - navPx * 10, bottom(), 1f)
    }
}
