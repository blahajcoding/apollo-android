package dev.blahaj.apollo.ui.chat

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.FakeNavigator
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PRIYA = "room-priya"

private class FakeRecorder(private val works: Boolean = true) : VoiceRecorder {
    val calls = mutableListOf<String>()
    override suspend fun start(): Boolean = works.also { calls += "start" }
    override fun level() = 0.6f
    override suspend fun stop(): ByteArray? {
        calls += "stop"
        return byteArrayOf(1, 2, 3)
    }
    override fun cancel() {
        calls += "cancel"
    }
}

private class FakePlayer : VoicePlayer {
    val calls = mutableListOf<String>()
    override var listener: VoicePlayer.Listener? = null
    override var positionMs = 0L
    override fun open(audio: ByteArray) {
        calls += "open ${audio.size}"
        listener?.onReady(4_000)
        listener?.onPlaying(true)
    }
    override fun play() {
        calls += "play"
        listener?.onPlaying(true)
    }
    override fun pause() {
        calls += "pause"
        listener?.onPlaying(false)
    }
    override fun seekTo(positionMs: Long) {
        calls += "seek $positionMs"
        this.positionMs = positionMs
    }
    override fun release() {
        calls += "release"
    }
}

private class FakeTools(var allowed: Boolean = true) : VoiceTools {
    val recorders = mutableListOf<FakeRecorder>()
    val player = FakePlayer()
    override fun recorder(context: Context) = FakeRecorder().also { recorders += it }
    override fun player(context: Context) = player
    override fun mayRecord(context: Context) = allowed
}

class VoiceTest : ScreenshotTest() {
    private val clips = mutableListOf<VoiceClip>()
    private val problems = mutableListOf<String>()

    private fun TestScope.recording(recorder: FakeRecorder) =
        VoiceRecording(this, { recorder }, onProblem = { problems += it }, now = { currentTime }, onSend = { clips += it })

    @Test
    fun lettingGoSendsAndPullingAwayDoesNot() = runTest {
        val recorder = FakeRecorder()
        val recording = recording(recorder)
        recording.press()
        advanceTimeBy(2_000)
        assertEquals(RecordingPhase.Holding, recording.phase)
        assertTrue(recording.levels.isNotEmpty())
        recording.release()
        assertEquals(RecordingPhase.Idle, recording.phase)
        runCurrent()
        assertEquals(1.98, clips.single().seconds, 0.07)
        assertEquals(listOf("start", "stop"), recorder.calls)

        val second = FakeRecorder()
        val other = recording(second)
        other.press()
        advanceTimeBy(1_000)
        other.drag(away = true)
        assertEquals(RecordingPhase.Cancelling, other.phase)
        other.drag(away = false)
        other.drag(away = true)
        other.release()
        runCurrent()
        assertEquals(1, clips.size)
        assertEquals(listOf("start", "cancel"), second.calls)
    }

    @Test
    fun aTapRecordsWithoutHoldingUntilTheLimit() = runTest {
        val recorder = FakeRecorder()
        val recording = recording(recorder)
        recording.press()
        advanceTimeBy(100)
        recording.release()
        assertEquals(RecordingPhase.HandsFree, recording.phase)
        advanceTimeBy(90_000)
        assertEquals(60_000, recording.elapsedMs)
        assertEquals(listOf("start", "stop"), recorder.calls)
        assertTrue(clips.isEmpty())
        recording.send()
        runCurrent()
        assertEquals(60.0, clips.single().seconds, 0.0)
        assertEquals(listOf("start", "stop"), recorder.calls)
    }

    @Test
    fun goingOutOfSightKeepsWhatThereIsAndProblemsAreSaid() = runTest {
        val recorder = FakeRecorder()
        val recording = recording(recorder)
        recording.interrupt()
        assertEquals(RecordingPhase.Idle, recording.phase)
        recording.press()
        advanceTimeBy(3_000)
        recording.interrupt()
        advanceTimeBy(3_000)
        assertEquals(RecordingPhase.HandsFree, recording.phase)
        recording.send()
        runCurrent()
        assertEquals(3.0, clips.single().seconds, 0.07)

        recording.press()
        recording.handsFree()
        recording.send()
        runCurrent()
        assertEquals(1, clips.size)
        assertTrue(problems.single().contains("too short"))

        val broken = recording(FakeRecorder(works = false))
        broken.press()
        runCurrent()
        assertEquals(RecordingPhase.Idle, broken.phase)
        assertTrue(problems.last().contains("microphone"))
    }

    @Test
    fun oneMessagePlaysAtATimeAndIsDownloadedOnce() = runTest {
        val player = FakePlayer()
        val asked = mutableListOf<Long>()
        val playback = VoicePlayback(backgroundScope, { player }, load = { seq ->
            asked += seq
            if (seq == 9L) Result.failure(IllegalStateException("Gone.")) else Result.success(ByteArray(seq.toInt()))
        }, onProblem = { problems += it })
        val one = VoiceSource("m-1", 1)
        val two = VoiceSource("m-2", 2)
        playback.toggle(one)
        assertTrue(playback.loading)
        runCurrent()
        assertTrue(playback.playing && !playback.loading)
        player.positionMs = 1_000
        advanceTimeBy(60)
        assertEquals(0.25f, playback.progress(), 0.01f)
        playback.seek(two, 0.5f)
        playback.seek(one, 0.5f)
        assertEquals("seek 2000", player.calls.last())
        playback.toggle(one)
        assertTrue(!playback.playing)
        assertEquals("m-1", playback.key)
        playback.toggle(two)
        runCurrent()
        assertEquals("m-2", playback.key)
        playback.onEnded()
        assertNull(playback.key)
        playback.toggle(one)
        runCurrent()
        assertEquals(listOf(1L, 2L), asked)
        playback.toggle(VoiceSource("m-9", 9))
        runCurrent()
        assertNull(playback.key)
        assertEquals("Gone.", problems.single())
    }

    private fun openChat(repo: ApolloRepository, tools: FakeTools) {
        compose.setContent {
            CompositionLocalProvider(LocalVoiceTools provides tools) {
                UiEnv(repo = repo, navigator = FakeNavigator()) { ChatScreen(PRIYA) }
            }
        }
        compose.waitForIdle()
    }

    private fun ApolloRepository.voices() = state.value!!.rooms.first { it.id == PRIYA }.messages.filter { it.voiceDuration != null }

    @Test
    fun holdingTheButtonInAChatSendsAVoiceMessageThatPlays() {
        val repo = demoRepo()
        val tools = FakeTools()
        openChat(repo, tools)
        val button = compose.onNodeWithContentDescription("Record a voice message", useUnmergedTree = true)
        button.performTouchInput { down(center) }
        compose.onNodeWithText("Release to send").assertExists()
        Thread.sleep(700)
        compose.mainClock.advanceTimeBy(700)
        button.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(-150.dp.toPx(), 0f)) }
        compose.onNodeWithText("Release to cancel").assertExists()
        button.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(150.dp.toPx(), 0f)) }
        compose.onNodeWithText("Release to send").assertExists()
        button.performTouchInput { up() }
        compose.waitUntil(5_000) { repo.voices().size == 1 }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Play voice message").performClick()
        compose.waitUntil(5_000) { "open 3" in tools.player.calls }
        compose.onNodeWithContentDescription("Pause voice message").performClick()
        compose.onNodeWithContentDescription("Play voice message").assertExists()

        // Nothing to copy or edit in a sound.
        compose.onAllNodes(hasContentDescription("Voice message", substring = true)).onLast().performTouchInput { longClick(androidx.compose.ui.geometry.Offset(4f, 4f)) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Unsend").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Copy").assertDoesNotExist()
        compose.onNodeWithText("Edit").assertDoesNotExist()
    }

    @Test
    fun aTappedRecordingIsClosedOrSent() {
        val repo = demoRepo()
        val tools = FakeTools()
        openChat(repo, tools)
        fun tap() = compose.onNodeWithContentDescription("Record a voice message", useUnmergedTree = true).performClick()
        tap()
        compose.onNodeWithContentDescription("Cancel recording").performClick()
        compose.onNodeWithContentDescription("Cancel recording").assertDoesNotExist()
        assertEquals("cancel", tools.recorders.single().calls.last())
        assertTrue(repo.voices().isEmpty())
        tap()
        Thread.sleep(700)
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithContentDescription("Send voice message").performClick()
        compose.waitUntil(5_000) { repo.voices().size == 1 }
    }

    @Test
    fun withoutPermissionNothingIsRecorded() {
        val tools = FakeTools(allowed = false)
        openChat(demoRepo(), tools)
        compose.onNodeWithContentDescription("Record a voice message", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertTrue(tools.recorders.isEmpty())
        compose.onNodeWithContentDescription("Cancel recording").assertDoesNotExist()
    }

    @Composable
    private fun Bar(phase: RecordingPhase) {
        val scope: CoroutineScope = rememberCoroutineScope()
        val recording = remember {
            VoiceRecording(scope, { FakeRecorder() }, now = { 0 }, onSend = {}).apply {
                press()
                if (phase == RecordingPhase.HandsFree) handsFree() else drag(phase == RecordingPhase.Cancelling)
                levels.addAll(List(40) { (it * 7 % 10) / 10f })
            }
        }
        VoiceRecordingBar(recording, Modifier.fillMaxWidth().height(56.dp))
    }

    @Test
    fun recordingBars() = shot("chat_recording") {
        UiEnv(repo = demoRepo()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (phase in listOf(RecordingPhase.Holding, RecordingPhase.Cancelling, RecordingPhase.HandsFree)) Bar(phase)
            }
        }
    }

    @Test
    fun voiceMessagesInAChat() = shot("chat_voice") {
        val repo = demoRepo()
        runBlocking { repo.sendVoice(PRIYA, byteArrayOf(1), 6.6) }
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == PRIYA }
        val mine = room.messages.last()
        val theirs = mine.copy(seq = mine.seq + 1, sender = room.members.first { it.id != repo.me.value!!.id }.id, voiceDuration = 41.0, created = ApolloTime(FIXED_NOW))
        val scope = rememberCoroutineScope()
        val playback = remember {
            VoicePlayback(scope, { FakePlayer().apply { positionMs = 1_800 } }, load = { Result.success(ByteArray(1)) }).apply { toggle(VoiceSource("m-${mine.seq}", mine.seq)) }
        }
        UiEnv(repo = repo) {
            CompositionLocalProvider(LocalVoicePlayback provides playback) {
                ChatContent(
                    room, repo.me.value!!, state.friends, room.messages + theirs, emptyList(), now = FIXED_NOW,
                    voice = VoiceInput(VoiceRecording(scope, { FakeRecorder() }, onSend = {}), { true }, {}),
                )
            }
        }
    }
}
