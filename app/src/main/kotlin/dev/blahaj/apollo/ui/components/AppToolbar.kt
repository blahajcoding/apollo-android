package dev.blahaj.apollo.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import dev.blahaj.apollo.ui.theme.reducedMotion
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.nav.Tab

@Composable
fun AppToolbar(
    selected: Tab,
    me: UserProfile?,
    chatsUnread: Int,
    requests: Int,
    onTab: (Tab) -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val alpha by animateFloatAsState(
        targetValue = if (imeVisible) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "toolbarAlpha",
    )
    val slide by animateFloatAsState(
        targetValue = if (imeVisible) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "toolbarSlide",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(128.dp)
            .graphicsLayer {
                this.alpha = alpha
                translationY = slide * 120.dp.toPx()
            }
            .background(
                Brush.verticalGradient(
                    colors = listOf(scheme.surface.copy(alpha = 0f), scheme.surface.copy(alpha = 0.9f)),
                ),
            ),
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            floatingActionButton = {
                FloatingToolbarDefaults.StandardFloatingActionButton(
                    onClick = onCreate,
                    shape = CircleShape,
                    containerColor = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = "New story",
                        modifier = Modifier.size(28.dp),
                    )
                }
            },
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                toolbarContainerColor = scheme.surfaceContainer,
                toolbarContentColor = scheme.onSurface,
                fabContainerColor = scheme.primaryContainer,
                fabContentColor = scheme.onPrimaryContainer,
            ),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ToolbarTab(
                    tab = Tab.Chats,
                    selected = selected == Tab.Chats,
                    label = if (chatsUnread > 0) "Chats, $chatsUnread unread" else "Chats",
                    badge = chatsUnread > 0,
                    icon = R.drawable.ic_chat_bubble,
                    selectedIcon = R.drawable.ic_chat_bubble_filled,
                    onTab = onTab,
                )
                ToolbarTab(
                    tab = Tab.Events,
                    selected = selected == Tab.Events,
                    label = "Events",
                    badge = false,
                    icon = R.drawable.ic_calendar_month,
                    selectedIcon = R.drawable.ic_calendar_month_filled,
                    onTab = onTab,
                )
                ToolbarTab(
                    tab = Tab.Search,
                    selected = selected == Tab.Search,
                    label = if (requests > 0) "Search, $requests friend requests" else "Search",
                    badge = requests > 0,
                    icon = R.drawable.ic_search,
                    selectedIcon = R.drawable.ic_search_filled,
                    onTab = onTab,
                )
                YouTab(
                    selected = selected == Tab.You,
                    me = me,
                    onClick = { onTab(Tab.You) },
                )
            }
        }
    }
}

@Composable
private fun ToolbarTab(
    tab: Tab,
    selected: Boolean,
    label: String,
    badge: Boolean,
    icon: Int,
    selectedIcon: Int,
    onTab: (Tab) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val width by animateDpAsState(
        targetValue = if (selected) 64.dp else 48.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "tabWidth",
    )
    val background by animateColorAsState(
        targetValue = if (selected) scheme.secondaryContainer else Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "tabFill",
    )
    val contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .height(48.dp)
            .width(width)
            .clip(CircleShape)
            .background(background)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = true,
                role = Role.Tab,
                onClick = { onTab(tab) },
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(if (selected) selectedIcon else icon),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(24.dp),
            )
            val reduced = reducedMotion()
            val motion = MaterialTheme.motionScheme
            AnimatedVisibility(
                visible = badge,
                enter = if (reduced) EnterTransition.None else scaleIn(initialScale = 0.5f, animationSpec = motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                exit = if (reduced) ExitTransition.None else scaleOut(targetScale = 0.5f, animationSpec = motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp),
            ) {
                Badge()
            }
        }
    }
}

@Composable
private fun YouTab(
    selected: Boolean,
    me: UserProfile?,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val width by animateDpAsState(
        targetValue = if (selected) 64.dp else 48.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "youTabWidth",
    )
    val background by animateColorAsState(
        targetValue = if (selected) scheme.secondaryContainer else Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "youTabFill",
    )
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .height(48.dp)
            .width(width)
            .clip(CircleShape)
            .background(background)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = true,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { contentDescription = "You" },
        contentAlignment = Alignment.Center,
    ) {
        if (me != null) {
            Avatar(
                userId = me.id,
                name = me.name,
                size = 28.dp,
                revision = me.revision,
                modifier = Modifier.clearAndSetSemantics { },
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_person),
                contentDescription = null,
                tint = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
