package dev.blahaj.apollo.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.gif.AnimatedImageDecoder
import coil3.request.ImageRequest
import coil3.request.Options
import dev.blahaj.apollo.ApolloApp
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.DEFAULT_APOLLO_BASE_URL
import dev.blahaj.apollo.client.UserProfile
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.Buffer
import okio.FileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class AppGraphTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val server = FakeServer()
    private val session = SessionStore(MemorySecretStore(), ReversingCipher())

    private fun FakeServer.normal(rec: FakeServer.Recorded) = when (rec.path) {
        "/me" -> ok(rec, profileJson(UserProfile("me", "Me", "me")))
        else -> ok(rec, stateJson(AppState()))
    }

    private suspend fun until(condition: () -> Boolean) = withTimeout(5_000) { while (!condition()) delay(5) }

    @Test
    @Config(application = ApolloApp::class)
    fun everyImageUsesTheSignedLoader() {
        assertSame((context as ApolloApp).graph.imageLoader, SingletonImageLoader.get(context))
    }

    @Test
    fun onlyApolloGetsTheTokenWithAnImageRequest() = runBlocking {
        server.handler = { server.normal(it) }
        session.saveToken("token-a")
        val graph = AppGraph(context, session, server)
        for (url in listOf("$DEFAULT_APOLLO_BASE_URL/avatar/u-1", "https://images.example.com/a.jpg")) {
            graph.imageLoader.execute(ImageRequest.Builder(context).data(url).build())
        }
        assertEquals("Bearer token-a", server.records.first { it.path.endsWith("/avatar/u-1") }.header("Authorization"))
        assertNull(server.records.first { it.host == "images.example.com" }.header("Authorization"))
        graph.signOut()
    }

    @Test
    fun gifsAreDecodedAsAnimations() = runBlocking {
        server.handler = { server.normal(it) }
        val graph = AppGraph(context, session, server)
        val gif = SourceFetchResult(
            ImageSource(Buffer().writeUtf8("GIF89a"), FileSystem.SYSTEM),
            "image/gif",
            DataSource.NETWORK,
        )
        val decoder = graph.imageLoader.components.newDecoder(gif, Options(context), graph.imageLoader)?.first
        assertTrue("$decoder", decoder is AnimatedImageDecoder)
    }

    @Test
    fun aLate401FromTheOldSessionKeepsTheNewOneSignedIn() = runBlocking {
        val asked = CountDownLatch(1)
        val answer = CountDownLatch(1)
        server.handler = { rec ->
            if (rec.header("Authorization") == "Bearer token-a") {
                asked.countDown()
                answer.await(5, TimeUnit.SECONDS)
                server.ok(rec, """{"error":"Expired session"}""", code = 401)
            } else {
                server.normal(rec)
            }
        }
        session.saveToken("token-a")
        val graph = AppGraph(context, session, server)
        assertTrue(asked.await(5, TimeUnit.SECONDS))
        graph.signIn("token-b")
        answer.countDown()
        until { graph.repo.value?.state?.value != null }
        delay(100)
        assertFalse(graph.sessionExpired.value)
        assertEquals("token-b", session.getToken())
        graph.signOut()
    }

    @Test
    fun a401EndsTheCurrentSession() = runBlocking {
        server.handler = { rec -> server.ok(rec, """{"error":"Expired session"}""", code = 401) }
        session.saveToken("token-a")
        val graph = AppGraph(context, session, server)
        until { graph.sessionExpired.value }
        assertNull(session.getToken())
        assertNull(graph.repo.value)
    }

    @Test
    fun signingOutRemovesDraftsAndTheLastAudience() {
        val draft = File(context.filesDir, "story_drafts/drafts/a.json").apply { parentFile!!.mkdirs(); writeText("{}") }
        val cover = File(context.cacheDir, "event_covers/c.jpg").apply { parentFile!!.mkdirs(); writeText("x") }
        val prefs = context.getSharedPreferences("story_prefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("last_story_public", true).commit()
        AppGraph(context, session, server).signOut()
        assertFalse(draft.exists())
        assertFalse(cover.exists())
        assertFalse(prefs.contains("last_story_public"))
    }
}
