package dev.blahaj.apollo.ui.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import dev.blahaj.apollo.data.TEXT_SIZES
import dev.blahaj.apollo.ui.theme.AppBackground
import dev.blahaj.apollo.ui.theme.Rocket
import dev.blahaj.apollo.ui.theme.apolloColorScheme
import dev.blahaj.apollo.ui.theme.drawRocket
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.random.Random
import dev.blahaj.apollo.ui.theme.pageBackground
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.data.AppSettings
import dev.blahaj.apollo.data.Appearance
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.Choice
import dev.blahaj.apollo.ui.components.ConnectedChoice
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.nav.pagePadding
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.DefaultSwatchDark
import dev.blahaj.apollo.ui.theme.DefaultSwatchLight
import kotlinx.coroutines.launch

data class CustomizeUiState(
    val settings: AppSettings = AppSettings(),
    val isDemo: Boolean = false,
)

@Composable
fun CustomizeScreen() {
    val navigator = LocalNavigator.current
    val store = rememberSettingsStore()
    val scope = rememberCoroutineScope()
    val settings by store.settings.collectAsStateWithLifecycle()
    CustomizeContent(
        state = CustomizeUiState(settings = settings),
        onBack = { navigator.back() },
        onAppearance = { appearance -> scope.launch { store.setAppearance(appearance) } },
        onAccent = { name -> scope.launch { store.setAccent(name) } },
        onBackground = { name -> scope.launch { store.setBackground(name) } },
        onTextSize = { size -> scope.launch { store.setTextSize(size) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CustomizeContent(
    state: CustomizeUiState,
    onBack: () -> Unit = {},
    onAppearance: (Appearance) -> Unit = {},
    onAccent: (String) -> Unit = {},
    onBackground: (String) -> Unit = {},
    onTextSize: (Float) -> Unit = {},
    today: LocalDate = LocalDate.now(),
) {
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val haptic = LocalHapticFeedback.current
    val settings = state.settings
    val isDark = scheme.surface.luminance() < 0.5f
    val selectedAccent = ApolloAccent.entries.firstOrNull { it.name == settings.accent } ?: ApolloAccent.Dynamic

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .pageBackground()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        contentColor = scheme.onSurface,
        topBar = {
            ApolloTopBar(
                title = "Customize",
                scrollBehavior = scrollBehavior,
                onBack = onBack,
                actions = { if (state.isDemo) DemoChip() },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = pagePadding(bottom = 32.dp),
        ) {
            item { SectionHeader(title = "Appearance") }
            item {
                ConnectedChoice(
                    options = listOf(
                        Choice("System", R.drawable.ic_contrast),
                        Choice("Light", R.drawable.ic_light_mode),
                        Choice("Dark", R.drawable.ic_dark_mode),
                    ),
                    selected = settings.appearance.ordinal,
                    onSelect = { index -> onAppearance(Appearance.entries[index]) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = scheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = 20.dp,
                                    topEnd = 20.dp,
                                    bottomEnd = 20.dp,
                                    bottomStart = 6.dp,
                                ),
                                color = scheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = "Coffee tomorrow?",
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = 20.dp,
                                    topEnd = 20.dp,
                                    bottomEnd = 6.dp,
                                    bottomStart = 20.dp,
                                ),
                                color = scheme.primaryContainer,
                            ) {
                                Text(
                                    text = "See you at 10!",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = scheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
            item { SectionHeader(title = "Text size") }
            item { TextSizeSlider(settings.textSize, onTextSize) }
            item { SectionHeader(title = "Background") }
            item {
                BackgroundChoice(
                    offered = AppBackground.entries.filter { it.isOffered(today) },
                    selected = AppBackground.named(settings.background, today),
                    accent = selectedAccent,
                    isDark = isDark,
                    onSelect = {
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onBackground(it.name)
                    },
                )
            }
            item { SectionHeader(title = "Accent color") }
            item {
                val accents = ApolloAccent.entries
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    accents.forEachIndexed { index, accent ->
                        val selected = accent == selectedAccent
                        SegmentedListItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    onAccent(accent.name)
                                }
                            },
                            shapes = ListItemDefaults.segmentedShapes(index, accents.size),
                            colors = ListItemDefaults.segmentedColors(containerColor = scheme.surfaceContainerHigh),
                            leadingContent = { AccentSwatch(accent, isDark) },
                            trailingContent = if (selected) {
                                {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = "Selected",
                                        tint = scheme.onSurface,
                                    )
                                }
                            } else {
                                null
                            },
                            supportingContent = accentSupporting(accent)?.let { supporting ->
                                {
                                    Text(
                                        text = supporting,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            },
                        ) {
                            Text(
                                text = accent.label,
                                style = if (selected) {
                                    MaterialTheme.typography.titleMediumEmphasized
                                } else {
                                    MaterialTheme.typography.titleMedium
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Applied when the finger lets go: resizing the page meanwhile would move the slider away from it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TextSizeSlider(size: Float, onChange: (Float) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var value by remember(size) { mutableFloatStateOf(size) }
    val percent = "${(value * 100).roundToInt()}%"
    // The theme already has the saved size in it.
    val body = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * (value / size), lineHeight = it.lineHeight * (value / size)) }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Messages will look like this.", style = body, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Text(percent, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
            }
            Slider(
                value = value,
                onValueChange = {
                    val step = (it * 10).roundToInt() / 10f
                    if (step != value) {
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        value = step
                    }
                },
                onValueChangeFinished = { if (value != size) onChange(value) },
                valueRange = TEXT_SIZES,
                steps = 6,
                modifier = Modifier.semantics {
                    contentDescription = "Text size"
                    stateDescription = percent
                },
            )
            if (size != 1f) {
                TextButton(onClick = { onChange(1f) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.align(Alignment.End)) { Text("Reset") }
            }
        }
    }
}

@Composable
private fun BackgroundChoice(
    offered: List<AppBackground>,
    selected: AppBackground,
    accent: ApolloAccent,
    isDark: Boolean,
    onSelect: (AppBackground) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val base = remember(accent, isDark, context) {
        apolloColorScheme(accent, isDark) ?: if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 4,
    ) {
        offered.forEach { background ->
            val chosen = background == selected
            val colors = remember(base, background, isDark) { background.applyTo(base, isDark) }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .selectable(selected = chosen, role = Role.RadioButton, onClick = { if (!chosen) onSelect(background) })
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Canvas(
                    Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surface)
                        .border(if (chosen) 3.dp else 1.dp, if (chosen) scheme.primary else scheme.outlineVariant, RoundedCornerShape(20.dp)),
                ) {
                    val line = Size(size.width * 0.5f, size.height * 0.16f)
                    val round = CornerRadius(line.height / 2)
                    drawRoundRect(colors.surfaceContainerHighest, Offset(size.width * 0.18f, size.height * 0.3f), line, round)
                    drawRoundRect(colors.primary, Offset(size.width * 0.32f, size.height * 0.54f), line, round)
                    if (background == AppBackground.NewYear) {
                        drawRocket(Rocket(Random(4)), 0.62f, if (isDark) Color(0xFFFFD166) else Color(0xFFD6336C), Offset(size.width * 0.72f, size.height * 0.26f))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = background.label,
                    style = if (chosen) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
                    color = if (chosen) scheme.onSurface else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        // Keeps the last row's tiles under the ones above.
        repeat((4 - offered.size % 4) % 4) { Spacer(Modifier.weight(1f)) }
    }
    if (AppBackground.NewYear in offered) {
        Text(
            text = "New Year has fireworks and is here until 10 January.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
    }
}

private fun accentSupporting(accent: ApolloAccent): String? = when (accent) {
    ApolloAccent.Default -> "Orange in light mode, blue in dark mode"
    ApolloAccent.Dynamic -> "Uses your Android colours"
    else -> null
}

/** The wallpaper's own colour, not the active theme's: the swatch must look the same whichever accent is selected. */
@Composable
internal fun wallpaperPrimary(isDark: Boolean): Color {
    val context = LocalContext.current
    return (if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary
}

@Composable
private fun AccentSwatch(accent: ApolloAccent, isDark: Boolean) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape),
    ) {
        when (accent) {
            ApolloAccent.Default -> Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val light = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(0f, h)
                    lineTo(w, h)
                    close()
                }
                val dark = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(w, 0f)
                    lineTo(w, h)
                    close()
                }
                drawPath(dark, DefaultSwatchDark)
                drawPath(light, DefaultSwatchLight)
            }
            ApolloAccent.Dynamic -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(wallpaperPrimary(isDark)),
            )
            ApolloAccent.Mono -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (isDark) Color.White else Color(0xFF181817)),
            )
            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(accent.swatch),
            )
        }
    }
}
