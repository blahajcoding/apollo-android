package dev.blahaj.apollo.ui.compose_story

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.blahaj.apollo.client.UserProfile

/** Story text while it is being typed: the words and how they look. Shared by new text stories and text on a photo. */
@Stable
class StoryTextState(text: String = "", font: Int = 0, align: Int = 1, ink: Int = 0, backdrop: Int = BACKDROP_NONE, val layerId: String? = null) {
    var value by mutableStateOf(TextFieldValue(text, TextRange(text.length)))
        private set
    var font by mutableIntStateOf(font)
    var align by mutableIntStateOf(align)
    var ink by mutableIntStateOf(ink)
    var backdrop by mutableIntStateOf(backdrop)

    /** Width of the text with its plate, as a fraction of the story. */
    var plateWidth = 0f

    /** What follows the @ at the cursor, or null when no mention is being typed. */
    val mentionQuery: String?
        get() {
            val before = value.text.take(value.selection.min.coerceIn(0, value.text.length))
            val at = before.lastIndexOf('@')
            if (at < 0) return null
            return before.substring(at + 1).takeIf { word -> word.none { it.isWhitespace() } }
        }

    fun matches(friends: List<UserProfile>): List<UserProfile> {
        val query = mentionQuery ?: return emptyList()
        return friends.filter { it.username.contains(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true) }
    }

    fun update(next: TextFieldValue) {
        value = if (next.text.length > STORY_TEXT_LIMIT) {
            next.copy(
                text = next.text.take(STORY_TEXT_LIMIT),
                selection = TextRange(next.selection.start.coerceAtMost(STORY_TEXT_LIMIT), next.selection.end.coerceAtMost(STORY_TEXT_LIMIT)),
            )
        } else {
            next
        }
    }

    private fun replace(from: Int, to: Int, with: String) {
        val updated = value.text.replaceRange(from, to, with)
        update(TextFieldValue(updated, TextRange(from + with.length)))
    }

    fun insertAt() = replace(value.selection.min, value.selection.max, "@")

    fun insertMention(person: UserProfile) {
        val cursor = value.selection.min.coerceIn(0, value.text.length)
        val at = value.text.take(cursor).lastIndexOf('@')
        replace(if (at >= 0) at else cursor, cursor, "@${person.username} ")
    }

    companion object {
        val Saver = Saver<StoryTextState, List<Any?>>(
            save = { listOf(it.value.text, it.font, it.align, it.ink, it.backdrop, it.layerId) },
            restore = { StoryTextState(it[0] as String, it[1] as Int, it[2] as Int, it[3] as Int, it[4] as Int, it[5] as String?) },
        )
    }
}

/** Space kept beside text that is aligned to a side, as a fraction of the story's width. */
private const val SIDE_MARGIN = 0.055f

/** Where the middle of the text goes so that it sits at the side it is aligned to. */
fun alignedCenter(align: Int, plateWidth: Float): Double = when (align) {
    0 -> (SIDE_MARGIN + plateWidth / 2f).coerceAtMost(0.5f).toDouble()
    2 -> (1f - SIDE_MARGIN - plateWidth / 2f).coerceAtLeast(0.5f).toDouble()
    else -> 0.5
}

/** Puts finished text into the story: a new layer, a changed one, or none when the words were removed. */
fun StoryDraft.withText(edited: StoryTextState, newId: () -> String): StoryDraft {
    val text = edited.value.text.trim()
    val old = layers.firstOrNull { it.id == edited.layerId }
    if (text.isEmpty()) return if (old == null) this else copy(layers = layers - old)
    val x = if (old != null && old.align == edited.align) old.x else alignedCenter(edited.align, edited.plateWidth)
    val layer = (old ?: StoryLayer(id = newId(), kind = LAYER_TEXT)).copy(
        text = text,
        x = x,
        font = edited.font,
        align = edited.align,
        ink = edited.ink,
        backdrop = edited.backdrop,
    )
    return copy(layers = if (old == null) layers + layer else layers.map { if (it.id == old.id) layer else it })
}
