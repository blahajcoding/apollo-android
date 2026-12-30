package dev.blahaj.apollo.ui.compose_story

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.ResolvedAppleMusicSong
import dev.blahaj.apollo.client.lookupAppleMusicSong
import dev.blahaj.apollo.client.parseAppleMusicSongLink
import dev.blahaj.apollo.client.searchAppleMusic
import dev.blahaj.apollo.ui.components.ConnectedChoice
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.components.SearchField
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.theme.LayoutBackgrounds
import dev.blahaj.apollo.ui.theme.LocalExtendedColors
import dev.blahaj.apollo.ui.theme.MediaColors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient

enum class EditorMenuSection { Reframe, Layers }

enum class ReframeAction { ZoomOut, ZoomIn, Center, FillFrame, FitToFrame }

private sealed interface MenuEntry {
    data class Toggle(val section: EditorMenuSection, val label: String, val icon: Int, val expanded: Boolean) : MenuEntry
    data class Action(val label: String, val icon: Int, val onClick: () -> Unit) : MenuEntry
    data class Layer(
        val id: String,
        val label: String,
        val icon: Int,
        val isPoll: Boolean,
        val canUp: Boolean,
        val canDown: Boolean,
    ) : MenuEntry
}

fun layerMenuLabel(layer: StoryLayer): String = when (layer.kind) {
    LAYER_TEXT -> layer.text?.takeIf { it.isNotBlank() } ?: "Text"
    LAYER_PHOTO -> "Photo"
    else -> "Layer"
}

@Composable
fun EditorOverflowMenu(
    layers: List<StoryLayer>,
    hasPoll: Boolean,
    compact: Boolean,
    initialExpanded: EditorMenuSection? = null,
    onReframe: (ReframeAction) -> Unit = {},
    onSelectLayer: (String) -> Unit = {},
    onMoveLayer: (String, Int) -> Unit = { _, _ -> },
    onDeleteLayer: (String) -> Unit = {},
    onScreenshotLayout: () -> Unit = {},
    onMention: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(initialExpanded) }
    val entries = mutableListOf<MenuEntry>()
    entries.add(
        MenuEntry.Toggle(
            section = EditorMenuSection.Reframe,
            label = "Reframe background",
            icon = R.drawable.ic_crop,
            expanded = expanded == EditorMenuSection.Reframe,
        ),
    )
    if (expanded == EditorMenuSection.Reframe) {
        entries.add(MenuEntry.Action("Zoom out", R.drawable.ic_zoom_out) { onReframe(ReframeAction.ZoomOut) })
        entries.add(MenuEntry.Action("Zoom in", R.drawable.ic_zoom_in) { onReframe(ReframeAction.ZoomIn) })
        entries.add(MenuEntry.Action("Center", R.drawable.ic_center_focus_strong) { onReframe(ReframeAction.Center) })
        entries.add(MenuEntry.Action("Fill frame", R.drawable.ic_fit_screen) { onReframe(ReframeAction.FillFrame) })
        entries.add(MenuEntry.Action("Fit to frame", R.drawable.ic_crop) { onReframe(ReframeAction.FitToFrame) })
    }
    entries.add(
        MenuEntry.Toggle(
            section = EditorMenuSection.Layers,
            label = "Layers",
            icon = R.drawable.ic_layers,
            expanded = expanded == EditorMenuSection.Layers,
        ),
    )
    if (expanded == EditorMenuSection.Layers) {
        val topToBottom = buildList {
            if (hasPoll) add(MenuEntry.Layer(POLL_SELECTION_ID, "Poll", R.drawable.ic_bar_chart, true, false, false))
            layers.reversed().forEachIndexed { index, layer ->
                add(
                    MenuEntry.Layer(
                        id = layer.id,
                        label = layerMenuLabel(layer),
                        icon = if (layer.kind == LAYER_PHOTO) R.drawable.ic_image else R.drawable.ic_text_fields,
                        isPoll = false,
                        canUp = index > 0,
                        canDown = index < layers.size - 1,
                    ),
                )
            }
        }
        if (topToBottom.isEmpty()) {
            entries.add(MenuEntry.Action("No layers yet", R.drawable.ic_layers) {})
        } else {
            entries.addAll(topToBottom)
        }
    }
    if (compact) {
        entries.add(MenuEntry.Action("Screenshot layout", R.drawable.ic_dashboard_customize, onScreenshotLayout))
        entries.add(MenuEntry.Action("Mention", R.drawable.ic_alternate_email, onMention))
    }
    DropdownMenuGroup(
        shapes = MenuDefaults.groupShape(0, 1),
        modifier = modifier.width(340.dp),
    ) {
        entries.forEachIndexed { index, entry ->
            val shape = MenuDefaults.itemShape(index, entries.size).shape
            when (entry) {
                is MenuEntry.Toggle -> DropdownMenuItem(
                    onClick = {
                        expanded = if (expanded == entry.section) null else entry.section
                    },
                    text = { Text(entry.label) },
                    shape = shape,
                    leadingIcon = { Icon(painterResource(entry.icon), contentDescription = null) },
                    trailingContent = {
                        Icon(
                            painter = painterResource(
                                if (entry.expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more,
                            ),
                            contentDescription = null,
                        )
                    },
                )
                is MenuEntry.Action -> DropdownMenuItem(
                    onClick = entry.onClick,
                    text = { Text(entry.label) },
                    shape = shape,
                    leadingIcon = { Icon(painterResource(entry.icon), contentDescription = null) },
                )
                is MenuEntry.Layer -> DropdownMenuItem(
                    onClick = { onSelectLayer(entry.id) },
                    text = {
                        Text(
                            text = entry.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(124.dp),
                        )
                    },
                    shape = shape,
                    leadingIcon = { Icon(painterResource(entry.icon), contentDescription = null) },
                    trailingContent = {
                        Row(
                            modifier = Modifier.width(144.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End,
                        ) {
                            if (!entry.isPoll) {
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = { onMoveLayer(entry.id, 1) },
                                    enabled = entry.canUp,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_keyboard_arrow_up),
                                        contentDescription = "Move ${entry.label} up",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = { onMoveLayer(entry.id, -1) },
                                    enabled = entry.canDown,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                                        contentDescription = "Move ${entry.label} down",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            IconButton(
                                shapes = IconButtonDefaults.shapes(),
                                onClick = { onDeleteLayer(entry.id) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete),
                                    contentDescription = "Delete ${entry.label}",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun PollSheetContent(
    question: String,
    options: List<String>,
    onQuestionChange: (String) -> Unit,
    onOptionsChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val valid = question.trim().isNotEmpty() && options.count { it.isNotBlank() } >= 2
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabeledField(
            label = "Question",
            value = question,
            onValueChange = onQuestionChange,
            placeholder = "Ask a question",
            modifier = Modifier.fillMaxWidth(),
        )
        options.forEachIndexed { index, option ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LabeledField(
                    label = "Answer ${index + 1}",
                    value = option,
                    onValueChange = { value ->
                        val next = options.toMutableList()
                        next[index] = value
                        onOptionsChange(next)
                    },
                    placeholder = "Add an answer",
                    modifier = Modifier.weight(1f),
                )
                if (options.size > 2) {
                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = { onOptionsChange(options.filterIndexed { i, _ -> i != index }) },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Remove answer ${index + 1}")
                    }
                }
            }
        }
        if (options.size < 4) {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = { onOptionsChange(options + "") },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add answer")
            }
        }
        Text(
            text = if (valid) "Voters pick one answer. Results show after voting." else "Add a question and at least two answers.",
            style = MaterialTheme.typography.bodySmall,
            color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScreenshotLayoutSheetContent(
    layout: DraftLayout,
    backgroundBitmap: ImageBitmap?,
    onLayoutChange: (DraftLayout) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val configuration = LocalConfiguration.current
    val previewHeight = (configuration.screenHeightDp.dp * 0.46f).coerceAtLeast(260.dp)
    val previewWidth = previewHeight * 9f / 16f
    val palette = LayoutBackgrounds[layout.background.coerceIn(LayoutBackgrounds.indices)]
    val geometry = layoutGeometry(layout.option)
    var captionEditing by remember { mutableStateOf(false) }
    val captionFocus = remember { FocusRequester() }
    LaunchedEffect(captionEditing) {
        if (captionEditing) runCatching { captionFocus.requestFocus() }
    }
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(previewWidth, previewHeight)
                .shadow(2.dp, RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(listOf(palette.top, palette.bottom)),
                ),
        ) {
            if (backgroundBitmap != null) {
                val imageWidth = previewWidth * geometry.imageWFraction
                val imageHeight = previewHeight * geometry.imageHFraction
                val imageLeft = previewWidth * geometry.imageX - imageWidth / 2f
                val imageTop = previewHeight * geometry.imageY - imageHeight / 2f
                Box(
                    modifier = Modifier
                        .size(imageWidth, imageHeight)
                        .offset(x = imageLeft, y = imageTop)
                        .shadow(2.dp, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .graphicsLayer { rotationZ = geometry.rotation },
                ) {
                    androidx.compose.foundation.Image(
                        bitmap = backgroundBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            if (captionEditing) {
                Box(
                    modifier = Modifier
                        .widthIn(max = previewWidth * 0.8f)
                        .centerAt(previewWidth * geometry.captionX, previewHeight * geometry.captionY),
                ) {
                    BasicTextField(
                        value = layout.caption,
                        onValueChange = { onLayoutChange(layout.copy(caption = it.take(80))) },
                        textStyle = TextStyle(
                            color = palette.ink,
                            fontSize = (previewWidth.value * LAYOUT_CAPTION_SIZE_FRACTION).sp,
                            textAlign = TextAlign.Center,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        ),
                        cursorBrush = SolidColor(palette.ink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { captionEditing = false }),
                        modifier = Modifier
                            .focusRequester(captionFocus)
                            .semantics { contentDescription = "Story caption" },
                    )
                }
            } else {
                Text(
                    text = layout.caption.ifBlank { "Your caption" },
                    style = MaterialTheme.typography.titleMediumEmphasized.copy(
                        fontSize = (previewWidth.value * LAYOUT_CAPTION_SIZE_FRACTION).sp,
                        textAlign = TextAlign.Center,
                    ),
                    color = if (layout.caption.isBlank()) palette.ink.copy(alpha = 0.55f) else palette.ink,
                    modifier = Modifier
                        .widthIn(max = previewWidth * 0.8f)
                        .centerAt(previewWidth * geometry.captionX, previewHeight * geometry.captionY)
                        .clickable(role = Role.Button) { captionEditing = true }
                        .semantics { contentDescription = "Edit caption" },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        val labels = listOf("Caption above", "Caption below", "Full view", "Tilted")
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in 0..1) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (column in 0..1) {
                        val option = row * 2 + column
                        ToggleButton(
                            checked = layout.option == option,
                            onCheckedChange = { checked -> if (checked) onLayoutChange(layout.copy(option = option)) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            buttonSize = ToggleButtonSize.Small,
                            shapes = ToggleButtonDefaults.shapesFor(ToggleButtonSize.Small),
                            colors = ToggleButtonDefaults.colors(
                                containerColor = scheme.surfaceContainerHighest,
                                contentColor = scheme.onSurface,
                            ),
                        ) {
                            Text(
                                text = labels[option],
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 6.dp),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Background",
                style = MaterialTheme.typography.titleMediumEmphasized,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = palette.label,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LayoutBackgrounds.forEachIndexed { index, background ->
                val isSelected = index == layout.background
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(role = Role.RadioButton) {
                            onLayoutChange(layout.copy(background = index))
                        }
                        .semantics {
                            contentDescription = "${background.label} background"
                            selected = isSelected
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Brush.verticalGradient(listOf(background.top, background.bottom)))
                            .then(if (isSelected) Modifier.border(2.dp, scheme.onSurface, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                tint = background.ink,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TextLayerSheetContent(
    initialText: String,
    onConfirm: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        LabeledField(
            label = "Text",
            value = text,
            onValueChange = { if (it.length <= 120) text = it },
            placeholder = "Add text",
            singleLine = false,
            counter = "${text.length}/120",
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { onConfirm(text.trim()) },
            enabled = text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(28.dp)),
        ) { Text("Done") }
    }
}

@Composable
fun MentionSheetContent(
    friends: List<dev.blahaj.apollo.client.UserProfile>,
    onSelect: (dev.blahaj.apollo.client.UserProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    val filtered = friends.filter {
        query.isBlank() || it.name.contains(query, ignoreCase = true) || it.username.contains(query, ignoreCase = true)
    }
    Column(modifier = modifier.fillMaxWidth()) {
        SearchField(value = query, onValueChange = { query = it }, placeholder = "Search friends")
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            filtered.forEachIndexed { index, person ->
                SegItem(
                    index = index,
                    count = filtered.size,
                    title = person.name,
                    supporting = "@${person.username}",
                    leading = {
                        dev.blahaj.apollo.ui.components.Avatar(person.id, person.name, 40.dp, revision = person.revision)
                    },
                    onClick = { onSelect(person) },
                    inSheet = true,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicSheetContent(
    selectedSong: DraftSong?,
    onSongChange: (DraftSong?) -> Unit,
    httpClient: OkHttpClient? = null,
    initialTab: Int = 0,
    initialQuery: String = "",
    externalResults: List<ResolvedAppleMusicSong>? = null,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val client = remember(httpClient) {
        httpClient ?: OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
    }
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var linkInput by rememberSaveable { mutableStateOf("") }
    var linkError by remember { mutableStateOf<String?>(null) }
    var linkLoading by remember { mutableStateOf(false) }
    var linkResult by remember { mutableStateOf<ResolvedAppleMusicSong?>(null) }
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf(externalResults.orEmpty()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var searchRetry by remember { mutableIntStateOf(0) }

    fun openUrl(url: String) {
        val opened = runCatching { uriHandler.openUri(url) }.isSuccess
        if (!opened) {
            runCatching {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
    }

    fun selectSong(song: ResolvedAppleMusicSong) {
        onSongChange(
            DraftSong(
                songLink = song.songLink,
                country = song.country,
                trackId = song.trackId,
                title = song.trackName,
                artist = song.artistName,
                appleMusicUrl = song.appleMusicUrl,
            ),
        )
    }

    LaunchedEffect(linkInput) {
        val trimmed = linkInput.trim()
        linkError = null
        linkResult = null
        linkLoading = false
        if (trimmed.isEmpty()) return@LaunchedEffect
        delay(350L)
        try {
            parseAppleMusicSongLink(trimmed)
        } catch (_: IllegalArgumentException) {
            linkError = "That's not an Apple Music song link."
            return@LaunchedEffect
        }
        linkLoading = true
        try {
            linkResult = lookupAppleMusicSong(trimmed, client)
        } catch (_: Exception) {
            linkError = "Couldn't look up that song. Check your connection and try again."
        } finally {
            linkLoading = false
        }
    }

    LaunchedEffect(query, searchRetry, externalResults) {
        if (externalResults != null) {
            results = externalResults
            searching = false
            searchError = null
            return@LaunchedEffect
        }
        val term = query.trim()
        if (term.isEmpty()) {
            results = emptyList()
            searching = false
            searchError = null
            return@LaunchedEffect
        }
        delay(400L)
        searching = true
        searchError = null
        try {
            results = searchAppleMusic(client, term)
        } catch (e: Exception) {
            results = emptyList()
            searchError = e.message ?: "Couldn't search Apple Music."
        } finally {
            searching = false
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        ConnectedChoice(
            options = listOf(
                dev.blahaj.apollo.ui.components.Choice("Song links"),
                dev.blahaj.apollo.ui.components.Choice("Music"),
                dev.blahaj.apollo.ui.components.Choice("Sounds"),
            ),
            selected = tab,
            onSelect = { tab = it },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        when (tab) {
            1, 2 -> Box(modifier = Modifier.fillMaxWidth().height(380.dp)) {
                EmptyState(
                    icon = R.drawable.ic_music_off,
                    shape = MaterialShapes.Cookie4Sided,
                    title = "Audio isn't available here yet",
                    body = "Adding sound needs the iPhone app. You can still add a song link.",
                    button = "Add a song link",
                    onButton = { tab = 0 },
                )
            }
            else -> {
                if (selectedSong != null) {
                    SegItem(
                        index = 0,
                        count = 1,
                        title = selectedSong.title ?: "Apple Music song",
                        supporting = selectedSong.artist ?: selectedSong.songLink,
                        leading = { SegIcon(R.drawable.ic_music_note) },
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = { onSongChange(null) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check_circle),
                                        contentDescription = "Remove song",
                                        tint = scheme.primary,
                                    )
                                }
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = { openUrl(selectedSong.appleMusicUrl) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_arrow_outward),
                                        contentDescription = "Open in Apple Music",
                                    )
                                }
                            }
                        },
                        inSheet = true,
                    )
                    Spacer(Modifier.height(16.dp))
                }
                LabeledField(
                    label = "Paste an Apple Music link",
                    value = linkInput,
                    onValueChange = { linkInput = it },
                    placeholder = "https://music.apple.com/...",
                    helper = "Adds a link that opens in Apple Music. Your story has no sound.",
                    error = linkError,
                    trailing = {
                        IconButton(
                            shapes = IconButtonDefaults.shapes(),
                            onClick = {
                                clipboard.getText()?.text?.let { linkInput = it }
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(painterResource(R.drawable.ic_content_paste), contentDescription = "Paste Apple Music link")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (linkLoading) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        androidx.compose.material3.ContainedLoadingIndicator(
                            modifier = Modifier.size(24.dp).semantics { contentDescription = "Looking up song" },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Looking up song…", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
                linkResult?.let { song ->
                    Spacer(Modifier.height(8.dp))
                    SongResultRow(
                        song = song,
                        selected = selectedSong?.songLink == song.songLink,
                        onAdd = { selectSong(song) },
                        onRemove = { onSongChange(null) },
                        onOpen = { openUrl(song.appleMusicUrl) },
                        index = 0,
                        count = 1,
                    )
                }
                Spacer(Modifier.height(16.dp))
                SearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search songs and artists",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                when {
                    searching -> Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        androidx.compose.material3.ContainedLoadingIndicator(
                            modifier = Modifier.size(32.dp).semantics { contentDescription = "Searching Apple Music" },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Searching…", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    searchError != null -> Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(searchError.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = scheme.error)
                        TextButton(shapes = ButtonDefaults.shapes(), onClick = { searchRetry += 1 }) { Text("Try again") }
                    }
                    results.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        results.forEachIndexed { index, song ->
                            SongResultRow(
                                song = song,
                                selected = selectedSong?.songLink == song.songLink,
                                onAdd = { selectSong(song) },
                                onRemove = { onSongChange(null) },
                                onOpen = { openUrl(song.appleMusicUrl) },
                                index = index,
                                count = results.size,
                            )
                        }
                    }
                    query.isBlank() -> Text(
                        text = "Search Apple Music for a song to add its link.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                    else -> Text(
                        text = "No songs found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { openUrl("https://music.apple.com") }) {
                    Text("Open Apple Music")
                }
            }
        }
    }
}

@Composable
private fun SongResultRow(
    song: ResolvedAppleMusicSong,
    selected: Boolean,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onOpen: () -> Unit,
    index: Int,
    count: Int,
) {
    val scheme = MaterialTheme.colorScheme
    SegItem(
        index = index,
        count = count,
        title = song.trackName ?: "Apple Music song",
        supporting = song.artistName ?: song.songLink,
        leading = { SegIcon(R.drawable.ic_music_note) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = { if (selected) onRemove() else onAdd() },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(if (selected) R.drawable.ic_check_circle else R.drawable.ic_add_circle),
                        contentDescription = if (selected) "Remove song" else "Add song",
                        tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                    )
                }
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = onOpen, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_outward),
                        contentDescription = "Open in Apple Music",
                    )
                }
            }
        },
        inSheet = true,
    )
}
