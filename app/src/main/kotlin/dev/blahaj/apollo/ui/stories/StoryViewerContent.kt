@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.blahaj.apollo.ui.stories

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.snap
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.asPainter
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.relativeTime
import dev.blahaj.apollo.ui.compose_story.POLL_WIDTH_FRACTION
import dev.blahaj.apollo.ui.compose_story.PollCard
import dev.blahaj.apollo.ui.compose_story.centerAt
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.FadingImage
import dev.blahaj.apollo.ui.components.cachedImage
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.NameWithBadge
import dev.blahaj.apollo.ui.theme.EmberStops
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.emberBrush
import dev.blahaj.apollo.ui.theme.reducedMotion

sealed interface StoryMediaUi {
    data object Background : StoryMediaUi
    data object Loading : StoryMediaUi
    data object Error : StoryMediaUi
    data class Photo(val model: Any?, val ready: Boolean) : StoryMediaUi
    data class Video(val url: String) : StoryMediaUi
}

data class PollUi(
    val question: String,
    val options: List<String>,
    val x: Double,
    val y: Double,
    val scale: Double,
    val rotation: Double,
    val closed: Boolean = false,
    val choice: Int? = null,
    val counts: List<Int>? = null,
    val voting: Boolean = false,
    val checkingResults: Boolean = false,
)

data class StoryVideoUi(
    val url: String,
    val active: Boolean,
    val paused: Boolean,
    val muted: Boolean,
    val modifier: Modifier = Modifier,
    val onReady: () -> Unit = {},
    val onDuration: (Long) -> Unit = {},
    val onPosition: (Long) -> Unit = {},
    val onEnded: () -> Unit = {},
    val onError: (String) -> Unit = {},
)

@Composable
fun defaultStoryVideoPlayer(ui: StoryVideoUi) {
    StoryVideoPlayer(
        url = ui.url,
        active = ui.active,
        paused = ui.paused,
        muted = ui.muted,
        modifier = ui.modifier,
        onReady = ui.onReady,
        onDuration = ui.onDuration,
        onPosition = ui.onPosition,
        onEnded = ui.onEnded,
        onError = ui.onError,
    )
}

data class SongChipUi(
    val title: String? = null,
    val artist: String? = null,
    val url: String? = null,
    val audioClip: Boolean = false,
    val loading: Boolean = false,
)

data class StoryViewerState(
    val queue: StoryQueue,
    val author: UserProfile?,
    val meId: String?,
    val isOwn: Boolean,
    val canMessage: Boolean,
    val progress: Float,
    val media: StoryMediaUi,
    val poster: Any? = null,
    val song: SongChipUi? = null,
    val poll: PollUi? = null,
    val isDemo: Boolean = false,
    val chromeVisible: Boolean = true,
    val video: Boolean = false,
    val audioMuted: Boolean = false,
    val paused: Boolean = false,
    val appActive: Boolean = true,
    val effectivePublic: Boolean = false,
    val nowSeconds: Long = 0L,
)

class StoryViewerCallbacks(
    val onNext: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNextPerson: () -> Unit = {},
    val onPreviousPerson: () -> Unit = {},
    val onDismiss: () -> Unit = {},
    val onHoldChange: (Boolean) -> Unit = {},
    val onVote: (Int) -> Unit = {},
    val onOpenMenu: () -> Unit = {},
    val onOpenSong: (String) -> Unit = {},
    val onReply: () -> Unit = {},
    val onOpenAuthor: () -> Unit = {},
    val onOpenOriginal: () -> Unit = {},
    val onUpvote: () -> Unit = {},
    val onDownvote: () -> Unit = {},
    val onToggleMute: () -> Unit = {},
    val onRetryMedia: () -> Unit = {},
    val onMediaReady: () -> Unit = {},
    val onMediaError: () -> Unit = {},
    val onVideoReady: () -> Unit = {},
    val onVideoDuration: (Long) -> Unit = {},
    val onVideoPosition: (Long) -> Unit = {},
    val onVideoEnded: () -> Unit = {},
    val onVideoError: (String) -> Unit = {},
)

/** Pure story viewer: renders chrome, media, poll and text for a given [StoryViewerState]. */
@Composable
fun StoryViewerContent(
    state: StoryViewerState,
    callbacks: StoryViewerCallbacks = StoryViewerCallbacks(),
    modifier: Modifier = Modifier,
    menu: (@Composable () -> Unit)? = null,
    videoPlayer: @Composable (StoryVideoUi) -> Unit = { defaultStoryVideoPlayer(it) },
) {
    val queue = state.queue
    val group = queue.currentGroup ?: return
    val story = queue.currentStory ?: return
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val reduced = reducedMotion()
    val motion = MaterialTheme.motionScheme
    var dragX by remember(story.id) { mutableFloatStateOf(0f) }
    var dragY by remember(story.id) { mutableFloatStateOf(0f) }
    var dragging by remember(story.id) { mutableStateOf(false) }
    val canGoNextPerson = queue.nextPerson() != null
    val canGoPrevPerson = queue.previousPerson() != null
    val visualDragX = when {
        reduced -> 0f
        dragX < 0f -> dragX * if (if (rtl) canGoPrevPerson else canGoNextPerson) 0.42f else 0.12f
        dragX > 0f -> dragX * if (if (rtl) canGoNextPerson else canGoPrevPerson) 0.42f else 0.12f
        else -> 0f
    }
    val animatedDragX by animateFloatAsState(
        targetValue = if (dragging) visualDragX else 0f,
        animationSpec = if (reduced || dragging) snap() else motion.fastSpatialSpec(),
        label = "storyDragX",
    )
    val dismissProgress = (dragY.coerceAtLeast(0f) / 600f).coerceIn(0f, 1f)
    val horizontalProgress = (kotlin.math.abs(animatedDragX) / 600f).coerceIn(0f, 1f)
    val dragScale = (1f - 0.15f * dismissProgress) * (1f - 0.04f * horizontalProgress)
    val chromeAlpha by animateFloatAsState(
        targetValue = if (state.chromeVisible) 1f else 0f,
        animationSpec = if (reduced) snap() else motion.defaultEffectsSpec(),
        label = "storyChrome",
    )

    // Track navigation direction so taps and swipes transition in the direction of movement.
    var prevPosition by remember { mutableStateOf(queue.groupIndex to queue.storyIndex) }
    var transitionDir by remember { mutableStateOf(1) }
    val currentPosition = queue.groupIndex to queue.storyIndex
    if (currentPosition != prevPosition) {
        val forward = currentPosition.first > prevPosition.first ||
            (currentPosition.first == prevPosition.first && currentPosition.second >= prevPosition.second)
        transitionDir = if (forward) (if (rtl) -1 else 1) else (if (rtl) 1 else -1)
        prevPosition = currentPosition
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .graphicsLayer {
                translationX = animatedDragX
                translationY = dragY
                scaleX = dragScale
                scaleY = dragScale
                transformOrigin = TransformOrigin.Center
            }
            .pointerInput(story.id, rtl) {
                detectTapGestures(
                    onPress = {
                        callbacks.onHoldChange(true)
                        tryAwaitRelease()
                        callbacks.onHoldChange(false)
                    },
                    onTap = { offset ->
                        when (storyTapZone(offset.x, size.width.toFloat(), rtl)) {
                            StoryTapZone.Next -> callbacks.onNext()
                            StoryTapZone.Previous -> callbacks.onPrevious()
                        }
                    },
                )
            }
            .pointerInput(story.id, rtl) {
                var axis = 0
                detectDragGestures(
                    onDragStart = {
                        axis = 0
                        dragX = 0f
                        dragY = 0f
                        dragging = true
                        callbacks.onHoldChange(true)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        if (axis == 0) {
                            axis = if (kotlin.math.abs(amount.x) > kotlin.math.abs(amount.y)) 1 else 2
                        }
                        if (axis == 1) dragX += amount.x else dragY += amount.y
                    },
                    onDragEnd = {
                        dragging = false
                        callbacks.onHoldChange(false)
                        if (axis == 1) {
                            val threshold = size.width * 0.18f
                            if (dragX < -threshold) {
                                if (rtl) callbacks.onPreviousPerson() else callbacks.onNextPerson()
                            } else if (dragX > threshold) {
                                if (rtl) callbacks.onNextPerson() else callbacks.onPreviousPerson()
                            }
                        } else if (axis == 2 && dragY > size.height * 0.12f) {
                            callbacks.onDismiss()
                        }
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragCancel = {
                        dragging = false
                        callbacks.onHoldChange(false)
                        dragX = 0f
                        dragY = 0f
                    },
                )
            },
    ) {
        val cornerRadius = RoundedCornerShape((28f + 20f * dismissProgress).dp)
        AnimatedContent(
            targetState = story,
            contentKey = { it.id },
            transitionSpec = {
                if (reduced) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val dir = transitionDir
                    (fadeIn(motion.fastEffectsSpec()) + slideInHorizontally(motion.defaultSpatialSpec()) { dir * (it / 8) }) togetherWith
                        (fadeOut(motion.fastEffectsSpec()) + slideOutHorizontally(motion.defaultSpatialSpec()) { -dir * (it / 10) })
                }
            },
            label = "storyMediaTransition",
            modifier = Modifier.fillMaxSize(),
        ) { targetStory ->
            val isEmber = targetStory.image == null && !targetStory.video
            if (isEmber) {
                EmberBackdrop(targetStory, topText = state.poll != null, modifier = Modifier.fillMaxSize())
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .aspectRatio(9f / 16f)
                            .clip(cornerRadius)
                            .background(Color.Black),
                    ) {
                        MediaLayer(
                            state = state,
                            story = targetStory,
                            callbacks = callbacks,
                            modifier = Modifier.fillMaxSize(),
                            frameWidth = maxWidth,
                            frameHeight = maxHeight,
                            cornerRadius = cornerRadius,
                            blurred = state.media is StoryMediaUi.Loading || state.media is StoryMediaUi.Error,
                            videoPlayer = videoPlayer,
                        )
                    }
                }
            }
        }

        // Scrims.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .align(Alignment.TopCenter)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            listOf(MediaColors.scrimTop, MediaColors.scrimTop.copy(alpha = 0f)),
                        ),
                    )
                },
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.BottomCenter)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            listOf(MediaColors.scrimBottom.copy(alpha = 0f), MediaColors.scrimBottom),
                        ),
                    )
                },
        )

        // Poll sticker positioned in the 9:16 frame coordinates.
        if (state.poll != null) {
            PollOverlay(
                poll = state.poll,
                isOwn = state.isOwn,
                onVote = callbacks.onVote,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Top chrome: segments, then demo / music chip / pill actions.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .graphicsLayer { alpha = chromeAlpha }
                .padding(top = 8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                group.stories.forEachIndexed { index, _ ->
                    val fraction = when {
                        index < queue.storyIndex -> 1f
                        index == queue.storyIndex -> state.progress.coerceIn(0f, 1f)
                        else -> 0f
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MediaColors.progressTrack),
                    ) {
                        if (fraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(fraction)
                                    .background(MediaColors.progressFill),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.isDemo) {
                    DemoChip(media = true)
                }
                state.song?.let { song ->
                    MusicChip(song = song, onOpen = callbacks.onOpenSong)
                }
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MediaColors.control),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.video) {
                        PillIconButton(
                            icon = if (state.audioMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_up,
                            label = if (state.audioMuted) "Unmute" else "Mute",
                            onClick = callbacks.onToggleMute,
                        )
                    }
                    Box {
                        PillIconButton(
                            icon = R.drawable.ic_more_vert,
                            label = "More options",
                            onClick = callbacks.onOpenMenu,
                        )
                        menu?.invoke()
                    }
                    PillIconButton(
                        icon = R.drawable.ic_close,
                        label = "Close story",
                        onClick = callbacks.onDismiss,
                    )
                }
            }
        }

        // Bottom chrome.
        val effectivePublic = state.effectivePublic
        val authorName = state.author?.name ?: "Someone"
        val authorHandle = state.author?.username ?: "unknown"
        val visibilityIcon = if (effectivePublic) R.drawable.ic_public else R.drawable.ic_group
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .graphicsLayer { alpha = chromeAlpha }
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            story.caption?.takeIf { it.isNotBlank() }?.let { ReshareCaption(it) }
            story.original?.let { OriginalStoryButton(it, callbacks.onOpenOriginal) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(onClickLabel = "View profile", role = Role.Button, onClick = callbacks.onOpenAuthor),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Avatar(
                        userId = state.author?.id ?: group.authorId,
                        name = authorName,
                        size = 48.dp,
                        revision = state.author?.revision,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        NameWithBadge(
                            name = authorName,
                            style = MaterialTheme.typography.titleMediumEmphasized.copy(color = Color.White),
                            modifier = Modifier.semantics(mergeDescendants = true) {},
                            verified = state.author?.verified == true,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "@$authorHandle" +
                                    // Not known for an original that is only reached through its reshare.
                                    (if (story.created.epochSeconds > 0) " · ${relativeTime(story.created.epochSeconds, state.nowSeconds)}" else "") +
                                    // The button above says so already.
                                    story.resharedFrom?.takeIf { story.original == null }?.let { " · from @${it.username}" }.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.86f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(
                                painter = painterResource(visibilityIcon),
                                contentDescription = if (effectivePublic) "Public story" else "Friends story",
                                tint = Color.White.copy(alpha = 0.86f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        val statParts = listOfNotNull(
                            story.score?.let { "$it score" },
                            story.viewCount?.let { "$it views" },
                        )
                        if (statParts.isNotEmpty()) {
                            Text(
                                text = statParts.joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = Color.White.copy(alpha = 0.86f),
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!state.isOwn && state.canMessage) {
                        MediaCircleButton(
                            icon = R.drawable.ic_reply,
                            label = "Reply to $authorName",
                            onClick = callbacks.onReply,
                        )
                    }
                    val vote = story.vote ?: 0
                    val upvoteTint by animateColorAsState(
                        targetValue = if (vote > 0) MediaColors.upvote else Color.White,
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "storyUpvoteTint",
                    )
                    val downvoteTint by animateColorAsState(
                        targetValue = if (vote < 0) MediaColors.downvote else Color.White,
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "storyDownvoteTint",
                    )
                    MediaCircleButton(
                        icon = R.drawable.ic_keyboard_arrow_up,
                        label = if (vote > 0) "Remove upvote" else "Upvote",
                        tint = upvoteTint,
                        onClick = callbacks.onUpvote,
                    )
                    MediaCircleButton(
                        icon = R.drawable.ic_keyboard_arrow_down,
                        label = if (vote < 0) "Remove downvote" else "Downvote",
                        tint = downvoteTint,
                        onClick = callbacks.onDownvote,
                    )
                }
            }
        }
    }
}

/** On a reshared story: what was written with it. A long one opens with a tap. */
@Composable
private fun ReshareCaption(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    var overflow by remember(text) { mutableStateOf(false) }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White,
        maxLines = if (expanded) 16 else 4,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow },
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MediaColors.control)
            .then(if (overflow) Modifier.clickable(role = Role.Button) { expanded = !expanded } else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

/** On a reshared story: opens the story it came from. */
@Composable
private fun OriginalStoryButton(original: Story, onClick: () -> Unit) {
    val person = original.authorProfile
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(MediaColors.control)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Avatar(userId = original.author, name = person?.name ?: "Someone", size = 32.dp, revision = person?.revision)
        Text(
            text = if (person != null) "View @${person.username}'s story" else "View original story",
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun EmberBackdrop(story: Story, modifier: Modifier = Modifier, topText: Boolean = false) {
    Box(
        modifier = modifier.drawBehind { drawRect(brush = emberBrush(size.width, size.height)) },
    ) {
        val text = story.text
        if (!text.isNullOrBlank()) {
            if (topText) {
                StoryTextBlock(
                    text = text,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 132.dp),
                )
            } else {
                StoryTextBlock(text = text, modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun StoryTextBlock(text: String, modifier: Modifier = Modifier) {
    var fontSize by remember(text) { mutableFloatStateOf(28f) }
    var expanded by remember(text) { mutableStateOf(false) }
    var overflow by remember(text) { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.headlineMediumEmphasized.copy(fontSize = fontSize.sp),
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = if (expanded) 24 else 8,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                if (result.hasVisualOverflow) {
                    if (fontSize > 20f) fontSize = (fontSize - 2f).coerceAtLeast(20f) else overflow = true
                }
            },
        )
        if (overflow && !expanded) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "more",
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button, onClick = { expanded = true })
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .semantics { contentDescription = "Show more story text" },
            )
        }
    }
}

/** Fits an image into the 9:16 frame while keeping its aspect ratio; used to clip the photo itself, not the frame. */
internal fun fittedImageSize(aspectRatio: Float, frameWidth: Dp, frameHeight: Dp): DpSize {
    val frameAspect = frameWidth.value / frameHeight.value
    return if (aspectRatio > frameAspect) {
        DpSize(frameWidth, frameWidth / aspectRatio)
    } else {
        DpSize(frameHeight * aspectRatio, frameHeight)
    }
}

@Composable
private fun MediaLayer(
    state: StoryViewerState,
    story: Story,
    callbacks: StoryViewerCallbacks,
    modifier: Modifier = Modifier,
    frameWidth: Dp,
    frameHeight: Dp,
    cornerRadius: Shape,
    blurred: Boolean,
    videoPlayer: @Composable (StoryVideoUi) -> Unit,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when (val media = state.media) {
            StoryMediaUi.Background -> {
                if (story.image == null && !story.video) {
                    EmberBackdrop(story, Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize().background(StoryLoadingSurface))
                }
            }
            StoryMediaUi.Loading -> {
                PosterBackdrop(state.poster, Modifier.fillMaxSize().blur(24.dp), story = story)
                ContainedLoadingIndicator(
                    containerColor = StoryLoadingControl,
                    indicatorColor = Color.White,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = "Loading story" },
                )
            }
            StoryMediaUi.Error -> {
                PosterBackdrop(state.poster, Modifier.fillMaxSize().blur(24.dp), story = story)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f)),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Couldn't load this story",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = callbacks.onRetryMedia,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF181817),
                        ),
                    ) { Text("Try again") }
                }
            }
            is StoryMediaUi.Photo -> {
                if (!media.ready) {
                    PosterBackdrop(state.poster, Modifier.fillMaxSize().blur(24.dp), story = story)
                    ContainedLoadingIndicator(
                        containerColor = StoryLoadingControl,
                        indicatorColor = Color.White,
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = "Loading story" },
                    )
                }
                val model = media.model
                when (model) {
                    null -> PosterBackdrop(state.poster, Modifier.fillMaxSize(), story = story)
                    is Bitmap -> {
                        val fitted = fittedImageSize(model.width.toFloat() / model.height, frameWidth, frameHeight)
                        val photoAlpha = rememberMediaFade(ready = media.ready, key = model)
                        Image(
                            bitmap = model.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .size(fitted.width, fitted.height)
                                .clip(cornerRadius)
                                .graphicsLayer { alpha = photoAlpha },
                        )
                    }
                    else -> {
                        // Coil starts loading only once the image is laid out, so it is there from the start and shrinks to the
                        // photo's shape afterwards.
                        val context = LocalContext.current
                        val cached = remember(model) { cachedImage(context, model) }
                        var aspect by remember(model) {
                            mutableStateOf<Float?>(
                                cached?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width.toFloat() / it.height },
                            )
                        }
                        val fitted = aspect?.let { fittedImageSize(it, frameWidth, frameHeight) }
                        val photoAlpha = rememberMediaFade(ready = media.ready, key = model)
                        Box(
                            modifier = (if (fitted == null) Modifier.fillMaxSize() else Modifier.size(fitted.width, fitted.height))
                                .clip(cornerRadius)
                                .graphicsLayer { alpha = photoAlpha },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (cached != null) {
                                val painter = remember(cached) { cached.asPainter(context) }
                                Image(
                                    painter = painter,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            AsyncImage(
                                model = model,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                onSuccess = {
                                    val image = it.result.image
                                    if (image.width > 0 && image.height > 0) aspect = image.width.toFloat() / image.height
                                    callbacks.onMediaReady()
                                },
                                onError = { callbacks.onMediaError() },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
            is StoryMediaUi.Video -> {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    videoPlayer(
                        StoryVideoUi(
                            url = media.url,
                            active = state.appActive,
                            paused = state.paused,
                            muted = state.audioMuted,
                            modifier = Modifier.fillMaxSize(),
                            onReady = callbacks.onVideoReady,
                            onDuration = callbacks.onVideoDuration,
                            onPosition = callbacks.onVideoPosition,
                            onEnded = callbacks.onVideoEnded,
                            onError = callbacks.onVideoError,
                        ),
                    )
                }
            }
        }
    }
}


// Story viewing is always dark, also when the app itself is in light mode.
private val StoryLoadingSurface = Color(0xFF2C2A28)
private val StoryLoadingControl = Color(0xFF393634)

/** Fades a story photo in with the M3 effects spring once it has loaded, even if it was ready when first composed. */
@Composable
private fun rememberMediaFade(ready: Boolean, key: Any?): Float {
    val reduced = reducedMotion()
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val alpha = remember(key) { Animatable(if (ready && reduced) 1f else 0f) }
    LaunchedEffect(alpha, ready, reduced) {
        if (!ready) {
            alpha.snapTo(0f)
        } else if (reduced) {
            alpha.snapTo(1f)
        } else {
            alpha.animateTo(1f, spec)
        }
    }
    return alpha.value.coerceIn(0f, 1f)
}

@Composable
private fun PosterBackdrop(poster: Any?, modifier: Modifier = Modifier, story: Story? = null) {
    when (poster) {
        is Bitmap -> {
            val alpha = rememberMediaFade(ready = true, key = poster)
            Box(modifier = modifier.background(StoryLoadingSurface)) {
                Image(
                    bitmap = poster.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
                )
            }
        }
        // A photo or video that hasn't arrived sits on a neutral dark surface; only text stories use the ember backdrop.
        null -> if (story == null || story.image != null || story.video) {
            Box(modifier = modifier.background(StoryLoadingSurface))
        } else {
            Box(modifier = modifier.background(Brush.linearGradient(EmberStops.map { it.second })))
        }
        else -> FadingImage(
            model = poster,
            contentScale = ContentScale.Crop,
            background = StoryLoadingSurface,
            modifier = modifier,
        )
    }
}

@Composable
private fun PollOverlay(
    poll: PollUi,
    isOwn: Boolean,
    onVote: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val frameWidth = minOf(maxWidth, maxHeight * 9f / 16f)
        val frameHeight = frameWidth * 16f / 9f
        val frameLeft = (maxWidth - frameWidth) / 2f
        val frameTop = (maxHeight - frameHeight) / 2f
        val centerX = frameLeft + frameWidth * poll.x.toFloat()
        val centerY = frameTop + frameHeight * poll.y.toFloat()
        val cardWidth = frameWidth * POLL_WIDTH_FRACTION
        Box(
            modifier = Modifier
                .centerAt(centerX, centerY)
                .width(cardWidth)
                .graphicsLayer {
                    rotationZ = poll.rotation.toFloat()
                    scaleX = poll.scale.toFloat()
                    scaleY = poll.scale.toFloat()
                    transformOrigin = TransformOrigin.Center
                },
        ) {
            PollCard(
                question = poll.question,
                options = poll.options,
                choice = poll.choice,
                counts = poll.counts,
                closed = poll.closed,
                canVote = !isOwn && !poll.checkingResults && !poll.closed,
                isOwn = isOwn,
                voting = poll.voting,
                onVote = onVote,
                cardWidth = cardWidth,
            )
        }
    }
}

@Composable
private fun MusicChip(song: SongChipUi, onOpen: (String) -> Unit) {
    val url = song.url
    val label = when {
        song.loading -> "Loading song link"
        song.audioClip -> "Audio clip"
        song.title != null -> "Song: ${song.title}${song.artist?.let { " by $it" }.orEmpty()}. Open in Apple Music"
        else -> "Song link"
    }
    Row(
        modifier = Modifier
            .height(48.dp)
            .widthIn(max = 210.dp)
            .clip(RoundedCornerShape(50))
            .background(MediaColors.control)
            .clickable(enabled = url != null && !song.audioClip, role = Role.Button) { url?.let(onOpen) }
            .semantics { contentDescription = label }
            .padding(start = 12.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_music_note),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = when {
                    song.loading -> "Song link"
                    song.audioClip -> "Audio clip"
                    song.title != null -> song.title
                    else -> "Song link"
                },
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!song.artist.isNullOrBlank() && !song.audioClip && !song.loading) {
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.84f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (url != null && !song.audioClip) {
            Spacer(Modifier.width(6.dp))
            Icon(
                painter = painterResource(R.drawable.ic_arrow_outward),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun PillIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
    iconSize: Dp = 24.dp,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun MediaCircleButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MediaColors.control)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label; liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}
