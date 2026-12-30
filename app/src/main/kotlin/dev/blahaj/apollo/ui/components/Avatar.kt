package dev.blahaj.apollo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.roomPeople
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

/** A group's photo, or the faces of up to three people in it (you included, as on iPhone). */
@Composable
fun RoomAvatar(
    room: Room,
    me: UserProfile?,
    friends: List<UserProfile>,
    size: Dp,
    modifier: Modifier = Modifier,
    showPhoto: Boolean = true,
) {
    val people = roomPeople(room, me?.id, friends)
    val faces = if (me != null && room.pastGroup != true) people.take(2) + me + people.drop(2) else people
    GroupAvatar(faces, size, modifier, photo = if (showPhoto) LocalRepo.current.groupPhotoModel(room) else null)
}

@Composable
fun GroupAvatar(
    people: List<UserProfile>,
    size: Dp,
    modifier: Modifier = Modifier,
    photo: Any? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val faces = people.take(3)
    Box(modifier = modifier.size(size)) {
        when (faces.size) {
            0 -> Box(
                Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(scheme.secondaryContainer),
            )
            1 -> Avatar(faces[0].id, faces[0].name, size, revision = faces[0].revision)
            else -> {
                val trio = faces.size == 3
                val face = size * if (trio) 0.56f else 0.68f
                val places = if (trio) {
                    listOf(Alignment.TopCenter, Alignment.BottomStart, Alignment.BottomEnd)
                } else {
                    listOf(Alignment.TopStart, Alignment.BottomEnd)
                }
                faces.forEachIndexed { index, person ->
                    Box(
                        modifier = Modifier
                            .align(places[index])
                            .size(face)
                            .clip(CircleShape)
                            .background(scheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        // The gap around each face keeps overlapping ones apart.
                        Avatar(person.id, person.name, face - if (index == 0) 0.dp else 4.dp, revision = person.revision)
                    }
                }
            }
        }
        if (photo != null) {
            AsyncImage(
                model = photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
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
