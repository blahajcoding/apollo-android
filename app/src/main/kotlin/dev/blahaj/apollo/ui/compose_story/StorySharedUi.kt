package dev.blahaj.apollo.ui.compose_story

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.StoryInks
import kotlin.math.roundToInt

fun Modifier.placeCenter(centerX: Float, centerY: Float, mayOutgrowParent: Boolean = false): Modifier = this.layout { measurable, constraints ->
    val placeable = measurable.measure(if (mayOutgrowParent) Constraints() else constraints)
    // Reporting more than the parent allows would move it off its centre.
    layout(constraints.constrainWidth(placeable.width), constraints.constrainHeight(placeable.height)) {
        placeable.place((centerX - placeable.width / 2f).roundToInt(), (centerY - placeable.height / 2f).roundToInt())
    }
}

@Composable
fun Modifier.centerAt(x: Dp, y: Dp): Modifier {
    val density = LocalDensity.current
    val cx = with(density) { x.toPx() }
    val cy = with(density) { y.toPx() }
    return this.placeCenter(cx, cy)
}

/** Poll sticker shared by the editor canvas and the story viewer; never baked into the photo. */
@Composable
fun PollCard(
    question: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    choice: Int? = null,
    counts: List<Int>? = null,
    closed: Boolean = false,
    canVote: Boolean = false,
    isOwn: Boolean = false,
    voting: Boolean = false,
    onVote: (Int) -> Unit = {},
    cardWidth: Dp? = null,
) {
    val showResults = counts != null && (isOwn || choice != null)
    val percentages = if (showResults) {
        val total = counts!!.sumOf { it.coerceAtLeast(0) }
        List(options.size) { index ->
            val value = counts.getOrElse(index) { 0 }.coerceAtLeast(0)
            if (total <= 0) 0 else (value * 100f / total).roundToInt()
        }
    } else {
        null
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .then(if (cardWidth != null) Modifier.width(cardWidth) else Modifier.fillMaxWidth())
            .testTag("story_poll_card")
            .clip(shape)
            .background(MediaColors.textPlate)
            .padding(12.dp),
    ) {
        Text(
            text = question,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = Color.White,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(8.dp))
        options.forEachIndexed { index, option ->
            val selected = choice == index
            val percent = percentages?.getOrNull(index) ?: 0
            val interactive = canVote && !closed && !voting && choice == null
            val description = buildString {
                append(option)
                if (showResults) append(", $percent percent")
                if (selected) append(", your vote")
                if (closed) append(", poll closed")
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MediaColors.pollOption)
                    .clickable(
                        enabled = interactive,
                        role = Role.Button,
                        onClick = { onVote(index) },
                    )
                    .semantics { contentDescription = description },
            ) {
                if (showResults && percentages != null) {
                    val fraction by animateFloatAsState(
                        targetValue = percent / 100f,
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        label = "pollFill",
                    )
                    Box(modifier = Modifier.matchParentSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction)
                                .background(MediaColors.pollFill),
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = option,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (showResults && percentages != null) {
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = Color.White,
                        )
                    }
                }
            }
        }
        val footer = when {
            closed -> "Poll closed"
            counts != null && (isOwn || choice != null) -> "${counts.sumOf { it.coerceAtLeast(0) }} votes"
            else -> null
        }
        if (footer != null) {
            Spacer(Modifier.size(4.dp))
            Text(
                text = footer,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.86f),
            )
        }
    }
}

@Composable
fun StoryInkColor(ink: Int): Color = StoryInks.getOrElse(ink.coerceIn(StoryInks.indices)) { StoryInks.first() }.second
