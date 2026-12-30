package dev.blahaj.apollo.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.theme.ApolloTheme
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalMaterial3Api::class)
class TopBarReexpandTest : ScreenshotTest() {
    @Test
    fun largeHeaderCollapsesOnSwipeUpAndReexpandsOnSwipeDownInsidePullToRefresh() {
        lateinit var behavior: TopAppBarScrollBehavior
        compose.setContent {
            ApolloTheme {
                behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = { ApolloTopBar(title = "Events", scrollBehavior = behavior) },
                ) { inner ->
                    PullToRefreshBox(
                        isRefreshing = false,
                        onRefresh = {},
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(inner),
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(behavior.nestedScrollConnection)
                                .testTag("list"),
                            contentPadding = PaddingValues(16.dp),
                        ) {
                            items(30) { index ->
                                Text(
                                    text = "Item $index",
                                    modifier = Modifier.fillMaxWidth().height(56.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertTrue("Initially expanded", behavior.state.collapsedFraction < 0.05f)

        // Swipe up -> large header collapses
        compose.onNodeWithTag("list").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue(
            "Expected header to collapse after swipe up, got ${behavior.state.collapsedFraction}",
            behavior.state.collapsedFraction > 0.5f,
        )

        // Swipe back down to top -> large header MUST re-expand (not swallowed by PullToRefreshBox!)
        compose.onNodeWithTag("list").performTouchInput { swipeDown() }
        compose.waitForIdle()
        compose.onNodeWithTag("list").performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertTrue(
            "Expected header to re-expand after swiping back down, got ${behavior.state.collapsedFraction}",
            behavior.state.collapsedFraction < 0.1f,
        )
    }
}
