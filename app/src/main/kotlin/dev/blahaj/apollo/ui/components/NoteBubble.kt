package dev.blahaj.apollo.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun NoteBubble(
    text: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val shape = RoundedCornerShape(if (large) 20.dp else 16.dp)
    if (large) {
        Surface(
            shape = shape,
            color = container,
            modifier = modifier,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        return
    }
    val tailReserve = 13.dp
    Column(
        modifier = modifier.drawBehind {
            val bubbleHeight = size.height - tailReserve.toPx()
            val startX = size.width * 0.25f
            val bigRadius = 5.dp.toPx()
            val smallRadius = 2.5.dp.toPx()
            val bigX = startX.coerceAtMost((size.width - 17.dp.toPx()).coerceAtLeast(0f)) + bigRadius
            drawCircle(
                color = container,
                radius = bigRadius,
                center = Offset(bigX, bubbleHeight + bigRadius),
            )
            drawCircle(
                color = container,
                radius = smallRadius,
                center = Offset(bigX + 13.dp.toPx(), bubbleHeight + 5.dp.toPx() + smallRadius),
            )
        },
    ) {
        Surface(
            shape = shape,
            color = container,
            shadowElevation = 2.dp,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(tailReserve))
    }
}
