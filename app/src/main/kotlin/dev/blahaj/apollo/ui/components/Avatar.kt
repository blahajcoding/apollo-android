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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.BreakIterator
import java.util.Locale
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.groupSize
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
        FadingImage(
            model = model,
            modifier = Modifier.fillMaxSize().clip(CircleShape),
            fallback = {
                Box(
                    modifier = Modifier.fillMaxSize().background(scheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = firstLetter(name),
                        color = scheme.onSecondaryContainer,
                        style = MaterialTheme.typography.titleLargeEmphasized.copy(
                            fontSize = (size.value * 0.4f).sp,
                            lineHeight = (size.value * 0.46f).sp,
                        ),
                        textAlign = TextAlign.Center,
                    )
                }
            },
        )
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

/** A group's photo, or the faces of people in it (you included, as on iPhone). */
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
    GroupAvatar(
        people = faces,
        size = size,
        modifier = modifier,
        photo = if (showPhoto) LocalRepo.current.groupPhotoModel(room) else null,
        total = maxOf(groupSize(room, me?.id), faces.size),
    )
}

/** [total] is everyone in the group, also those whose profile isn't known. */
@Composable
fun GroupAvatar(
    people: List<UserProfile>,
    size: Dp,
    modifier: Modifier = Modifier,
    photo: Any? = null,
    total: Int = people.size,
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        if (photo == null) {
            GroupFaces(people, total, size)
        } else {
            // The faces only stand in for a photo that can't be loaded; behind one they would stick out.
            FadingImage(
                model = photo,
                background = Color.Transparent,
                modifier = Modifier.fillMaxSize(),
                imageModifier = Modifier.clip(CircleShape),
                fallback = { GroupFaces(people, total, size) },
            )
        }
    }
}

/** Up to four faces; in a larger group the fourth place counts the others. */
@Composable
private fun GroupFaces(people: List<UserProfile>, total: Int, size: Dp) {
    val scheme = MaterialTheme.colorScheme
    val faces = people.take(if (total > 4) 3 else 4)
    val more = if (total > 4) total - faces.size else 0
    val count = faces.size + if (more > 0) 1 else 0
    Box(Modifier.size(size)) {
        when {
            faces.isEmpty() -> Box(
                Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(scheme.secondaryContainer),
            )
            count == 1 -> Avatar(faces[0].id, faces[0].name, size, revision = faces[0].revision)
            else -> {
                val face = size * when (count) {
                    2 -> 0.68f
                    3 -> 0.56f
                    else -> 0.52f
                }
                val places = when (count) {
                    2 -> listOf(Alignment.TopStart, Alignment.BottomEnd)
                    3 -> listOf(Alignment.TopCenter, Alignment.BottomStart, Alignment.BottomEnd)
                    else -> listOf(Alignment.TopStart, Alignment.TopEnd, Alignment.BottomStart, Alignment.BottomEnd)
                }
                // The gap around each face keeps overlapping ones apart.
                val gap = if (count == 4) size * 0.04f else 4.dp
                repeat(count) { index ->
                    Box(
                        modifier = Modifier
                            .align(places[index])
                            .size(face)
                            .clip(CircleShape)
                            .background(scheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        val inner = face - if (index == 0 && count < 4) 0.dp else gap
                        val person = faces.getOrNull(index)
                        if (person != null) {
                            Avatar(person.id, person.name, inner, revision = person.revision)
                        } else {
                            MorePeople(more, inner)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MorePeople(count: Int, size: Dp) {
    val scheme = MaterialTheme.colorScheme
    val label = "+${count.coerceAtMost(99)}"
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(scheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        // Sized by the circle, not by the font setting: it is part of a picture.
        val font = with(LocalDensity.current) { (size * if (label.length > 2) 0.42f else 0.5f).toSp() }
        Text(
            text = label,
            color = scheme.onSecondaryContainer,
            style = MaterialTheme.typography.labelLargeEmphasized.copy(fontSize = font, lineHeight = font, letterSpacing = 0.sp),
            maxLines = 1,
            softWrap = false,
        )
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
