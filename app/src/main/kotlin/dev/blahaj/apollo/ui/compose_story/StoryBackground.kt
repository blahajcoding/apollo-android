package dev.blahaj.apollo.ui.compose_story

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.emberBrush
import java.time.LocalDate
import java.time.Month
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** What a story without a photo is written on. Drafts keep the name, so don't rename one. All are dark enough for white text. */
enum class StoryBackground(val label: String, private val colors: List<Color> = emptyList()) {
    /** Apollo's own, which it also draws itself for a plain text story. */
    Ember("Ember"),
    Ocean("Ocean", listOf(Color(0xFF1B3FAE), Color(0xFF2A78DD), Color(0xFF1F8FB8))),
    Forest("Forest", listOf(Color(0xFF0E4F40), Color(0xFF238060), Color(0xFF4E8F3E))),
    Violet("Violet", listOf(Color(0xFF43279E), Color(0xFF7A4BD8), Color(0xFFA24BC4))),
    Berry("Berry", listOf(Color(0xFF7D1B55), Color(0xFFCC3A78), Color(0xFFE0506A))),
    Dusk("Dusk", listOf(Color(0xFF232A5C), Color(0xFF70407F), Color(0xFFC9605F))),
    Cocoa("Cocoa", listOf(Color(0xFF3B241B), Color(0xFF6E4532), Color(0xFF94623F))),
    Ink("Ink", listOf(Color(0xFF2B2B2E), Color(0xFF0E0E10))),

    /** Around the turn of the year only. */
    NewYear("New Year", listOf(Color(0xFF080C26), Color(0xFF1B1747), Color(0xFF46205F))),
    ;

    fun isOffered(today: LocalDate): Boolean = this != NewYear ||
        (today.month == Month.DECEMBER && today.dayOfMonth >= 27) || (today.month == Month.JANUARY && today.dayOfMonth <= 10)

    fun brush(width: Float, height: Float): Brush =
        if (this == Ember) emberBrush(width, height) else Brush.linearGradient(colors, Offset(width * 0.25f, 0f), Offset(width * 0.75f, height))

    companion object {
        fun named(name: String): StoryBackground = entries.firstOrNull { it.name == name } ?: Ember
    }
}

/** No photo and no layout of its own: the chosen background is what you see. */
val StoryDraft.showsBackground: Boolean get() = backgroundImagePath == null && layout == null

/** Used for the preview and the posted picture alike, so every size is a fraction of the story's. */
internal fun DrawScope.drawStoryBackground(background: StoryBackground) {
    drawRect(background.brush(size.width, size.height))
    if (background == StoryBackground.NewYear) drawFireworks()
}

private class Burst(val x: Float, val y: Float, val reach: Float, val rays: Int, val color: Color)

/** Above and below the middle, where the words start out. */
private val BURSTS = listOf(
    Burst(0.27f, 0.17f, 0.25f, 22, Color(0xFFFFD166)),
    Burst(0.76f, 0.25f, 0.19f, 18, Color(0xFFFF6B9D)),
    Burst(0.62f, 0.09f, 0.11f, 14, Color(0xFF6BCBFF)),
    Burst(0.74f, 0.79f, 0.22f, 20, Color(0xFF8C9CFF)),
    Burst(0.24f, 0.74f, 0.15f, 16, Color(0xFF7CE0A3)),
    Burst(0.42f, 0.9f, 0.1f, 14, Color(0xFFFFB86B)),
)

private fun DrawScope.drawFireworks() {
    val w = size.width
    val random = Random(2027)
    repeat(70) {
        val at = Offset(random.nextFloat() * w, random.nextFloat() * size.height)
        drawCircle(Color.White.copy(alpha = 0.15f + random.nextFloat() * 0.4f), w * (0.001f + random.nextFloat() * 0.0018f), at)
    }
    for (burst in BURSTS) {
        val middle = Offset(burst.x * w, burst.y * size.height)
        val reach = burst.reach * w
        drawCircle(Brush.radialGradient(listOf(burst.color.copy(alpha = 0.28f), Color.Transparent), middle, reach * 1.2f), reach * 1.2f, middle)
        for (ring in 0..1) repeat(burst.rays) { ray ->
            val angle = ((ray + ring * 0.5f) / burst.rays * 2 * PI).toFloat()
            val length = reach * (if (ring == 0) 1f else 0.6f) * (0.9f + random.nextFloat() * 0.1f)
            val way = Offset(cos(angle), sin(angle))
            // Sparks sink a little on their way out.
            val end = middle + way * length + Offset(0f, length * 0.08f)
            val start = middle + way * (length * 0.38f)
            val stroke = w * if (ring == 0) 0.005f else 0.0035f
            drawLine(Brush.linearGradient(listOf(burst.color.copy(alpha = 0f), burst.color), start, end), start, end, stroke, StrokeCap.Round)
            drawCircle(if (ring == 0) Color.White else burst.color, stroke * 0.9f, end)
        }
    }
}

@Composable
internal fun StoryBackgroundStrip(
    selected: StoryBackground,
    onSelect: (StoryBackground) -> Unit,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now(),
) {
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .background(MediaColors.control)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // First while it is there, or nobody would find it at the end of the row.
        StoryBackground.entries.filter { it.isOffered(today) || it == selected }.sortedByDescending { it == StoryBackground.NewYear }.forEach { background ->
            val chosen = background == selected
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .selectable(selected = chosen, role = Role.RadioButton) { onSelect(background) }
                    .semantics { contentDescription = "${background.label} background" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .drawBehind { drawRect(background.brush(size.width, size.height)) }
                        .border(if (chosen) 3.dp else 1.dp, Color.White.copy(alpha = if (chosen) 1f else 0.4f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    val icon = if (chosen) R.drawable.ic_check else R.drawable.ic_celebration.takeIf { background == StoryBackground.NewYear }
                    if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
