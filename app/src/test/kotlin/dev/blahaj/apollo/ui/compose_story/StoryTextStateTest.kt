package dev.blahaj.apollo.ui.compose_story

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.blahaj.apollo.client.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryTextStateTest {
    private val nib = UserProfile("u-nib", "Nib", "nib")

    @Test
    fun newTextBecomesALayerAtItsSide() {
        val text = StoryTextState(" Hi ", font = 2, align = 0, ink = 4).apply { plateWidth = 0.2f }
        val layer = StoryDraft("d").withText(text) { "text-1" }.layers.single()
        assertEquals("Hi", layer.text)
        assertEquals(listOf(2, 0, 4), listOf(layer.font, layer.align, layer.ink))
        assertEquals(0.155, layer.x, 0.001)
    }

    @Test
    fun editingChangesOnlyThatLayerAndKeepsItsPlace() {
        val placed = StoryLayer("a", LAYER_TEXT, text = "Old", x = 0.7, y = 0.2, scale = 2.0, rotation = 30.0)
        val other = StoryLayer("b", LAYER_TEXT, text = "Other")
        val draft = StoryDraft("d", layers = listOf(placed, other))
        val edited = draft.withText(StoryTextState("New", ink = 1, layerId = "a")) { error("no new layer") }
        assertEquals(listOf(placed.copy(text = "New", ink = 1), other), edited.layers)
    }

    @Test
    fun clearingTheWordsRemovesTheLayer() {
        val draft = StoryDraft("d", layers = listOf(StoryLayer("a", LAYER_TEXT, text = "Old")))
        assertTrue(draft.withText(StoryTextState("  ", layerId = "a")) { "x" }.layers.isEmpty())
        assertEquals(draft, draft.withText(StoryTextState("")) { "x" })
    }

    @Test
    fun mentionsReplaceWhatWasTypedAfterTheAt() {
        val text = StoryTextState()
        text.update(TextFieldValue("Hi @ni there", TextRange(6)))
        assertEquals("ni", text.mentionQuery)
        assertEquals(listOf(nib), text.matches(listOf(nib, UserProfile("u-2", "Cat", "cat"))))
        text.insertMention(nib)
        assertEquals("Hi @nib  there", text.value.text)
        assertEquals(8, text.value.selection.start)
        assertNull(text.mentionQuery)
    }

    @Test
    fun textStopsAtTheLimit() {
        val text = StoryTextState()
        text.update(TextFieldValue("a".repeat(400), TextRange(400)))
        assertEquals(STORY_TEXT_LIMIT, text.value.text.length)
    }

    @Test
    fun draggingATurnedLayerFollowsTheFinger() {
        // Turned a quarter and doubled in size: moving right on screen is measured as half as far, upwards.
        val moved = Offset(0f, -5f).toScreen(scale = 2.0, rotationDegrees = 90.0)
        assertEquals(10f, moved.x, 0.01f)
        assertEquals(0f, moved.y, 0.01f)
    }
}
