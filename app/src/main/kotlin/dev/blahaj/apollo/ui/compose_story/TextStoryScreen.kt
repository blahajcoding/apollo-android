package dev.blahaj.apollo.ui.compose_story

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.MediaIconButton
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.PlainFamily
import dev.blahaj.apollo.ui.theme.StoryClassic
import dev.blahaj.apollo.ui.theme.StoryHeavy
import dev.blahaj.apollo.ui.theme.StoryInks
import dev.blahaj.apollo.ui.theme.emberBrush
import java.io.File
import kotlin.math.min

@Composable
fun TextStoryScreen() {
    val nav = LocalNavigator.current
    val repo = LocalRepo.current
    val context = LocalContext.current
    val state by repo.state.collectAsStateWithLifecycle()
    val store = remember(context) { StoryDraftStore(File(context.filesDir, "story_drafts")) }

    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var fontIndex by rememberSaveable { mutableIntStateOf(0) }
    var alignIndex by rememberSaveable { mutableIntStateOf(1) }
    var inkIndex by rememberSaveable { mutableIntStateOf(0) }
    var stripVisible by rememberSaveable { mutableStateOf(true) }
    var showDiscard by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    val friends = state?.friends.orEmpty()
    val cursor = value.selection.min.coerceIn(0, value.text.length)
    val beforeCursor = value.text.substring(0, cursor)
    val atIndex = beforeCursor.lastIndexOf('@')
    val mentionQuery: String? = if (atIndex >= 0 && beforeCursor.substring(atIndex + 1).none { it.isWhitespace() }) {
        beforeCursor.substring(atIndex + 1)
    } else {
        null
    }
    val mentionActive = mentionQuery != null
    val mentionMatches = if (mentionQuery != null) {
        friends.filter { person ->
            person.username.contains(mentionQuery, ignoreCase = true) ||
                person.name.contains(mentionQuery, ignoreCase = true)
        }
    } else {
        emptyList()
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    fun updateValue(next: TextFieldValue) {
        value = if (next.text.length > STORY_TEXT_LIMIT) {
            next.copy(
                text = next.text.take(STORY_TEXT_LIMIT),
                selection = androidx.compose.ui.text.TextRange(
                    next.selection.start.coerceAtMost(STORY_TEXT_LIMIT),
                    next.selection.end.coerceAtMost(STORY_TEXT_LIMIT),
                ),
            )
        } else {
            next
        }
    }

    fun insertText(snippet: String) {
        val start = value.selection.min.coerceIn(0, value.text.length)
        val end = value.selection.max.coerceIn(0, value.text.length)
        val updated = value.text.substring(0, start) + snippet + value.text.substring(end)
        val newCursor = (start + snippet.length).coerceAtMost(STORY_TEXT_LIMIT)
        updateValue(TextFieldValue(updated, androidx.compose.ui.text.TextRange(newCursor)))
    }

    fun insertMention(person: UserProfile) {
        val start = value.selection.min.coerceIn(0, value.text.length)
        val prefix = value.text.substring(0, start)
        val lastAt = prefix.lastIndexOf('@')
        val replaceStart = if (lastAt >= 0) lastAt else start
        val suffix = value.text.substring(start)
        val mention = "@${person.username} "
        val updated = value.text.substring(0, replaceStart) + mention + suffix
        val newCursor = (replaceStart + mention.length).coerceAtMost(STORY_TEXT_LIMIT)
        updateValue(TextFieldValue(updated, androidx.compose.ui.text.TextRange(newCursor)))
    }

    fun goNext() {
        val text = value.text.trim()
        if (text.isEmpty()) return
        val id = store.newId()
        val draft = StoryDraftFactory.textDraft(
            id = id,
            clientId = id,
            text = value.text,
            font = fontIndex,
            align = alignIndex,
            ink = inkIndex,
        )
        store.save(draft)
        nav.go(Route.PhotoEditor(id))
    }

    BackHandler {
        if (value.text.isNotEmpty()) showDiscard = true else nav.back()
    }

    TextStoryContent(
        value = value,
        onValueChange = { updateValue(it) },
        fontIndex = fontIndex,
        alignIndex = alignIndex,
        inkIndex = inkIndex,
        stripVisible = stripVisible,
        mentionActive = mentionActive,
        mentionMatches = mentionMatches,
        isDemo = repo.isDemo,
        textLimitReached = value.text.length >= STORY_TEXT_LIMIT,
        focusRequester = focusRequester,
        onFontCycle = { fontIndex = (fontIndex + 1) % StoryFontNames.size },
        onAlignCycle = { alignIndex = (alignIndex + 1) % 3 },
        onInkSelect = { inkIndex = it },
        onPaletteToggle = { stripVisible = !stripVisible },
        onInsertAt = {
            insertText("@")
            runCatching { focusRequester.requestFocus() }
        },
        onMentionClick = { insertMention(it) },
        onClose = { if (value.text.isNotEmpty()) showDiscard = true else nav.back() },
        onNext = { goNext() },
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

@Composable
fun TextStoryContent(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    fontIndex: Int,
    alignIndex: Int,
    inkIndex: Int,
    stripVisible: Boolean,
    mentionActive: Boolean,
    mentionMatches: List<UserProfile>,
    isDemo: Boolean,
    textLimitReached: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFontCycle: () -> Unit = {},
    onAlignCycle: () -> Unit = {},
    onInkSelect: (Int) -> Unit = {},
    onPaletteToggle: () -> Unit = {},
    onInsertAt: () -> Unit = {},
    onMentionClick: (UserProfile) -> Unit = {},
    onClose: () -> Unit = {},
    onNext: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val cappedFontScale = min(density.fontScale, 1.3f)
    val fontSize = (34f * cappedFontScale / density.fontScale).sp
    val inkColor = StoryInks.getOrElse(inkIndex) { StoryInks.first() }.second
    val plateColor = if (inkIndex == 1) Color.White.copy(alpha = 0.8f) else MediaColors.textPlate
    val textStyle = storyFontStyle(fontIndex, fontSize).copy(color = inkColor)
    val alignment = when (alignIndex) {
        0 -> Alignment.CenterStart
        2 -> Alignment.CenterEnd
        else -> Alignment.Center
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind { drawRect(brush = emberBrush(size.width, size.height)) }
            .imePadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp)
                .padding(top = 88.dp, bottom = 168.dp),
            contentAlignment = alignment,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(plateColor)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier
                        .widthIn(max = 335.dp)
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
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
            MediaIconButton(icon = R.drawable.ic_close, label = "Close text story", onClick = onClose)
            if (isDemo) DemoChip(media = true)
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onNext,
                enabled = value.text.isNotBlank(),
                shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(50)),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF181817),
                    disabledContainerColor = Color.White.copy(alpha = 0.35f),
                    disabledContentColor = Color(0xFF181817).copy(alpha = 0.7f),
                ),
                modifier = Modifier.height(48.dp),
            ) {
                Text("Next", style = MaterialTheme.typography.labelLargeEmphasized)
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
                    color = if (textLimitReached) Color.White else Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(4.dp))
            }
            if (mentionActive) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(mentionMatches, key = { it.id }) { person ->
                        MentionChip(person = person, onClick = { onMentionClick(person) })
                    }
                }
            } else if (stripVisible) {
                ColourStrip(selected = inkIndex, onSelect = onInkSelect)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToolCircleButton(
                    icon = R.drawable.ic_alternate_email,
                    label = "Mention a friend",
                    selected = mentionActive,
                    onClick = onInsertAt,
                )
                Spacer(Modifier.size(8.dp))
                ToolCircleButton(
                    icon = when (alignIndex) {
                        0 -> R.drawable.ic_format_align_left
                        2 -> R.drawable.ic_format_align_right
                        else -> R.drawable.ic_format_align_center
                    },
                    label = when (alignIndex) {
                        0 -> "Align left"
                        2 -> "Align right"
                        else -> "Align centre"
                    },
                    selected = false,
                    onClick = onAlignCycle,
                )
                Spacer(Modifier.size(8.dp))
                ToolCircleButton(
                    icon = R.drawable.ic_palette,
                    label = if (stripVisible) "Hide colours" else "Show colours",
                    selected = stripVisible,
                    onClick = onPaletteToggle,
                )
                Spacer(Modifier.size(8.dp))
                FontCircleButton(fontIndex = fontIndex, onClick = onFontCycle)
            }
        }
    }
}

private fun storyFontStyle(fontIndex: Int, size: TextUnit): TextStyle = when (fontIndex) {
    0 -> TextStyle(fontFamily = StoryClassic, fontWeight = FontWeight.SemiBold, fontSize = size, lineHeight = size * 1.16f)
    1 -> TextStyle(fontFamily = StoryHeavy, fontWeight = FontWeight.Black, fontSize = size, lineHeight = size * 1.12f)
    2 -> TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontStyle = FontStyle.Italic,
        fontSize = size,
        lineHeight = size * 1.16f,
    )
    3 -> TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size * 1.16f)
    4 -> TextStyle(fontFamily = PlainFamily, fontWeight = FontWeight.Medium, fontSize = size, lineHeight = size * 1.16f)
    else -> TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = size, lineHeight = size * 1.16f)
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

@Composable
private fun FontCircleButton(fontIndex: Int, onClick: () -> Unit) {
    val density = LocalDensity.current
    val capped = min(density.fontScale, 1.3f)
    val glyphSize = (20f * capped / density.fontScale).sp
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
            style = storyFontStyle(fontIndex, glyphSize),
            color = Color.White,
        )
    }
}
