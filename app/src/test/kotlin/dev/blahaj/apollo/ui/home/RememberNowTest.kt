package dev.blahaj.apollo.ui.home

import androidx.compose.material3.Text
import dev.blahaj.apollo.ScreenshotTest
import org.junit.Test

class RememberNowTest : ScreenshotTest() {
    @Test
    fun ticksEveryThirtySeconds() {
        var fakeNow = 1_000L
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val now = rememberNow(intervalSeconds = 30L, clock = { fakeNow })
            Text("now=$now")
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodes(androidx.compose.ui.test.hasText("now=1000"))
            .fetchSemanticsNodes()
            .let { check(it.size == 1) { "initial tick missing" } }

        fakeNow = 1_030L
        compose.mainClock.advanceTimeBy(30_000)
        compose.onAllNodes(androidx.compose.ui.test.hasText("now=1030"))
            .fetchSemanticsNodes()
            .let { check(it.size == 1) { "30s tick missing" } }

        fakeNow = 1_060L
        compose.mainClock.advanceTimeBy(15_000)
        compose.onAllNodes(androidx.compose.ui.test.hasText("now=1030"))
            .fetchSemanticsNodes()
            .let { check(it.size == 1) { "clock ticked before 30s" } }
        compose.mainClock.advanceTimeBy(15_000)
        compose.onAllNodes(androidx.compose.ui.test.hasText("now=1060"))
            .fetchSemanticsNodes()
            .let { check(it.size == 1) { "second 30s tick missing" } }
    }
}
