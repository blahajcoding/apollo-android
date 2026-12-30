package dev.blahaj.apollo.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.nav.LocalPaneBack
import dev.blahaj.apollo.ui.nav.PaneBack
import dev.blahaj.apollo.ui.nav.pageInset
import dev.blahaj.apollo.ui.theme.MediaColors

@Composable
fun ApolloTopBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    modifier: Modifier = Modifier,
    large: Boolean = true,
    subtitle: String? = null,
    close: Boolean = false,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val collapsed = scrollBehavior != null && scrollBehavior.state.collapsedFraction > 0.5f
    val titleStyle = if (collapsed) {
        MaterialTheme.typography.titleLargeEmphasized
    } else {
        MaterialTheme.typography.displaySmallEmphasized
    }
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = scheme.surface,
        scrolledContainerColor = scheme.surfaceContainer,
    )
    val titleContent: @Composable () -> Unit = {
        Text(
            text = title,
            style = titleStyle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val subtitleContent: (@Composable () -> Unit)? = subtitle?.let {
        {
            Text(
                text = it,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
    val navigationIcon: @Composable () -> Unit = {
        val pane = LocalPaneBack.current
        val cross = close || pane == PaneBack.Close
        if (onBack != null && (close || pane != PaneBack.Hidden)) {
            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    painter = painterResource(if (cross) R.drawable.ic_close else R.drawable.ic_arrow_back),
                    contentDescription = if (cross) "Close" else "Back",
                )
            }
        }
    }
    val actionsContent: @Composable RowScope.() -> Unit = {
        Row(
            modifier = Modifier.padding(end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
    }
    // The bar itself stays as wide as the page; what's in it lines up with the list below.
    val windowInsets = TopAppBarDefaults.windowInsets.add(WindowInsets(left = pageInset, right = pageInset))
    if (large) {
        LargeFlexibleTopAppBar(
            title = titleContent,
            modifier = modifier,
            subtitle = subtitleContent,
            navigationIcon = navigationIcon,
            actions = actionsContent,
            colors = colors,
            windowInsets = windowInsets,
            scrollBehavior = scrollBehavior,
        )
    } else {
        MediumFlexibleTopAppBar(
            title = titleContent,
            modifier = modifier,
            subtitle = subtitleContent,
            navigationIcon = navigationIcon,
            actions = actionsContent,
            colors = colors,
            windowInsets = windowInsets,
            scrollBehavior = scrollBehavior,
        )
    }
}

@Composable
fun BarAction(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    badge: Boolean = false,
    enabled: Boolean = true,
) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        enabled = enabled,
    ) {
        if (badge) {
            BadgedBox(badge = { Badge() }) {
                Icon(painterResource(icon), contentDescription = label)
            }
        } else {
            Icon(painterResource(icon), contentDescription = label)
        }
    }
}

@Composable
fun MediaIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MediaColors.control)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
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
