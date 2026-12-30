package dev.blahaj.apollo.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ui.theme.MediaColors

data class Choice(
    val label: String,
    @DrawableRes val icon: Int? = null,
    @DrawableRes val selectedIcon: Int? = icon,
)

@Composable
fun ConnectedChoice(
    options: List<Choice>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onMedia: Boolean = false,
) {
    if (options.isEmpty()) return
    val fontScale = LocalDensity.current.fontScale
    if (fontScale >= 2f && options.size > 2) {
        val scheme = MaterialTheme.colorScheme
        Column(
            modifier = modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            options.forEachIndexed { index, option ->
                val checked = index == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .background(
                            if (onMedia) MediaColors.control else scheme.surfaceContainerHigh,
                            RoundedCornerShape(16.dp),
                        )
                        .selectable(
                            selected = checked,
                            role = Role.RadioButton,
                            onClick = { onSelect(index) },
                        )
                        .semantics { role = Role.RadioButton }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = checked, onClick = null)
                    if (fontScale < 1.5f) {
                        option.icon?.let { icon ->
                            Icon(
                                painter = painterResource(icon),
                                contentDescription = null,
                                modifier = Modifier.padding(start = 8.dp).size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (onMedia) MediaColors.onControl else scheme.onSurface,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
        return
    }
    val scheme = MaterialTheme.colorScheme
    val colors = if (onMedia) {
        ToggleButtonDefaults.colors(
            containerColor = MediaColors.control,
            contentColor = MediaColors.onControl,
            checkedContainerColor = MediaColors.controlSelected,
            checkedContentColor = MediaColors.onControlSelected,
        )
    } else {
        ToggleButtonDefaults.colors(
            containerColor = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
        )
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val checked = index == selected
            val shapes = when {
                options.size == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            val showIcon = fontScale < 1.5f && option.icon != null
            ToggleButton(
                checked = checked,
                onCheckedChange = { if (it && !checked) onSelect(index) },
                modifier = Modifier
                    .weight(1f)
                    .semantics { role = Role.RadioButton },
                buttonSize = ToggleButtonSize.Small,
                icon = if (showIcon) {
                    {
                        Icon(
                            painter = painterResource(if (checked) option.selectedIcon ?: option.icon!! else option.icon!!),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    null
                },
                shapes = shapes,
                colors = colors,
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text(
                    text = option.label,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
