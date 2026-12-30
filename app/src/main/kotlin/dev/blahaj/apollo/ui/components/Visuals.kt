package dev.blahaj.apollo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import coil3.compose.AsyncImage
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.emberBrush
import kotlin.math.abs

@Composable
fun EmberBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier = modifier.drawBehind {
            drawRect(brush = emberBrush(size.width, size.height))
        },
        content = content,
    )
}

@Composable
fun EventCover(event: MeetupEvent, modifier: Modifier = Modifier) {
    val model = LocalRepo.current.eventModel(event)
    var failed by remember(model) { mutableStateOf(false) }
    Box(modifier = modifier) {
        if (model != null && !failed) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.matchParentSize(),
            )
        } else {
            GeneratedEventCover(event.id)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GeneratedEventCover(id: String) {
    val scheme = MaterialTheme.colorScheme
    val shapes: List<RoundedPolygon> = listOf(
        MaterialShapes.Sunny,
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Clover8Leaf,
        MaterialShapes.Flower,
        MaterialShapes.SoftBurst,
        MaterialShapes.Pentagon,
    )
    val index = abs(id.hashCode()) % shapes.size
    val shape = shapes[index].toShape()
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.tertiaryContainer)
            .clipToBounds(),
    ) {
        val span = maxWidth * 1.4f
        Box(
            modifier = Modifier
                .size(span)
                .offset(x = span * 0.22f, y = (-span * 0.18f))
                .align(Alignment.TopEnd)
                .clip(shape)
                .background(scheme.tertiary),
        )
    }
}

@Composable
fun StoryThumb(
    story: Story,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val model = LocalRepo.current.storyModel(story)
    val shape = RoundedCornerShape(20.dp)
    val scheme = MaterialTheme.colorScheme
    val pollQuestion = story.poll?.question
    val description = story.text?.takeIf { it.isNotBlank() }
        ?: pollQuestion?.takeIf { it.isNotBlank() }
        ?: "Story"
    Box(
        modifier = modifier
            .size(width = 120.dp, height = 156.dp)
            .clip(shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            EmberBackground(modifier = Modifier.fillMaxSize()) {
                val text = story.text
                if (!text.isNullOrBlank()) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmallEmphasized,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        // The poll's question takes the lower part.
                        maxLines = if (pollQuestion.isNullOrBlank()) 4 else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(if (pollQuestion.isNullOrBlank()) Alignment.Center else Alignment.TopCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
        if (!pollQuestion.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 8.dp, end = 8.dp, bottom = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MediaColors.textPlate)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(
                    text = pollQuestion,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(MediaColors.control),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (story.public) R.drawable.ic_public else R.drawable.ic_lock),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
