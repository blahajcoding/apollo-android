package dev.blahaj.apollo.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import dev.blahaj.apollo.ui.components.m3PressScale
import dev.blahaj.apollo.ui.theme.reducedMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.blahaj.apollo.client.GifItem
import dev.blahaj.apollo.client.GifSource
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.components.ApolloSheet
import dev.blahaj.apollo.ui.components.CenterLoading

@Composable
fun GifPickerSheet(
    repo: ApolloRepository,
    giphyApiKey: String,
    onSaveGiphyKey: (String) -> Unit,
    onPickGif: (GifItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<GifItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showKeyInput by remember { mutableStateOf(false) }
    var keyDraft by remember(giphyApiKey) { mutableStateOf(giphyApiKey) }

    LaunchedEffect(query, giphyApiKey) {
        loading = true
        error = null
        repo.searchGifs(query = query, apiKey = giphyApiKey.takeIf { it.isNotBlank() }, limit = 24)
            .onSuccess { list ->
                items = list
                loading = false
            }
            .onFailure { err ->
                error = err.message ?: "Couldn't load GIFs."
                loading = false
            }
    }

    ApolloSheet(title = "GIFs", onDismiss = onDismiss) {
        val reduced = reducedMotion()
        val motion = MaterialTheme.motionScheme
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(if (giphyApiKey.isBlank()) "Search animated emoji..." else "Search Giphy...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (giphyApiKey.isBlank()) "Built-in animated emoji (no key needed)" else "Giphy search enabled",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { showKeyInput = !showKeyInput }) {
                    Text(if (showKeyInput) "Hide Giphy key" else "Giphy API key")
                }
            }
            AnimatedVisibility(
                visible = showKeyInput,
                enter = if (reduced) EnterTransition.None else expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                exit = if (reduced) ExitTransition.None else shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = keyDraft,
                            onValueChange = { keyDraft = it },
                            placeholder = { Text("Paste your own Giphy API key") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            onSaveGiphyKey(keyDraft.trim())
                            showKeyInput = false
                        }) {
                            Text("Save")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            when {
                loading -> Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                    CenterLoading()
                }
                error != null -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                }
                items.isEmpty() -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    Text("No GIFs found", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().height(300.dp),
                ) {
                    items(items, key = { it.id }) { gif ->
                        val interaction = remember { MutableInteractionSource() }
                        Column(
                            modifier = Modifier
                                .m3PressScale(interaction, pressedScale = 0.94f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable(
                                    interactionSource = interaction,
                                    indication = LocalIndication.current,
                                ) { onPickGif(gif) }
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (gif.source == GifSource.NOTO && gif.emoji != null) {
                                Text(gif.emoji!!, fontSize = 32.sp)
                            } else {
                                AsyncImage(
                                    model = gif.previewUrl,
                                    contentDescription = gif.title.ifBlank { "GIF" },
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = gif.title.ifBlank { gif.id },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
