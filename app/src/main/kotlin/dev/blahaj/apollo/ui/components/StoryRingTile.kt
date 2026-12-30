package dev.blahaj.apollo.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.theme.LocalExtendedColors

enum class RingState { Unseen, Seen, None, Posting }

@Composable
fun StoryRingTile(
    label: String,
    imageUserId: String,
    state: RingState,
    note: String?,
    isMe: Boolean,
    onClick: () -> Unit,
    onNoteClick: (() -> Unit)? = null,
    onAdd: () -> Unit = {},
    modifier: Modifier = Modifier,
    revision: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = LocalExtendedColors.current
    val description = buildString {
        append(label)
        when (state) {
            RingState.Unseen -> append(", new story")
            RingState.Seen -> append(", story")
            RingState.Posting -> append(", posting story")
            RingState.None -> if (note != null) append(", note")
        }
        if (note != null && state != RingState.None) append(", note: $note")
        if (note != null && state == RingState.None) append(": $note")
    }
    Column(
        modifier = modifier.width(96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .zIndex(1f),
            contentAlignment = Alignment.TopStart,
        ) {
            if (note != null) {
                val base = Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(
                        Constraints(
                            minWidth = 0,
                            maxWidth = 104.dp.roundToPx(),
                            minHeight = 0,
                            maxHeight = Constraints.Infinity,
                        ),
                    )
                    val width = constraints.maxWidth
                    val x = if (placeable.width >= width) 0 else (width - placeable.width) / 2
                    val y = 6.dp.roundToPx()
                    layout(width, 40.dp.roundToPx()) {
                        placeable.placeRelative(x, y)
                    }
                }
                val noteModifier = if (onNoteClick != null) {
                    base
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = LocalIndication.current,
                            role = Role.Button,
                            onClick = onNoteClick,
                        )
                        .semantics { contentDescription = "Note: $note" }
                } else {
                    base
                }
                NoteBubble(text = note, modifier = noteModifier)
            }
        }
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.94f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "storyTileScale",
        )
        val imageRadius by animateDpAsState(
            targetValue = if (pressed) 36.dp else 28.dp,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "storyTileImageRadius",
        )
        val ringColor = if (state == RingState.Unseen) extended.storyUnseen else extended.storySeen
        val hasRing = state != RingState.None || isMe
        Box(
            modifier = Modifier
                .size(96.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(34.dp))
                    .then(
                        if (state == RingState.None && !isMe) {
                            Modifier
                        } else if (state == RingState.Posting) {
                            Modifier
                        } else if (hasRing) {
                            Modifier.border(3.dp, ringColor, RoundedCornerShape(34.dp))
                        } else {
                            Modifier
                        },
                    )
                    .padding(if (state == RingState.None && !isMe) 0.dp else 6.dp)
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onLongClickLabel = if (onLongClick != null) "Story options" else null,
                        onLongClick = onLongClick,
                        onClick = onClick,
                    )
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                val innerRadius = if (state == RingState.None && !isMe) 34.dp else imageRadius
                StoryTileImage(
                    userId = imageUserId,
                    name = label,
                    size = if (state == RingState.None && !isMe) 96.dp else 84.dp,
                    revision = revision,
                    shape = RoundedCornerShape(innerRadius),
                )
                if (state == RingState.Posting) {
                    CircularWavyProgressIndicator(modifier = Modifier.size(96.dp))
                }
            }
            if (isMe) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 12.dp, y = 12.dp)
                        .size(48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = LocalIndication.current,
                            role = Role.Button,
                            onClick = onAdd,
                        )
                        .semantics { contentDescription = "Add to story" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer)
                            .border(3.dp, scheme.surface, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(96.dp),
        )
    }
}

@Composable
private fun StoryTileImage(
    userId: String,
    name: String,
    size: Dp,
    revision: String?,
    shape: Shape,
) {
    val model = LocalRepo.current.avatarModel(userId, revision)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = firstLetter(name),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.titleLargeEmphasized,
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        }
    }
}
