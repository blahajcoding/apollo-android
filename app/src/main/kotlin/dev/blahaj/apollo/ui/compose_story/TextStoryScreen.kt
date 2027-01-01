package dev.blahaj.apollo.ui.compose_story

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.nav.PageBackHandler
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.MediaIconButton
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.StoryInks
import java.io.File

@Composable
fun TextStoryScreen() {
    val nav = LocalNavigator.current
    val repo = LocalRepo.current
    val context = LocalContext.current
    val state by repo.state.collectAsStateWithLifecycle()
    val store = remember(context) { StoryDraftStore(File(context.filesDir, "story_drafts")) }

    val text = rememberSaveable(saver = StoryTextState.Saver) { StoryTextState() }
    var background by rememberSaveable { mutableStateOf(StoryBackground.Ember) }
    var showDiscard by remember { mutableStateOf(false) }

    fun close() {
        if (text.value.text.isNotEmpty()) showDiscard = true else nav.back()
    }

    fun goNext() {
        val id = store.newId()
        store.save(StoryDraft(id = id, background = background.name).withText(text) { "text-base" })
        nav.go(Route.PhotoEditor(id))
    }

    PageBackHandler { close() }

    StoryTextEditor(
        text = text,
        friends = state?.friends.orEmpty(),
        isDemo = repo.isDemo,
        onClose = { close() },
        onDone = { goNext() },
        background = background,
        onBackground = { background = it },
    )

    if (showDiscard) {
        ConfirmDialog(
            title = "Discard story?",
            body = "Your text will be lost.",
            confirm = "Discard",
            onConfirm = {
                showDiscard = false
                nav.back()
            },
            onDismiss = { showDiscard = false },
            destructive = true,
        )
    }
}

/**
 * Typing right on the story, as on iPhone: the words sit where they will end up, with their colour, face and side chosen below.
 * [onPhoto] leaves the story behind it visible and only darkens it.
 */
@Composable
fun StoryTextEditor(
    text: StoryTextState,
    friends: List<UserProfile>,
    onClose: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    isDemo: Boolean = false,
    onPhoto: Boolean = false,
    background: StoryBackground = StoryBackground.Ember,
    onBackground: (StoryBackground) -> Unit = {},
) {
    val density = LocalDensity.current
    val value = text.value
    val focusRequester = remember { FocusRequester() }
    var choosingBackground by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                if (onPhoto) drawRect(Color.Black.copy(alpha = 0.55f)) else drawStoryBackground(background)
            }
            .pointerInput(Unit) { detectTapGestures { runCatching { focusRequester.requestFocus() } } }
            .imePadding(),
    ) {
        // As wide as the 9:16 story it becomes, also when the window is wider. Not from the height here, which shrinks with the keyboard.
        val storyWidth = minOf(maxWidth, LocalWindowInfo.current.containerDpSize.height * 9f / 16f)
        val look = textLook(text.ink, text.backdrop)
        val storyWidthPx = with(density) { storyWidth.toPx() }
        // The same style and size it gets on the story, so nothing jumps when typing is done.
        val textStyle = storyTextStyle(text.font, text.align, look, layerTextSizePx(storyWidthPx, 1.0, text.font), density)
        val side by animateFloatAsState(
            targetValue = (text.align - 1).toFloat(),
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "textSide",
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = (maxWidth - storyWidth) / 2 + storyWidth * 0.055f)
                .padding(top = 88.dp, bottom = 168.dp),
            contentAlignment = BiasAlignment(side, 0f),
        ) {
            Box(
                modifier = Modifier
                    .onSizeChanged { text.plateWidth = it.width / storyWidthPx }
                    .clip(RoundedCornerShape(storyWidth * TEXT_CORNER))
                    .background(look.plate ?: Color.Transparent)
                    .padding(horizontal = storyWidth * TEXT_PAD_X, vertical = storyWidth * TEXT_PAD_Y),
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = text::update,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(textStyle.color),
                    modifier = Modifier
                        .widthIn(min = 12.dp, max = storyWidth * TEXT_MAX_WIDTH)
                        .width(IntrinsicSize.Max)
                        .focusRequester(focusRequester)
                        .semantics { contentDescription = "Story text" },
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MediaIconButton(icon = R.drawable.ic_close, label = "Close text", onClick = onClose)
            if (isDemo) DemoChip(media = true)
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onDone,
                enabled = value.text.isNotBlank() || text.layerId != null,
                shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(50)),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF181817),
                    disabledContainerColor = Color.White.copy(alpha = 0.35f),
                    disabledContentColor = Color(0xFF181817).copy(alpha = 0.7f),
                ),
                modifier = Modifier.height(48.dp),
            ) {
                Text("Done", style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (value.text.length >= STORY_TEXT_COUNTER_FROM) {
                Text(
                    text = "${value.text.length}/$STORY_TEXT_LIMIT",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (value.text.length >= STORY_TEXT_LIMIT) Color.White else Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(4.dp))
            }
            val mentionActive = text.mentionQuery != null
            if (mentionActive) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(text.matches(friends), key = { it.id }) { person ->
                        MentionChip(person = person, onClick = { text.insertMention(person) })
                    }
                }
            } else if (choosingBackground) {
                StoryBackgroundStrip(selected = background, onSelect = onBackground, modifier = Modifier.padding(horizontal = 16.dp))
            } else {
                ColourStrip(selected = text.ink, onSelect = { text.ink = it })
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!onPhoto) {
                    ToolCircleButton(
                        icon = R.drawable.ic_palette,
                        label = "Story background",
                        selected = choosingBackground && !mentionActive,
                        onClick = { choosingBackground = !choosingBackground },
                    )
                    Spacer(Modifier.size(8.dp))
                }
                ToolCircleButton(
                    icon = R.drawable.ic_alternate_email,
                    label = "Mention a friend",
                    selected = mentionActive,
                    onClick = {
                        text.insertAt()
                        runCatching { focusRequester.requestFocus() }
                    },
                )
                Spacer(Modifier.size(8.dp))
                ToolCircleButton(
                    icon = when (text.align) {
                        0 -> R.drawable.ic_format_align_left
                        2 -> R.drawable.ic_format_align_right
                        else -> R.drawable.ic_format_align_center
                    },
                    label = when (text.align) {
                        0 -> "Align left"
                        2 -> "Align right"
                        else -> "Align centre"
                    },
                    selected = false,
                    onClick = { text.align = (text.align + 1) % 3 },
                )
                Spacer(Modifier.size(8.dp))
                BackdropCircleButton(
                    text = text,
                    onClick = { text.backdrop = (text.backdrop + 1) % StoryBackdropNames.size },
                )
                Spacer(Modifier.size(8.dp))
                FontCircleButton(fontIndex = text.font, onClick = { text.font = (text.font + 1) % StoryFontNames.size })
            }
        }
    }
}

@Composable
private fun ColourStrip(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .height(56.dp)
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(50))
            .background(MediaColors.control)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoryInks.forEachIndexed { index, (name, color) ->
            val isSelected = index == selected
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(role = Role.RadioButton) { onSelect(index) }
                    .semantics {
                        contentDescription = "$name ink"
                        this.selected = isSelected
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(color)
                        .then(if (isSelected) Modifier.border(3.dp, Color.White, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MentionChip(person: UserProfile, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(MediaColors.control)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "${person.name}, @${person.username}" }
            .padding(start = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Avatar(userId = person.id, name = person.name, size = 28.dp, revision = person.revision)
        Column {
            Text(
                text = person.name,
                style = MaterialTheme.typography.labelMediumEmphasized,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "@${person.username}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ToolCircleButton(
    icon: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (selected) MediaColors.controlSelected else MediaColors.control)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (selected) MediaColors.onControlSelected else Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Changes what is behind the words, and shows the choice in its own colours. */
@Composable
private fun BackdropCircleButton(text: StoryTextState, onClick: () -> Unit) {
    val plate = textLook(text.ink, text.backdrop).plate
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(plate ?: MediaColors.control)
            .then(if (plate != null) Modifier.border(2.dp, Color.White, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Text background: ${StoryBackdropNames[text.backdrop]}. Tap to change"
                liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(if (plate != null) R.drawable.ic_drop_filled else R.drawable.ic_drop),
            contentDescription = null,
            tint = if (plate != null) readableOn(plate) else Color.White,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun FontCircleButton(fontIndex: Int, onClick: () -> Unit) {
    val density = LocalDensity.current
    val name = StoryFontNames.getOrElse(fontIndex) { StoryFontNames.first() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MediaColors.control)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Font: $name. Tap to change"
                liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "A",
            style = storyTextStyle(fontIndex, 1, TextLook(Color.White, Color.Black), with(density) { 20.dp.toPx() }, density),
        )
    }
}
