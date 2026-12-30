package dev.blahaj.apollo.ui.nav

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class AppLayoutTest {
    private fun layout(width: Int, height: Int, hinge: Rect? = null) = appLayout(DpSize(width.dp, height.dp), hinge)

    @Test
    fun phonesKeepTheToolbarInBothDirections() {
        assertEquals(AppLayout(), layout(411, 923))
        assertEquals(AppLayout(), layout(923, 411))
    }

    @Test
    fun railFromUnfoldedPhonesAndTwoPanesFromTablets() {
        assertEquals(AppLayout(rail = true), layout(673, 841))
        assertEquals(AppLayout(rail = true), layout(800, 1280))
        assertEquals(AppLayout(rail = true, twoPane = true), layout(841, 673))
        assertEquals(AppLayout(rail = true, twoPane = true), layout(1280, 800))
    }

    @Test
    fun halfFoldedLikeABookSplitsAtTheHinge() {
        val hinge = Rect(330f, 0f, 343f, 841f)
        assertEquals(AppLayout(twoPane = true, hinge = hinge), layout(673, 841, hinge))
        assertEquals("too small for two panes", AppLayout(), layout(411, 923, hinge))
    }

    private val chat = Route.Chat("a")
    private val group = Route.GroupDetails("a")
    private val story = Route.StoryViewer("b")

    @Test
    fun onlyTheRunRightAfterTheTabsGoesNextToThem() {
        val stack = listOf(Route.Main, chat, group, story, Route.Profile("b"))
        val stacks = paneStacks(stack, twoPane = true)
        assertEquals(listOf(IndexedValue(1, chat), IndexedValue(2, group)), stacks.pane)
        assertEquals(listOf(IndexedValue(0, Route.Main), IndexedValue(3, story), IndexedValue(4, Route.Profile("b"))), stacks.window)
        assertEquals(stack, paneStacks(stack, twoPane = false).window.map { it.value })
    }

    @Test
    fun openingFromTheListReplacesWhatIsOpen() {
        val stack = listOf(Route.Main, chat, group)
        assertEquals(listOf(Route.Main, Route.Chat("b")), openBesideTabs(stack, Route.Chat("b")))
        assertEquals(listOf(Route.Main, chat), openBesideTabs(stack, chat))
        assertEquals("a story goes over everything and keeps the chat", stack + story, openBesideTabs(stack, story))
        assertEquals(stack, openBesideTabs(stack, group))
    }

    @Test
    fun columnsFillTheWidth() {
        fun columns(width: Int) = with(ColumnsThatFit(180.dp, atLeast = 2)) { Density(1f).calculateCrossAxisCellSizes(width, 8) }
        assertEquals("a small phone keeps two", 2, columns(288).size)
        assertEquals(2, columns(379).size)
        assertEquals(6, columns(1168).size)
        for (width in listOf(288, 379, 672, 1168)) assertEquals(width, columns(width).let { it.sum() + 8 * (it.size - 1) })
    }
}
