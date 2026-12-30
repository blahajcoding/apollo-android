package dev.blahaj.apollo.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.PendingMessage
import dev.blahaj.apollo.data.PendingStatus
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Test

class ChatScreenshotTest : ScreenshotTest() {
    @Test
    fun chat() = shot("chat") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == "room-mina" }
        UiEnv(repo = repo) {
            ChatContent(
                room = room,
                me = repo.me.value!!,
                friends = state.friends,
                messages = room.messages,
                pending = emptyList(),
                sync = SyncStatus.Idle,
                now = FIXED_NOW,
                isDemo = true,
            )
        }
    }

    @Test
    fun chatAttachMenu() = shot("chat_attach_menu") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == "room-mina" }
        UiEnv(repo = repo) {
            Box(modifier = Modifier.fillMaxSize()) {
                ChatContent(
                    room = room,
                    me = repo.me.value!!,
                    friends = state.friends,
                    messages = room.messages,
                    pending = emptyList(),
                    now = FIXED_NOW,
                    isDemo = true,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 88.dp),
                ) {
                    ChatAttachMenuPanel(onPhoto = {}, onGif = {}, onPlanEvent = {})
                }
            }
        }
    }

    @Test
    fun chatLongPress() = shot("chat_long_press") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == "room-mina" }
        val lastSeq = room.messages.maxOf { it.seq }
        UiEnv(repo = repo) {
            ChatContent(
                room = room,
                me = repo.me.value!!,
                friends = state.friends,
                messages = room.messages,
                pending = emptyList(),
                now = FIXED_NOW,
                isDemo = true,
                ui = ChatUiState(selectedSeq = lastSeq),
            )
        }
    }

    @Test
    fun chatReply() = shot("chat_reply") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == "room-mina" }
        val firstSeq = room.messages.minOf { it.seq }
        UiEnv(repo = repo) {
            ChatContent(
                room = room,
                me = repo.me.value!!,
                friends = state.friends,
                messages = room.messages,
                pending = emptyList(),
                now = FIXED_NOW,
                isDemo = true,
                ui = ChatUiState(replyToSeq = firstSeq, input = "Saturday works!"),
            )
        }
    }

    @Test
    fun chatFailedSend() = shot("chat_failed_send") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == "room-mina" }
        val pending = PendingMessage(
            clientId = "failed-1",
            roomId = room.id,
            text = "See you at 10",
            createdAt = FIXED_NOW - 30,
            state = PendingStatus.Failed("No connection"),
        )
        UiEnv(repo = repo) {
            ChatContent(
                room = room,
                me = repo.me.value!!,
                friends = state.friends,
                messages = room.messages,
                pending = listOf(pending),
                now = FIXED_NOW,
                isDemo = true,
            )
        }
    }

    @Test
    fun chatEmpty() = shot("chat_empty") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val room = state.rooms.first { it.id == "room-suki" }.copy(
            messages = emptyList(),
            unread = false,
            typing = emptyList(),
        )
        UiEnv(repo = repo) {
            ChatContent(
                room = room,
                me = repo.me.value!!,
                friends = state.friends,
                messages = emptyList(),
                pending = emptyList(),
                now = FIXED_NOW,
                isDemo = true,
            )
        }
    }
}
