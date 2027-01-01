package dev.blahaj.apollo.ui.stories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.LabeledField
import java.util.UUID
import kotlinx.coroutines.launch

/** Adds someone else's [story] to mine, with a caption if I want one. */
@Composable
fun ReshareSheet(story: Story, authorName: String, onDismiss: () -> Unit) {
    val repo = LocalRepo.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var caption by rememberSaveable(story.id) { mutableStateOf("") }
    var posting by remember(story.id) { mutableStateOf(false) }
    // The same for every try, so that a lost answer doesn't post it twice.
    val clientId = rememberSaveable(story.id) { UUID.randomUUID().toString() }

    ApolloSheet(title = "Add to your story", onDismiss = { if (!posting) onDismiss() }) {
        Column(modifier = Modifier.fillMaxWidth().imePadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = (if (story.public) "Anyone can see it." else "Only your friends can see it.") +
                    " It ends when $authorName's story ends.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LabeledField(
                label = "Caption (optional)",
                value = caption,
                onValueChange = { caption = it },
                singleLine = false,
                enabled = !posting,
            )
            Button(
                onClick = {
                    posting = true
                    scope.launch {
                        repo.reshareStory(story, caption.trim(), clientId).fold(
                            onSuccess = {
                                snackbar.show("Added to your story")
                                onDismiss()
                            },
                            onFailure = {
                                posting = false
                                snackbar.show(it.userMessage())
                            },
                        )
                    }
                },
                enabled = !posting,
                shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(28.dp)),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                if (posting) ButtonLoading() else Text("Add")
            }
        }
    }
}
