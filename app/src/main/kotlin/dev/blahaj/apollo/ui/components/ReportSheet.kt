package dev.blahaj.apollo.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.REPORT_REASONS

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
    var selected by remember { mutableStateOf(REPORT_REASONS.first()) }
    ApolloSheet(title = title, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            for (reason in REPORT_REASONS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !submitting) { selected = reason }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected == reason,
                        onClick = if (submitting) null else ({ selected = reason }),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(reason, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                shapes = ButtonDefaults.shapes(),
                onClick = { onSubmit(selected) },
                enabled = !submitting,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(if (submitting) "Sending report..." else "Submit report")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
