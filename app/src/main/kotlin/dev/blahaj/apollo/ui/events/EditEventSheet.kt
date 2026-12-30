package dev.blahaj.apollo.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.EditEventOptions
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.ui.components.ApolloSheet
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val EDIT_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditEventSheet(
    event: MeetupEvent,
    saving: Boolean,
    onSave: (EditEventOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    val initialDateText = remember(event.id, event.date) {
        LocalDateTime.ofInstant(Instant.ofEpochSecond(event.date.epochSeconds), zone).format(EDIT_DATE_FMT)
    }
    var title by remember(event.id) { mutableStateOf(event.title) }
    var location by remember(event.id) { mutableStateOf(event.location.orEmpty()) }
    var dateText by remember(event.id) { mutableStateOf(initialDateText) }
    var visibility by remember(event.id) {
        mutableStateOf(if (event.visibility?.equals("public", ignoreCase = true) == true) "public" else "private")
    }
    var removePhoto by remember(event.id) { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    ApolloSheet(title = "Edit event", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it; validationError = null },
                label = { Text("Title") },
                singleLine = true,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = location,
                onValueChange = { location = it; validationError = null },
                label = { Text("Location") },
                singleLine = true,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = dateText,
                onValueChange = { dateText = it; validationError = null },
                label = { Text("Date & time (YYYY-MM-DD HH:mm)") },
                singleLine = true,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Visibility", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = visibility == "public",
                        onClick = { visibility = "public" },
                        enabled = !saving,
                        label = { Text("Public") },
                    )
                    FilterChip(
                        selected = visibility == "private",
                        onClick = { visibility = "private" },
                        enabled = !saving,
                        label = { Text("Private") },
                    )
                }
            }
            if (!event.image.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Remove cover photo", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = removePhoto, onCheckedChange = { removePhoto = it }, enabled = !saving)
                }
            }
            validationError?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(4.dp))
            Button(
                shapes = ButtonDefaults.shapes(),
                enabled = !saving && title.isNotBlank() && location.isNotBlank(),
                onClick = {
                    val rev = event.revision
                    if (rev == null) {
                        validationError = "Reopen this event to edit it."
                        return@Button
                    }
                    val epochSeconds = runCatching {
                        LocalDateTime.parse(dateText.trim(), EDIT_DATE_FMT).atZone(zone).toEpochSecond()
                    }.getOrNull()
                    if (epochSeconds == null) {
                        validationError = "Use format YYYY-MM-DD HH:mm."
                        return@Button
                    }
                    onSave(
                        EditEventOptions(
                            eventId = event.id,
                            revision = rev,
                            title = title.trim(),
                            location = location.trim(),
                            date = epochSeconds,
                            visibility = visibility,
                            latitude = event.latitude,
                            longitude = event.longitude,
                            removePhoto = removePhoto.takeIf { it },
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (saving) "Saving..." else "Save changes")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
