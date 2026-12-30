package dev.blahaj.apollo.ui.notes

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.SheetShotFrame
import dev.blahaj.apollo.ui.home.SheetShotFrame
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Test

class NotesScreenshotsTest : ScreenshotTest() {
    @Test
    fun noteView() = shot("note_view") {
        val repo = demoRepo()
        val state = repo.state.value!!
        val note = state.notes.first { it.id == "note-mina" }
        val owner = state.friends.first { it.id == note.owner }
        UiEnv(repo = repo) {
            SheetShotFrame(title = "Note", topInset = 220.dp) {
                NoteViewBody(
                    note = note,
                    owner = owner,
                    isOwn = false,
                    now = FIXED_NOW,
                    showScores = true,
                    voteScore = note.score,
                    vote = 0,
                )
            }
        }
    }

    @Test
    fun noteNew() = shot("note_new") {
        val repo = demoRepo()
        val me = repo.me.value!!
        UiEnv(repo = repo) {
            SheetShotFrame(
                title = "New note",
                topInset = 24.dp,
                action = {
                    Button(onClick = {}, enabled = false, modifier = Modifier.padding(end = 4.dp)) {
                        Text("Share")
                    }
                },
            ) {
                NoteNewBody(
                    me = me,
                    text = "",
                    onTextChange = {},
                    submitting = false,
                )
            }
        }
    }
}
