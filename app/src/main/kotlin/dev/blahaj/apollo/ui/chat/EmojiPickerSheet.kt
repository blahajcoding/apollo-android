package dev.blahaj.apollo.ui.chat

import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.viewinterop.AndroidView
import androidx.emoji2.emojipicker.EmojiPickerView
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ui.components.ApolloSheet

/** Every emoji the phone can show, with skin tones and the ones used recently. */
@Composable
internal fun EmojiPickerSheet(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val pick by rememberUpdatedState(onPick)
    val dark = MaterialTheme.colorScheme.surfaceContainer.luminance() < 0.5f
    ApolloSheet(title = "React", onDismiss = onDismiss, fullHeight = true, scrolls = false) {
        key(dark) {
            AndroidView(
                factory = { context ->
                    val theme = if (dark) R.style.Theme_Apollo_EmojiPicker_Dark else R.style.Theme_Apollo_EmojiPicker_Light
                    EmojiPickerView(ContextThemeWrapper(context, theme)).apply {
                        setOnEmojiPickedListener { pick(it.emoji) }
                    }
                },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}
