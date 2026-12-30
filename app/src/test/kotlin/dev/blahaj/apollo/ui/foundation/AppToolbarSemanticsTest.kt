package dev.blahaj.apollo.ui.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.components.AppToolbar
import dev.blahaj.apollo.ui.nav.Tab
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppToolbarSemanticsTest : ScreenshotTest() {
    private val repo = FakeApolloRepository()

    private fun showToolbar() {
        compose.setContent {
            ApolloTheme(accent = ApolloAccent.Mono, dark = true) {
                CompositionLocalProvider(LocalRepo provides repo) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AppToolbar(
                            selected = Tab.Chats,
                            me = FakeData.me,
                            chatsUnread = 3,
                            requests = 2,
                            onTab = {},
                            onCreate = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun everyTabHasRoleTabAndLabel() {
        showToolbar()
        val tabs = compose.onAllNodes(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
        ).fetchSemanticsNodes()
        assertEquals(4, tabs.size)
        val labels = tabs.map { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
        }
        assertTrue("tab labels were $labels", labels.all { it.isNotBlank() })
        assertTrue(labels.contains("Chats, 3 unread"))
        assertTrue(labels.contains("Events"))
        assertTrue(labels.contains("Search, 2 friend requests"))
        assertTrue(labels.contains("You"))
    }

    @Test
    fun toolbarTouchTargetsAtLeast48dp() {
        showToolbar()
        val density = compose.activity.resources.displayMetrics.density
        val minimum = 48f * density
        val clickable = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("expected tabs and FAB, got ${clickable.size}", clickable.size >= 5)
        for (node in clickable) {
            val bounds = node.boundsInRoot
            assertTrue(
                "node ${node.config} width ${bounds.width}px < $minimum px",
                bounds.width >= minimum - 0.5f,
            )
            assertTrue(
                "node ${node.config} height ${bounds.height}px < $minimum px",
                bounds.height >= minimum - 0.5f,
            )
        }
    }
}
