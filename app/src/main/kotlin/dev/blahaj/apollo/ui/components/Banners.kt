package dev.blahaj.apollo.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.data.SyncStatus
import dev.blahaj.apollo.ui.LocalAuthActions
import dev.blahaj.apollo.ui.theme.MediaColors

@Composable
fun OfflineBanner(
    sync: SyncStatus,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val offline = sync as? SyncStatus.Offline
    val refreshError = (sync as? SyncStatus.Error)?.takeUnless {
        it.message.contains("session expired", ignoreCase = true)
    }
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = offline != null || refreshError != null,
        enter = expandVertically(animationSpec = motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(animationSpec = motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec()),
    ) {
        if (offline != null || refreshError != null) {
            val scheme = MaterialTheme.colorScheme
            val text = when {
                offline != null -> offlineBannerText(offline.message)
                else -> "Couldn't refresh. Showing older chats."
            }
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainerHighest)
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(if (offline != null) R.drawable.ic_cloud_off else R.drawable.ic_error),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text("Retry") }
            }
        }
    }
}

/** Never surface raw exception text (DNS, timeouts); only curated "Showing ..." wording from the repository is kept. */
internal fun offlineBannerText(message: String): String {
    val raw = message.trim()
    return when {
        raw.isEmpty() -> "You're offline."
        raw.startsWith("Showing ", ignoreCase = true) -> "You're offline. $raw"
        raw.startsWith("You're offline", ignoreCase = true) &&
            raw.contains("Showing ", ignoreCase = true) -> raw
        else -> "You're offline."
    }
}

@Composable
fun DemoChip(
    modifier: Modifier = Modifier,
    media: Boolean = false,
) {
    var showSheet by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val bg = if (media) MediaColors.control else scheme.secondaryContainer
    val fg = if (media) MediaColors.onControl else scheme.onSecondaryContainer
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = { showSheet = true })
            .semantics { contentDescription = "Demo mode. Sample data." },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(24.dp)
                .clip(CircleShape)
                .background(bg)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Demo",
                style = MaterialTheme.typography.labelMediumEmphasized,
                color = fg,
                maxLines = 1,
            )
        }
    }
    if (showSheet) {
        val auth = LocalAuthActions.current
        ApolloSheet(
            title = "You're in the demo",
            onDismiss = { showSheet = false },
        ) {
            Text(
                text = "These people and messages are made up. Nothing you do is sent to Apollo.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    showSheet = false
                    auth.exitDemo()
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Sign in") }
            TextButton(
                onClick = { showSheet = false },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Keep exploring") }
        }
    }
}

@Composable
fun SkeletonRows(count: Int, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }
            .clearAndSetSemantics { contentDescription = "Loading" },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(count) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(72.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainerHigh)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHighest),
                )
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .width(140.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(scheme.surfaceContainerHighest),
                    )
                    Box(
                        modifier = Modifier
                            .width(210.dp)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(scheme.surfaceContainerHighest),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CenterLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        ContainedLoadingIndicator(
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = "Loading" },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ButtonLoading() {
    LoadingIndicator(
        modifier = Modifier
            .size(24.dp)
            .semantics { contentDescription = "Loading" },
    )
}
