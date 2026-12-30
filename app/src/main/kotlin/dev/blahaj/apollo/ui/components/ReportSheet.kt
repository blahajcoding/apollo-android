package dev.blahaj.apollo.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.REPORT_REASONS
import dev.blahaj.apollo.ui.theme.reducedMotion

/**
 * Shared moderation report sheet for messages, stories, profiles, and events.
 * Requires the user to pick a reason and explicitly tap Submit report.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReportSheet(
    title: String,
    subtitle: String = "Choose a reason to send this to Apollo's review team.",
    submitting: Boolean = false,
    onSubmit: (reason: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val reduced = reducedMotion()
    val scheme = MaterialTheme.colorScheme
    val colorSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastEffectsSpec<Color>()
    var selected by remember { mutableStateOf(REPORT_REASONS.first()) }
    ApolloSheet(title = title, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            for (reason in REPORT_REASONS) {
                val isSelected = selected == reason
                val rowBg by animateColorAsState(
                    targetValue = if (isSelected) scheme.secondaryContainer.copy(alpha = 0.55f) else Color.Transparent,
                    animationSpec = colorSpec,
                    label = "reportReasonBg",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(rowBg)
                        .clickable(enabled = !submitting) { selected = reason }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = isSelected,
                        onClick = if (submitting) null else ({ selected = reason }),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(reason, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                shapes = ButtonDefaults.shapes(),
                onClick = { onSubmit(selected) },
                enabled = !submitting,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.error,
                    contentColor = scheme.onError,
                ),
            ) {
                Text(if (submitting) "Sending report..." else "Submit report")
            }
        }
    }
}
