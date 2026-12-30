package dev.blahaj.apollo.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryCard
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.CARD_HIDDEN
import dev.blahaj.apollo.data.CARD_LISTED
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.StoryThumbnail

data class StoryCardText(val title: String, val subtitle: String?)

/** The server drops the story's id from the card once the story is gone. */
val StoryCard.isGone: Boolean get() = id.isNullOrBlank()

fun storyCardText(card: StoryCard, mine: Boolean, toGroup: Boolean = false): StoryCardText {
    val audience = when (card.audience) {
        "public" -> "Public"
        "friends" -> "Friends only"
        else -> null
    }
    return when {
        card.isGone -> StoryCardText(
            "Story unavailable",
            when {
                card.isInvitation -> "Collaboration invitation"
                card.isReply -> "Story reply"
                else -> "Shared story"
            },
        )
        card.isReply -> StoryCardText(if (mine) "You replied to their story" else "Replied to your story", null)
        !card.isInvitation -> StoryCardText(if (mine) "You shared a story" else "Shared a story", audience)
        mine -> StoryCardText(if (toGroup) "You sent an invitation to collaborate" else "You invited them to collaborate", "Invitation sent")
        else -> StoryCardText(
            "Invited you to collaborate",
            when (card.status) {
                CARD_LISTED -> "On your profile"
                CARD_HIDDEN -> "Not on your profile"
                else -> audience
            },
        )
    }
}

/** What someone wrote along with a story. Without words of their own the server fills in a line that only repeats the card. */
fun storyCardNote(text: String?): String? = text?.trim()?.takeIf { it.isNotEmpty() && it !in CARD_LINES }

private val CARD_LINES = setOf("Shared a story", "Invited you to collaborate on a story")

/** Whether the invited person can put the story on their profile (true), take it off (false), or neither (null). */
fun invitationOffer(card: StoryCard, mine: Boolean, now: Long): Boolean? = when {
    mine || !card.isInvitation || card.isGone -> null
    card.expires?.let { it < now } == true -> null
    else -> card.status != CARD_LISTED
}

/** The story behind a card in message [seq]: usually already here, otherwise from the server, or from the profile of its [owner]. */
suspend fun findCardStory(repo: ApolloRepository, card: StoryCard, owner: String, seq: Long? = null): Story? {
    val id = card.id ?: return null
    fun List<Story>.match() = firstOrNull { it.id.equals(id, ignoreCase = true) }
    return repo.state.value?.stories.orEmpty().match()
        ?: repo.getStory(id, seq).getOrNull()
        ?: repo.getProfile(owner).getOrNull()?.let { (it.stories + it.pins).match() }
}

data class StoryCardUi(
    val card: StoryCard,
    val text: StoryCardText,
    /** Picture to show; null shows [previewText] or a play sign. */
    val model: Any? = null,
    /** Words of a story without a picture. */
    val previewText: String? = null,
    val offer: Boolean? = null,
    val answering: Boolean = false,
)

@Composable
fun StoryCardContent(ui: StoryCardUi, contentColor: Color, onAnswer: (Boolean) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StoryThumbnail(ui.model, ui.previewText, contentColor, if (ui.card.isGone) R.drawable.ic_visibility_off else R.drawable.ic_play_arrow_filled)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(ui.text.title, style = MaterialTheme.typography.titleMediumEmphasized, color = contentColor)
                ui.text.subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = contentColor.copy(alpha = 0.78f))
                }
            }
            if (!ui.card.isGone) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        ui.offer?.let { show ->
            Spacer(Modifier.height(12.dp))
            if (show) {
                Button(onClick = { onAnswer(true) }, enabled = !ui.answering, shapes = ButtonDefaults.shapes()) {
                    if (ui.answering) ButtonLoading() else Text("Show on my profile")
                }
            } else {
                OutlinedButton(onClick = { onAnswer(false) }, enabled = !ui.answering, shapes = ButtonDefaults.shapes()) {
                    if (ui.answering) ButtonLoading() else Text("Remove from profile")
                }
            }
        }
    }
}
