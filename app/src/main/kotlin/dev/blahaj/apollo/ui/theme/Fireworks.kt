package dev.blahaj.apollo.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.blahaj.apollo.ui.nav.LocalPageOnTop
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

/** Whether pages have fireworks behind them. */
val LocalFireworks = staticCompositionLocalOf { false }

private val SPARKS = listOf(Color(0xFFFFD166), Color(0xFFFF6B9D), Color(0xFF6BCBFF), Color(0xFFB79CFF), Color(0xFF7CE0A3))
private val SPARKS_ON_LIGHT = listOf(Color(0xFFD99A00), Color(0xFFD6336C), Color(0xFF1C7ED6), Color(0xFF7048E8), Color(0xFF2B8A3E))

private const val RISE = 0.35f
private const val ROCKET_MS = 2_400

internal class Rocket(random: Random) {
    val x = 0.15f + random.nextFloat() * 0.7f
    val y = 0.18f + random.nextFloat() * 0.4f
    val color = random.nextInt(SPARKS.size)
    val rays = random.nextInt(14, 21)
    val reach = 0.16f + random.nextFloat() * 0.12f
    val turn = random.nextFloat()
}

/** The page's own colour, for a Scaffold whose container is transparent. Behind the content, with the fireworks when they are on. */
@Composable
fun Modifier.pageBackground(): Modifier {
    val surface = MaterialTheme.colorScheme.surface
    if (!LocalFireworks.current) return drawBehind { drawRect(surface) }
    val colors = if (surface.luminance() < 0.5f) SPARKS else SPARKS_ON_LIGHT
    val still = reducedMotion()
    val onTop = LocalPageOnTop.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var rocket by remember { mutableStateOf(Rocket(Random(2027))) }
    val progress = remember { Animatable(if (still) 0.7f else 1f) }
    LaunchedEffect(still, onTop, lifecycle) {
        if (still || !onTop) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                // Nothing is drawn in between, which spares the battery.
                delay(Random.nextLong(500, 2_200))
                rocket = Rocket(Random.Default)
                progress.snapTo(0f)
                progress.animateTo(1f, tween(ROCKET_MS, easing = LinearEasing))
            }
        }
    }
    return drawBehind {
        drawRect(surface)
        drawRocket(rocket, progress.value, colors[rocket.color])
    }
}

/** Kept faint: text has to stay readable on top. */
internal fun DrawScope.drawRocket(
    rocket: Rocket,
    progress: Float,
    color: Color,
    top: Offset = Offset(rocket.x * size.width, rocket.y * size.height),
) {
    if (progress <= 0f || progress >= 1f) return
    if (progress < RISE) {
        val risen = 1f - (1f - progress / RISE).let { it * it }
        val y = size.height + (top.y - size.height) * risen
        drawLine(color.copy(alpha = 0.4f), Offset(top.x, y), Offset(top.x, y + 28.dp.toPx() * (1f - risen) + 4.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
        return
    }
    val t = (progress - RISE) / (1f - RISE)
    val spread = 1f - (1f - t) * (1f - t) * (1f - t)
    val fade = (1f - t) * 0.7f
    val fall = t * t * 36.dp.toPx()
    repeat(rocket.rays) { ray ->
        val angle = ((ray + rocket.turn) / rocket.rays * 2 * PI).toFloat()
        val reach = rocket.reach * size.minDimension * (if (ray % 2 == 0) 1f else 0.62f) * spread
        val way = Offset(cos(angle), sin(angle))
        val end = top + way * reach + Offset(0f, fall)
        drawLine(color.copy(alpha = fade), top + way * (reach * (0.55f + 0.4f * t)) + Offset(0f, fall * 0.8f), end, 2.dp.toPx(), StrokeCap.Round)
        drawCircle(color.copy(alpha = fade), 2.dp.toPx(), end)
    }
}
