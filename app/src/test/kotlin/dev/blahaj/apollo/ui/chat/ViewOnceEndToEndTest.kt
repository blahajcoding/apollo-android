package dev.blahaj.apollo.ui.chat

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.FakeServer
import dev.blahaj.apollo.data.LiveApolloRepository
import dev.blahaj.apollo.data.profileJson
import dev.blahaj.apollo.data.stateJson
import dev.blahaj.apollo.data.testClient
import dev.blahaj.apollo.ui.home.UiEnv
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** From the tap to the picture, through the real repository and client. */
class ViewOnceEndToEndTest : ScreenshotTest() {
    @Test
    fun aTapShowsThePhoto() {
        val me = UserProfile(id = "me", username = "me", name = "Me")
        val mina = UserProfile(id = "mina", username = "mina", name = "Mina")
        val snap = Message(seq = 5, sender = mina.id, text = "", created = ApolloTime(5), image = "1", snap = true, opened = false, expired = false)
        val state = AppState(friends = listOf(mina), rooms = listOf(Room("r1", listOf(PersonRef(mina.id, mina)), canSend = true, messages = listOf(snap))))
        val jpeg = ByteArrayOutputStream().also { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        val server = FakeServer()
        server.handler = { rec ->
            when (rec.path) {
                "/me" -> server.ok(rec, profileJson(me))
                "/state" -> server.ok(rec, stateJson(state))
                "/messages/5/open" -> server.ok(rec, "").newBuilder().body(jpeg.toResponseBody("image/jpeg".toMediaType())).build()
                else -> server.ok(rec, """{"ok":true}""")
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val repo = LiveApolloRepository(testClient(server), scope, autoStart = false)
            compose.setContent { UiEnv(repo = repo) { ChatScreen("r1") } }
            waitFor { compose.onAllNodes(hasText("Tap to view once")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Tap to view once").performClick()
            waitFor { compose.onAllNodes(hasContentDescription("View-once photo")).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(1, server.count { it.path == "/messages/5/open" })
        } finally {
            scope.cancel()
        }
    }

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }
}
