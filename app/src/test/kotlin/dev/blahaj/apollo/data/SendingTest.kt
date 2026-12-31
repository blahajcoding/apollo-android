package dev.blahaj.apollo.data

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import dev.blahaj.apollo.ApolloApp
import dev.blahaj.apollo.MainActivity
import dev.blahaj.apollo.SendingService
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.CreateStoryOptions
import dev.blahaj.apollo.client.CreateStoryResponse
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.compose_story.InMemoryStoryAudiencePreference
import dev.blahaj.apollo.ui.compose_story.StoryDraftFactory
import dev.blahaj.apollo.ui.compose_story.StoryDraftStore
import dev.blahaj.apollo.ui.compose_story.StoryPosts
import dev.blahaj.apollo.ui.video.PhoneVideoTools
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class SendingTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val now = 1_800_000_000L
    private val picture = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1)
    private val mp4 = byteArrayOf(0, 0, 0, 16) + "ftypisom".toByteArray() + ByteArray(4)
    private val source = VideoSource("content://video/1", 500, 4500, 9000, 1920, 1080)
    private val room = Room(id = "r1", canSend = true)
    private var state = AppState(rooms = listOf(room))
    private val server = FakeServer()
    private val scopes = mutableListOf<CoroutineScope>()
    private val converted = mutableListOf<VideoSource>()

    @After
    fun stop() = scopes.forEach { it.cancel() }

    private fun outbox() = Outbox(File(folder.root, "outbox")) { converted += it; PreparedVideo(mp4, picture) }

    private fun repo(sending: Sending = Sending(), at: Long = now): LiveApolloRepository {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        return LiveApolloRepository(testClient(server), scope, autoStart = false, clock = { at }, sending = sending, outbox = outbox())
    }

    private fun serve(send: (FakeServer.Recorded) -> okhttp3.Response) {
        server.handler = { rec ->
            when (rec.path) {
                "/me" -> server.ok(rec, profileJson(UserProfile("me", "Me", "me")))
                "/state" -> server.ok(rec, stateJson(state))
                else -> send(rec)
            }
        }
    }

    private suspend fun until(what: () -> Boolean) = withTimeout(8_000) { while (!what()) delay(5) }
    private fun files() = File(folder.root, "outbox").list().orEmpty().toList()

    /** The app is ended while a video is on its way; the next start finishes the job, in order. */
    @Test
    fun whatWasOnItsWayGoesOutAfterARestart() = runBlocking {
        val hang = CountDownLatch(1)
        serve { hang.await(5, TimeUnit.SECONDS); throw IOException("ended") }
        val first = repo()
        first.refresh()
        val items = listOf(
            Outgoing(video = VideoToSend(4.0, picture, source) { PreparedVideo(mp4, picture) }, clientId = "a"),
            Outgoing(photoJpeg = picture, clientId = "b"),
            Outgoing(text = "The caption", clientId = "c"),
        )
        val sending = launch(Dispatchers.Default) { first.sendInOrder("r1", items) }
        // Also wait for the video to leave, or it is counted with the second run.
        until { files().count { it.endsWith(".json") } == 3 && server.records.any { it.path.endsWith("/video") } }
        scopes.first().cancel()
        hang.countDown()
        sending.join()

        var seq = 10L
        serve { rec -> server.ok(rec, """{"ok":true,"seq":${seq++}}""") }
        val before = server.records.size
        val second = repo()
        until { second.pendingMessages.value["r1"]?.size == 3 }
        assertArrayEquals(picture, second.pendingMessages.value.getValue("r1")[1].photoJpeg)
        second.refresh()
        until { second.pendingMessages.value.isEmpty() && files().isEmpty() }
        assertEquals(listOf(source), converted)
        val sent = server.records.drop(before).filter { it.path.startsWith("/rooms/r1") }
        assertEquals(3, sent.size)
        assertTrue(sent[0].path.endsWith("/video"))
        assertTrue(sent[2].body.contains("The caption"))
    }

    @Test
    fun whatHadArrivedIsNotSentTwiceAndOldThingsWait() = runBlocking {
        outbox().sync(
            listOf(
                PendingMessage(clientId = "arrived", roomId = "r1", text = "Hi", createdAt = now),
                PendingMessage(clientId = "old", roomId = "r1", text = "Lunch?", createdAt = now - 3 * 86_400),
            ),
        )
        state = AppState(rooms = listOf(room.copy(messages = listOf(Message(seq = 5, sender = "me", text = "Hi", created = ApolloTime(now), clientID = "ARRIVED")))))
        serve { error("nothing may be sent") }
        val repo = repo()
        until { repo.pendingMessages.value["r1"]?.size == 2 }
        repo.refresh()
        until { repo.pendingMessages.value["r1"]?.size == 1 && files().size == 1 }
        val left = repo.pendingMessages.value.getValue("r1").single()
        assertEquals("old", left.clientId)
        assertEquals(PendingStatus.Failed("Not sent yet"), left.state)
    }

    @Test
    fun aSignedOutAccountWritesNothingMore() {
        val outbox = outbox()
        outbox.close()
        outbox.sync(listOf(PendingMessage(clientId = "x", roomId = "r1", text = "Hi")))
        assertTrue(files().isEmpty())
    }

    @Test
    fun outOfSightALostConnectionGetsMoreTries() = runTest {
        val visible = MutableStateFlow(false)
        val told = mutableListOf<NotSent>()
        val sending = Sending(visible, onNotSent = { told += it })
        var tries = 0
        serve { rec -> if (++tries < 3) throw IOException("no route") else server.ok(rec, """{"ok":true,"seq":9}""") }
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false, sending = sending)
        repo.refresh()
        repo.sendMessage("r1", text = "Hi", clientId = "a").getOrThrow()
        assertEquals(3, tries)
        assertTrue(told.isEmpty())
        assertTrue(sending.now.value.isEmpty())

        // It gives up in the end, and says so.
        serve { throw IOException("no route") }
        assertTrue(repo.sendMessage("r1", text = "Again", clientId = "b").isFailure)
        assertEquals(listOf<NotSent>(NotSent.ToChat("r1")), told)

        // In view, the person decides.
        visible.value = true
        tries = 0
        serve { tries++; throw IOException("no route") }
        assertTrue(repo.sendMessage("r1", text = "Now", clientId = "c").isFailure)
        assertEquals(1, tries)
        assertEquals(1, told.size)
    }

    @Test
    fun aLostAnswerIsNoticedBeforeTryingAgain() = runTest {
        val repo = LiveApolloRepository(testClient(server), backgroundScope, autoStart = false, sending = Sending(MutableStateFlow(false)))
        var tries = 0
        serve {
            tries++
            state = AppState(rooms = listOf(room.copy(messages = listOf(Message(seq = 5, sender = "me", text = "Hi", created = ApolloTime(now), clientID = "a")))))
            throw IOException("timeout")
        }
        repo.refresh()
        repo.sendMessage("r1", text = "Hi", clientId = "a").getOrThrow()
        assertEquals(1, tries)
        assertTrue(repo.pendingMessages.value.isEmpty())
    }

    @Test
    @Config(application = ApolloApp::class, sdk = [35])
    fun theServiceLivesExactlyAsLongAsTheSend() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<ApolloApp>()
        val finish = CompletableDeferred<Unit>()
        val send = async(Dispatchers.Unconfined) { app.graph.sending.during(SendingItem("Sending a video", large = true)) { finish.await() } }
        assertEquals(SendingService::class.java.name, shadowOf(app as Application).nextStartedService.component!!.className)
        val service = Robolectric.buildService(SendingService::class.java, Intent()).create().startCommand(0, 1)
        ShadowLooper.idleMainLooper()
        val shown = shadowOf(service.get()).lastForegroundNotification
        assertEquals("Sending a video", shown.extras.getString("android.title"))
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        finish.complete(Unit)
        send.await()
        ShadowLooper.idleMainLooper()
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        service.destroy()
        Unit
    }

    @Test
    @Config(application = ApolloApp::class, sdk = [35])
    fun aFailureOutOfSightLeadsBackToTheChat() {
        val app = ApplicationProvider.getApplicationContext<ApolloApp>()
        shadowOf(app as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        SendingService.tellNotSent(app, NotSent.ToChat("r1"))
        SendingService.tellNotSent(app, NotSent.ToChat("r2"))
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(2, shown.size)
        val intents = shown.map { shadowOf(it.contentIntent).savedIntent }
        assertEquals(setOf("r1", "r2"), intents.mapTo(HashSet()) { it.getStringExtra(SendingService.EXTRA_CHAT) })
        assertEquals(MainActivity::class.java.name, intents.first().component!!.className)
    }

    @Test
    fun aStoryIsPostedWithoutItsEditor() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = StoryDraftStore(File(folder.root, "drafts"))
        val draft = StoryDraftFactory.textDraft("d1", "c1", "Hello", 0, 1, 0).also(store::save)
        val demo = DemoApolloRepository(CoroutineScope(SupervisorJob()).also { scopes += it })
        var answer = Result.failure<CreateStoryResponse>(IllegalStateException("Not now."))
        val repo = object : ApolloRepository by demo {
            override suspend fun createStory(options: CreateStoryOptions) = answer
        }
        fun post() {
            StoryPosts.start(context, repo, store, InMemoryStoryAudiencePreference(), PhoneVideoTools, draft) {}
            val end = System.nanoTime() + 5_000_000_000
            while (StoryPosts.isPosting("d1") && System.nanoTime() < end) {
                ShadowLooper.idleMainLooper()
                Thread.sleep(5)
            }
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        }
        post()
        val failed = StoryPosts.of("d1")
        assertEquals("Not now.", failed.error)
        assertFalse(failed.posting)
        // Kept, and found again after a restart.
        assertEquals("d1", StoryDraftStore(File(folder.root, "drafts")).unsent())
        assertNotNull(store.load("d1"))

        answer = Result.success(CreateStoryResponse(id = "s1", isPublic = false))
        post()
        assertTrue(StoryPosts.of("d1").posted)
        assertNull(store.unsent())
        assertNull(store.load("d1"))
        StoryPosts.forget("d1")
    }
}
