package dev.blahaj.apollo.ui.components

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.initials
import dev.blahaj.apollo.ui.settings.W5Providers
import dev.blahaj.apollo.ui.settings.w5Repo
import org.junit.Assert.assertEquals
import org.junit.Test

/** Minor 2: initials and avatars take one grapheme, never half a surrogate pair. */
class GraphemeTest : ScreenshotTest() {
    @Test
    fun initialsKeepEmojiAndZwjSequencesWhole() {
        assertEquals("😀S", initials("😀 Smith"))
        assertEquals("👩‍👩‍👧F", initials("👩‍👩‍👧 Family"))
        assertEquals("😀", initials("😀"))
        assertEquals("MO", initials("Mina Okafor"))
        assertEquals("", initials("   "))
    }

    @Test
    fun avatarShowsFirstGrapheme() {
        val repo = object : dev.blahaj.apollo.data.ApolloRepository by w5Repo() {
            override fun avatarModel(userId: String, revision: String?): Any? = null
        }
        compose.setContent {
            W5Providers(repo) {
                Avatar(userId = "u-emoji", name = "😀 Maya", size = 56.dp)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("😀").assertExists()
    }
}
