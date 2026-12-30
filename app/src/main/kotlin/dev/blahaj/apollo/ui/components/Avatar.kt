package dev.blahaj.apollo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.text.BreakIterator
import java.util.Locale
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.theme.LocalExtendedColors

@Composable
fun Avatar(
    userId: String,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    revision: String? = null,
    online: Boolean = false,
    ringColor: Color? = null,
) {
    val model = LocalRepo.current.avatarModel(userId, revision)
    val scheme = MaterialTheme.colorScheme
    val description = if (online) "$name, online" else name
    Box(
        modifier = modifier
            .size(size)
            .then(if (ringColor != null) Modifier.border(2.dp, ringColor, CircleShape) else Modifier)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(scheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            val letter = firstLetter(name)
            Text(
                text = letter,
                color = scheme.onSecondaryContainer,
                style = MaterialTheme.typography.titleLargeEmphasized.copy(
                    fontSize = (size.value * 0.4f).sp,
                    lineHeight = (size.value * 0.46f).sp,
                ),
                textAlign = TextAlign.Center,
            )
            if (model != null) {
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (online) {
            val border = scheme.surface
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(LocalExtendedColors.current.presence)
                    .border(3.dp, border, CircleShape),
            )
        }
    }
}

@Composable
fun GroupAvatar(
    people: List<UserProfile>,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val sub = size * 0.68f
    Box(modifier = modifier.size(size)) {
        val first = people.getOrNull(0)
        val second = people.getOrNull(1)
        when {
            first == null -> Box(
                Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            )
            second == null -> Avatar(first.id, first.name, size, revision = first.revision)
            else -> {
                Avatar(
                    userId = first.id,
                    name = first.name,
                    size = sub,
                    revision = first.revision,
                    modifier = Modifier.align(Alignment.TopStart),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(sub)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                ) {
                    Avatar(
                        userId = second.id,
                        name = second.name,
                        size = sub,
                        revision = second.revision,
                        modifier = Modifier.offset(1.dp, 1.dp),
                    )
                }
            }
        }
    }
}

/** First user-visible character (a full grapheme, so emoji and surrogate pairs stay whole). */
internal fun firstGrapheme(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return ""
    val iterator = BreakIterator.getCharacterInstance()
    iterator.setText(trimmed)
    val end = iterator.next()
    return if (end == BreakIterator.DONE) "" else trimmed.substring(0, end)
}

internal fun firstLetter(name: String): String {
    val grapheme = firstGrapheme(name)
    return if (grapheme.isEmpty()) "?" else grapheme.uppercase(Locale.ROOT)
}
