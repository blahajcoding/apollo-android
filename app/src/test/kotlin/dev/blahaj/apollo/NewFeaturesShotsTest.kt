package dev.blahaj.apollo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.BlastStatus
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.ProfileDetailResponse
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.AppSnackbar
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.chat.ChatPhotoSource
import dev.blahaj.apollo.ui.chat.ChatPhotoViewerContent
import dev.blahaj.apollo.ui.chat.ChatPhotoViewerDialog
import dev.blahaj.apollo.ui.chat.GifPickerSheet
import dev.blahaj.apollo.ui.components.ReportSheet
import dev.blahaj.apollo.ui.events.EditEventSheet
import dev.blahaj.apollo.ui.home.BlastSheet
import dev.blahaj.apollo.ui.nav.Tab
import dev.blahaj.apollo.ui.nav.TabBackHost
import dev.blahaj.apollo.ui.profile.ProfileContent
import dev.blahaj.apollo.ui.profile.ProfileUiState
import dev.blahaj.apollo.ui.search.NewChatSheet
import dev.blahaj.apollo.ui.theme.ApolloTheme
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test

class NewFeaturesShotsTest : ScreenshotTest() {
    private fun maybeCapture(name: String) {
        val dir = (System.getProperty("apollo.shots.dir") ?: System.getenv("APOLLO_SHOTS_DIR"))?.takeIf { it.isNotBlank() } ?: return
        File(dir).mkdirs()
        compose.onAllNodes(isRoot()).onLast().captureRoboImage(filePath = "$dir/$name.png")
    }

    /** Generates a tall 400x1200 synthetic JPEG with distinct TOP / MIDDLE / BOTTOM bands. */
    private fun tallFakeJpeg(): ByteArray {
        val bmp = Bitmap.createBitmap(400, 1200, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.rgb(34, 68, 136)
        c.drawRect(0f, 0f, 400f, 400f, p)
        p.color = Color.rgb(42, 138, 98)
        c.drawRect(0f, 400f, 400f, 800f, p)
        p.color = Color.rgb(178, 72, 58)
        c.drawRect(0f, 800f, 400f, 1200f, p)
        p.color = Color.WHITE
        p.textSize = 48f
        p.textAlign = Paint.Align.CENTER
        c.drawText("TOP EDGE", 200f, 120f, p)
        c.drawText("MIDDLE", 200f, 620f, p)
        c.drawText("BOTTOM EDGE", 200f, 1120f, p)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return out.toByteArray()
    }

    @Test
    fun chatPhotoViewerShowsFullTallImageWithOverlayButtons() {
        val bytes = tallFakeJpeg()
        compose.setContent {
            ApolloTheme {
                ChatPhotoViewerContent(
                    photoSource = ChatPhotoSource.Bytes(bytes),
                    viewOnce = false,
                    onClose = {},
                    onDownload = {},
                    onShare = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Close photo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Download photo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Share photo").assertIsDisplayed()
        maybeCapture("chat-photo-viewer-tall")
    }

    @Test
    fun photoViewerShowsProgressAndMessagesOverThePhoto() {
        val bytes = tallFakeJpeg()
        val host = SnackbarHostState()
        val busy = mutableStateOf<String?>("Saving photo…")
        compose.setContent {
            val scope = rememberCoroutineScope()
            val snackbar = remember { AppSnackbar(host, scope) }
            ApolloTheme {
                CompositionLocalProvider(LocalSnackbar provides snackbar) {
                    ChatPhotoViewerDialog(ChatPhotoSource.Bytes(bytes), busy = busy.value, onClose = {}, onDownload = { snackbar.show("Saved to Pictures/Apollo") }, onShare = {})
                }
            }
        }
        compose.onNodeWithText("Saving photo…").assertIsDisplayed()
        compose.onNodeWithContentDescription("Download photo").assertIsNotEnabled()
        compose.runOnIdle { busy.value = null }
        compose.onNodeWithContentDescription("Download photo").performClick()
        compose.onNodeWithText("Saved to Pictures/Apollo").assertIsDisplayed()
        compose.onNodeWithText("Saving photo…").assertDoesNotExist()
    }

    @Test
    fun viewOncePhotoViewerHidesDownloadAndShare() {
        val bytes = tallFakeJpeg()
        compose.setContent {
            ApolloTheme {
                ChatPhotoViewerContent(
                    photoSource = ChatPhotoSource.Bytes(bytes),
                    viewOnce = true,
                    onClose = {},
                    onDownload = null,
                    onShare = null,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Close photo").assertIsDisplayed()
        compose.onNodeWithText("View once").assertIsDisplayed()
        compose.onNodeWithContentDescription("Download photo").assertDoesNotExist()
        compose.onNodeWithContentDescription("Share photo").assertDoesNotExist()
        maybeCapture("chat-view-once-viewer")
    }

    @Test
    fun tabPredictiveBackMidSwipeRevealsPreviousTab() {
        compose.setContent {
            ApolloTheme {
                TabBackHost(
                    history = listOf(Tab.Chats, Tab.Events),
                    enabled = true,
                    onPopTab = {},
                ) { tab ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (tab == Tab.Chats) MaterialTheme.colorScheme.surface
                                else MaterialTheme.colorScheme.primaryContainer,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (tab == Tab.Chats) "Chats (previous tab)" else "Events (current tab)",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 900f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(180f, 900f, 0.55f, BackEventCompat.EDGE_LEFT))
        }
        compose.waitForIdle()
        compose.onNodeWithText("Chats (previous tab)").assertIsDisplayed()
        compose.onNodeWithText("Events (current tab)").assertIsDisplayed()
        maybeCapture("tab-predictive-back-mid-swipe")
    }

    @Test
    fun editEventSheetRenders() {
        val fakeEvent = MeetupEvent(
            id = "ev-fake",
            host = null,
            title = "Saturday Picnic",
            location = "Regent's Park",
            date = ApolloTime(1800000000L),
            visibility = "public",
            revision = 2L,
        )
        compose.setContent {
            ApolloTheme {
                EditEventSheet(event = fakeEvent, saving = false, onSave = {}, onDismiss = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Edit event").assertIsDisplayed()
        compose.onNodeWithText("Save changes").assertExists()
        maybeCapture("edit-event-sheet")
    }

    @Test
    fun reportSheetRenders() {
        compose.setContent {
            ApolloTheme {
                ReportSheet(title = "Report message", onSubmit = {}, onDismiss = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Submit report").assertIsDisplayed()
        maybeCapture("report-sheet")
    }

    @Test
    fun blastSheetRenders() {
        val fakeFriends = listOf(
            UserProfile(id = "f-1", name = "Alex", username = "alex"),
            UserProfile(id = "f-2", name = "Sam", username = "sam"),
        )
        compose.setContent {
            ApolloTheme {
                BlastSheet(
                    friends = fakeFriends,
                    blastStatus = BlastStatus(nextAvailable = null, muted = false),
                    nowSeconds = 1799000000L,
                    sending = false,
                    onSend = { _, _ -> },
                    onDismiss = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Send a Blast").assertIsDisplayed()
        maybeCapture("blast-sheet")
    }

    @Test
    fun gifPickerSheetRenders() {
        val repo = DemoApolloRepository(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        compose.setContent {
            ApolloTheme {
                GifPickerSheet(
                    repo = repo,
                    giphyApiKey = "",
                    onSaveGiphyKey = {},
                    onPickGif = {},
                    onDismiss = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("GIFs").assertIsDisplayed()
        maybeCapture("gif-picker-sheet")
    }

    @Test
    fun newChatSheetRenders() {
        val fakeFriends = listOf(
            UserProfile(id = "f-1", name = "Alex Rivera", username = "alex"),
            UserProfile(id = "f-2", name = "Sam Chen", username = "sam"),
            UserProfile(id = "f-3", name = "Jordan Lee", username = "jordan"),
            UserProfile(id = "f-4", name = "Taylor Park", username = "taylor"),
        )
        val repo = DemoApolloRepository(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        compose.setContent {
            ApolloTheme {
                CompositionLocalProvider(LocalRepo provides repo) {
                    NewChatSheet(
                        friends = fakeFriends,
                        onDismiss = {},
                        onStartChat = {},
                        onJoinGroup = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("New chat").assertIsDisplayed()
        compose.onNodeWithText("Start chat").assertIsDisplayed()
        maybeCapture("new-chat-sheet")
    }
    @Test
    fun profileScreenRendersWithButtonsBelowFriendsCounter() {
        val me = UserProfile(id = "me-1", name = "Casey Morgan", username = "casey")
        val friend = UserProfile(
            id = "f-1",
            name = "Alex Rivera",
            username = "alex",
            age = 24,
            verified = true,
            canMessage = true,
        )
        val pinned = Story(
            id = "pin-1",
            author = friend.id,
            text = "Golden hour at the park",
            created = ApolloTime(1_798_500_000L),
            public = true,
        )
        val detail = ProfileDetailResponse(
            profile = friend,
            bio = "Designing playful things and collecting vintage synths.",
            friendCount = 42,
            canMessage = true,
            pins = listOf(pinned),
        )
        val appState = AppState(
            friends = listOf(friend),
        )
        val repo = DemoApolloRepository(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        compose.setContent {
            ApolloTheme {
                CompositionLocalProvider(LocalRepo provides repo) {
                    ProfileContent(
                        state = ProfileUiState(
                            userId = friend.id,
                            me = me,
                            detail = detail,
                            appState = appState,
                        ),
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Alex Rivera").assertIsDisplayed()
        compose.onNodeWithText("42 friends").assertIsDisplayed()
        compose.onNodeWithText("Friends").assertIsDisplayed()
        compose.onNodeWithText("Message").assertIsDisplayed()
        maybeCapture("profile")
    }
}
