package dev.blahaj.apollo.ui.compose_story

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.reducedMotion
import kotlinx.coroutines.launch

/** How long the story stays on screen after it is posted, before it goes to your story ring. */
const val POSTED_MOMENT_MS = 1200L

/** A badge that springs in and ticks itself: the story is up. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PostedMoment(label: String, modifier: Modifier = Modifier) {
    val reduced = reducedMotion()
    val pop = remember { Animatable(if (reduced) 1f else 0f) }
    val tick = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        launch { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)) }
        launch { tick.animateTo(1f, tween(durationMillis = 320, delayMillis = 180, easing = FastOutSlowInEasing)) }
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(112.dp)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                    rotationZ = (pop.value - 1f) * 120f
                }
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(MediaColors.controlSelected),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(52.dp)) {
                val whole = Path().apply {
                    moveTo(size.width * 0.12f, size.height * 0.54f)
                    lineTo(size.width * 0.4f, size.height * 0.8f)
                    lineTo(size.width * 0.9f, size.height * 0.24f)
                }
                val measure = PathMeasure().apply { setPath(whole, false) }
                val drawn = Path()
                measure.getSegment(0f, measure.length * tick.value, drawn, true)
                if (tick.value > 0f) {
                    drawPath(
                        drawn,
                        MediaColors.onControlSelected,
                        style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MediaColors.onControl,
            modifier = Modifier
                .graphicsLayer { alpha = tick.value }
                .clip(CircleShape)
                .background(MediaColors.control)
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Assertive },
        )
    }
}
