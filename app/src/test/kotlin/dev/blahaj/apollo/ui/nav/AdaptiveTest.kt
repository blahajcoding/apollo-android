package dev.blahaj.apollo.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.github.takahirom.roborazzi.captureRoboImage
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.AppGraph
import dev.blahaj.apollo.data.MemorySecretStore
import dev.blahaj.apollo.data.ReversingCipher
import dev.blahaj.apollo.data.SessionStore
import dev.blahaj.apollo.ui.compose_story.CameraContent
import dev.blahaj.apollo.ui.compose_story.CameraFlash
import dev.blahaj.apollo.ui.compose_story.CameraPermissionState
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import dev.blahaj.apollo.ui.video.ChatVideoContent
import dev.blahaj.apollo.ui.video.ChatVideoUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

private const val TABLET = "w1280dp-h800dp-land-night-mdpi"
private const val TABLET_UPRIGHT = "w800dp-h1280dp-port-night-mdpi"
private const val FOLDABLE = "w673dp-h841dp-port-night-mdpi"

/** The whole app in the demo, at the sizes of tablets and foldables. */
class AdaptiveTest : ScreenshotTest() {
    private var forced by mutableStateOf<AppLayout?>(null)
    private val message get() = compose.onNode(hasSetTextAction())

    private fun graph() = AppGraph(compose.activity, SessionStore(MemorySecretStore(), ReversingCipher())).also { it.enterDemo() }

    private fun start(layout: AppLayout? = null) {
        val graph = graph()
        forced = layout
        compose.setContent { AppRoot(graph, layout = forced ?: rememberAppLayout()) }
        settled()
    }

    private fun settled() {
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("New story")).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun row(name: String): SemanticsNodeInteraction = compose.onAllNodes(hasClickAction() and hasContentDescription(name, substring = true)).onFirst()
    private fun tab(name: String) = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasContentDescription(name, substring = true))
    private fun save(name: String) {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("../.crew/shots/adaptive_$name.png")
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    @Config(qualifiers = TABLET)
    fun tabletShowsChatsNextToTheList() {
        start()
        save("tablet_chats")
        compose.onNodeWithText("Pick a chat to read it here").assertIsDisplayed()
        row("Weekend Crew").performClick()
        compose.waitForIdle()
        save("tablet_chat")
        message.assertIsDisplayed()
        row("Weekend Crew").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()

        message.performTextInput("for the crew")
        row("Also, bring the tote bag").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("for the crew").assertDoesNotExist()
        back()
        compose.onNodeWithText("Pick a chat to read it here").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = TABLET)
    fun pagesOpenedFromTheOpenPageGoBackToIt() {
        start()
        row("Weekend Crew").performClick()
        compose.onAllNodes(hasClickAction() and hasText("Weekend Crew"))[1].performClick()
        compose.waitForIdle()
        save("tablet_group")
        compose.onNodeWithText("Group details").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        message.assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = TABLET)
    fun eventsUseTheWholeWidthUntilOneIsOpen() {
        start()
        tab("Events").performClick()
        compose.waitForIdle()
        save("tablet_events")
        val wide = row("Rooftop picnic").fetchSemanticsNode().boundsInRoot
        assertTrue("$wide", wide.width < 240f)
        row("Rooftop picnic").performClick()
        compose.waitForIdle()
        save("tablet_event")
        compose.onNodeWithContentDescription("Calendar").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitForIdle()
        assertEquals(wide, row("Rooftop picnic").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("Calendar").performClick()
        compose.waitForIdle()
        save("tablet_calendar")
    }

    @Test
    @Config(qualifiers = TABLET)
    fun otherTabsAndPages() {
        start()
        compose.onNodeWithContentDescription("Settings").performClick()
        save("tablet_settings")
        tab("Search").performClick()
        save("tablet_search")
        tab("You").performClick()
        save("tablet_you")
        compose.onAllNodesWithText("Edit").onFirst().performClick()
        save("tablet_edit_profile")
    }

    @Test
    @Config(qualifiers = FOLDABLE)
    fun unfoldedPhoneHasARailAndOnePane() {
        start()
        save("foldable_chats")
        compose.onNodeWithText("Pick a chat to read it here").assertDoesNotExist()
        tab("Events").performClick()
        save("foldable_events")
        tab("You").performClick()
        save("foldable_you")
        tab("Chats").performClick()
        row("Weekend Crew").performClick()
        save("foldable_chat")
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = TABLET_UPRIGHT)
    fun uprightTablet() {
        start()
        save("upright_chats")
        compose.onNodeWithContentDescription("Settings").performClick()
        save("upright_settings")
    }

    @Test
    @Config(qualifiers = FOLDABLE)
    fun noPaneCrossesTheHinge() {
        val hinge = Rect(326f, 0f, 346f, 841f)
        start(appLayout(DpSize(673.dp, 841.dp), hinge))
        row("Weekend Crew").performClick()
        save("foldable_book")
        val list = row("Weekend Crew").fetchSemanticsNode().boundsInRoot
        val field = message.fetchSemanticsNode().boundsInRoot
        assertTrue("$list", list.right <= hinge.left)
        assertTrue("$field", field.left >= hinge.right)
    }

    private fun cutout(left: Int = 0, right: Int = 0) {
        val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(left, 0, right, 0)).build()
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets) }
        compose.waitForIdle()
    }

    /** A phone turned sideways has its camera at one side. Only what touches that side makes room for it. */
    @Test
    @Config(qualifiers = TABLET)
    fun onlyThePaneAtTheCutoutMakesRoomForIt() {
        start()
        row("Weekend Crew").performClick()
        compose.waitForIdle()
        fun list() = row("Weekend Crew").fetchSemanticsNode().boundsInRoot
        fun field() = message.fetchSemanticsNode().boundsInRoot
        val list = list()
        val field = field()

        cutout(left = 100)
        save("cutout_left")
        assertEquals("list", list.translate(100f, 0f), list())
        assertEquals("chat", field.left + 100f, field().left)
        assertEquals("chat", field.right, field().right)

        cutout(right = 100)
        save("cutout_right")
        assertEquals("list", list, list())
        assertEquals("chat", field.left, field().left)
        assertEquals("chat", field.right - 100f, field().right)
    }

    @Test
    @Config(qualifiers = FOLDABLE)
    fun besideARailOnePaneOnlyMakesRoomForACutoutAtItsOwnSide() {
        start()
        val list = row("Weekend Crew").fetchSemanticsNode().boundsInRoot
        cutout(left = 100)
        save("cutout_one_pane")
        val left = row("Weekend Crew").fetchSemanticsNode().boundsInRoot
        assertEquals(list.left + 100f, left.left)
        assertEquals(list.right, left.right)
        cutout(right = 100)
        val right = row("Weekend Crew").fetchSemanticsNode().boundsInRoot
        assertEquals(list.left, right.left)
        assertEquals(list.right - 100f, right.right)
    }

    /** Unfolding recreates the activity, so what was typed goes through saved state into a different layout. */
    @Test
    @Config(qualifiers = TABLET)
    fun aMessageBeingWrittenSurvivesUnfoldingAndFolding() {
        val graph = graph()
        forced = AppLayout()
        val restoration = StateRestorationTester(compose)
        restoration.setContent { AppRoot(graph, layout = forced!!) }
        settled()
        row("Weekend Crew").performClick()
        message.performTextInput("half a thought")

        for (next in listOf(AppLayout(rail = true, twoPane = true), AppLayout(rail = true), AppLayout())) {
            // Without recreating, as when a window is resized.
            forced = next
            compose.waitForIdle()
            message.assertTextContains("half a thought", substring = true)
            restoration.emulateSavedInstanceStateRestore()
            compose.waitForIdle()
            message.assertTextContains("half a thought", substring = true)
        }
    }

    @Test
    @Config(qualifiers = TABLET)
    fun aStoryCoversEverythingAndTheChatIsStillThereAfterwards() {
        start()
        row("Weekend Crew").performClick()
        message.performTextInput("half a thought")
        compose.onNodeWithContentDescription("New story").performClick()
        compose.waitForIdle()
        save("tablet_camera_permission")
        compose.onNodeWithContentDescription("New story").assertDoesNotExist()
        back()
        message.assertTextContains("half a thought", substring = true)
    }

    @Test
    @Config(qualifiers = TABLET)
    fun storiesKeepTheirShape() {
        start()
        compose.mainClock.autoAdvance = false
        row("Suki Tan").performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onRoot().captureRoboImage("../.crew/shots/adaptive_tablet_story.png")
        back()
        compose.mainClock.autoAdvance = true
        compose.onNodeWithContentDescription("New story").performClick()
        compose.onNodeWithText("Write something").performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("As wide as the story it becomes, not as the tablet it is written on")
        save("tablet_text_story")
    }

    private val fold = Rect(0f, 410f, 673f, 430f)

    @Test
    @Config(qualifiers = FOLDABLE)
    fun cameraOnATableKeepsItsButtonsBelowTheFold() {
        compose.setContent {
            UiEnv(repo = demoRepo()) {
                CompositionLocalProvider(LocalAppLayout provides AppLayout(tabletop = fold)) {
                    CameraContent(
                        permission = CameraPermissionState.Granted,
                        flash = CameraFlash.Off,
                        capturing = false,
                        isDemo = false,
                        viewfinder = { Box(Modifier.fillMaxSize().background(Color.Gray)) },
                    )
                }
            }
        }
        save("tabletop_camera")
        assertTrue(compose.onNodeWithContentDescription("Switch camera").fetchSemanticsNode().boundsInRoot.top >= fold.bottom)
    }

    @Test
    @Config(qualifiers = TABLET)
    fun cameraFitsAWideWindow() {
        compose.setContent {
            UiEnv(repo = demoRepo()) {
                CameraContent(
                    permission = CameraPermissionState.Granted,
                    flash = CameraFlash.Off,
                    capturing = false,
                    isDemo = false,
                    viewfinder = { Box(Modifier.fillMaxSize().background(Color.Gray)) },
                )
            }
        }
        save("tablet_camera")
    }

    @Test
    @Config(qualifiers = FOLDABLE)
    fun videoOnATableKeepsItsButtonsBelowTheFold() {
        compose.setContent {
            UiEnv(repo = demoRepo()) {
                CompositionLocalProvider(LocalAppLayout provides AppLayout(tabletop = fold)) {
                    ChatVideoContent(ChatVideoUi(playing = false, loading = false, positionMs = 12_000, durationMs = 42_000)) {
                        Box(Modifier.fillMaxSize().background(Color.Gray))
                    }
                }
            }
        }
        save("tabletop_video")
        assertTrue(compose.onNodeWithContentDescription("Play").fetchSemanticsNode().boundsInRoot.top >= fold.bottom)
    }
}
