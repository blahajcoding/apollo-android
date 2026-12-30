package dev.blahaj.apollo.ui.home

import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ChatMarks
import dev.blahaj.apollo.data.StoryFilter
import dev.blahaj.apollo.data.StorySort
import dev.blahaj.apollo.data.lastMessage
import dev.blahaj.apollo.data.relativeTime
import dev.blahaj.apollo.data.roomPeople
import dev.blahaj.apollo.data.roomPreview
import dev.blahaj.apollo.data.roomTitle
import dev.blahaj.apollo.ui.components.RingState

data class HomeTile(
    val key: String,
    val owner: UserProfile,
    val story: Story?,
    val note: Note?,
    val isMe: Boolean,
    val state: RingState,
    val noteText: String?,
    val label: String,
    val openStoryId: String? = null,
)

data class HomeRow(
    val key: String,
    val room: Room? = null,
    val profile: UserProfile? = null,
    val people: List<UserProfile> = emptyList(),
    val title: String,
    val supporting: String,
    val unread: Boolean = false,
    val online: Boolean = false,
    val typing: Boolean = false,
    val timeLabel: String? = null,
    val isGroup: Boolean = false,
    val pinned: Boolean = false,
    /** Marked as unread here, not by a new message. */
    val markedUnread: Boolean = false,
)

fun isOnline(profile: UserProfile?, now: Long): Boolean {
    val seen = profile?.lastSeen?.epochSeconds ?: return false
    val diff = now - seen
    return diff in -5..299
}

/** The oldest unseen story for a person tile, or their newest story when all are seen. */
fun storyIdToOpen(stories: List<Story>, authorId: String): String? {
    val authored = stories.filter { it.author == authorId }
    if (authored.isEmpty()) return null
    val oldestUnseen = authored
        .filter { !it.viewed }
        .minWithOrNull(compareBy<Story> { it.created.epochSeconds }.thenBy { it.id })
    if (oldestUnseen != null) return oldestUnseen.id
    return authored.maxWithOrNull(compareBy<Story> { it.created.epochSeconds }.thenBy { it.id })?.id
}

fun ownHomeTile(me: UserProfile?, stories: List<Story>, notes: List<Note>): HomeTile? {
    if (me == null) return null
    val ownStories = stories.filter { it.author == me.id }
    val story = ownStories.maxByOrNull { it.created.epochSeconds }
    val note = notes.firstOrNull { it.owner == me.id }
    return HomeTile(
        key = "me-${me.id}",
        owner = me,
        story = story,
        note = note,
        isMe = true,
        state = RingState.Seen,
        noteText = note?.text ?: "+ Note",
        label = "You",
        openStoryId = storyIdToOpen(stories, me.id),
    )
}

fun homeOtherTiles(
    stories: List<Story>,
    notes: List<Note>,
    friends: List<UserProfile>,
    meId: String?,
    filter: StoryFilter,
    sort: StorySort,
): List<HomeTile> {
    // Public stories also come from people who aren't friends; the story carries their profile.
    val tiles = (friends + stories.mapNotNull { it.authorProfile })
        .distinctBy { it.id }
        .filter { it.id != meId }
        .mapNotNull { friend ->
            val authored = stories.filter { it.author == friend.id }
            val story = authored.maxByOrNull { it.created.epochSeconds }
            val note = notes.firstOrNull { it.owner == friend.id }
            if (story == null && note == null) return@mapNotNull null
            when (filter) {
                StoryFilter.All -> Unit
                StoryFilter.FriendsOnly -> if (story != null && story.public) return@mapNotNull null
                StoryFilter.Public -> if (story == null || !story.public) return@mapNotNull null
            }
            val unseen = story != null && authored.any { !it.viewed }
            val state = when {
                story == null -> RingState.None
                unseen -> RingState.Unseen
                else -> RingState.Seen
            }
            HomeTile(
                key = friend.id,
                owner = friend,
                story = story,
                note = note,
                isMe = false,
                state = state,
                noteText = note?.text,
                label = friend.name,
                openStoryId = storyIdToOpen(stories, friend.id),
            )
        }
    val storyComparator: Comparator<HomeTile> = when (sort) {
        StorySort.Recent -> compareByDescending<HomeTile> { it.story?.created?.epochSeconds ?: 0L }
            .thenByDescending { it.owner.name }
        StorySort.Popular -> compareByDescending<HomeTile> {
            val story = it.story
            (story?.score ?: 0) + (story?.viewCount ?: 0)
        }.thenByDescending { it.story?.created?.epochSeconds ?: 0L }
    }
    val unseen = tiles.filter { it.story != null && it.state == RingState.Unseen }.sortedWith(storyComparator)
    val notesOnly = tiles.filter { it.story == null }.sortedByDescending { it.note?.expires ?: 0L }
    val seen = tiles.filter { it.story != null && it.state == RingState.Seen }.sortedWith(storyComparator)
    return unseen + notesOnly + seen
}

fun homeStoryTiles(
    me: UserProfile?,
    stories: List<Story>,
    notes: List<Note>,
    friends: List<UserProfile>,
    filter: StoryFilter,
    sort: StorySort,
): List<HomeTile> {
    val own = ownHomeTile(me, stories, notes)
    val others = homeOtherTiles(stories, notes, friends, me?.id, filter, sort)
    return listOfNotNull(own) + others
}

fun homeChatRows(
    rooms: List<Room>,
    friends: List<UserProfile>,
    me: UserProfile?,
    now: Long,
    marks: ChatMarks = ChatMarks(),
): List<HomeRow> {
    val meId = me?.id
    val roomRows = rooms
        .sortedWith(
            compareByDescending<Room> { it.id in marks.pinned }
                .thenByDescending { lastMessage(it)?.created?.epochSeconds ?: Long.MIN_VALUE }
                .thenBy { it.id },
        )
        .map { room ->
            val isGroup = room.group != null || room.members.count { it.id != meId } > 1
            val otherRef = if (isGroup) null else room.members.firstOrNull { it.id != meId }
            val profile = otherRef?.let { ref ->
                ref.profile ?: friends.firstOrNull { it.id == ref.id }
            }
            val people = if (isGroup) roomPeople(room, meId, friends) else emptyList()
            val message = lastMessage(room)
            HomeRow(
                key = "room-${room.id}",
                room = room,
                profile = profile,
                people = people,
                title = roomTitle(room, me, friends),
                supporting = roomPreview(room, me),
                unread = room.unread || room.id in marks.unread,
                online = !isGroup && isOnline(profile, now),
                typing = room.typing.isNotEmpty(),
                timeLabel = message?.let { relativeTime(it.created, now) },
                isGroup = isGroup,
                pinned = room.id in marks.pinned,
                markedUnread = room.id in marks.unread,
            )
        }
    val startRows = friends
        .filter { friend ->
            rooms.none { room ->
                room.group == null && room.members.any { it.id == friend.id }
            }
        }
        .sortedBy { it.name.lowercase() }
        .map { friend ->
            HomeRow(
                key = "friend-${friend.id}",
                profile = friend,
                title = friend.name,
                supporting = "Tap to start chatting",
                online = isOnline(friend, now),
            )
        }
    return roomRows + startRows
}

fun spokenRelativeTime(epoch: Long, now: Long): String {
    val diff = (now - epoch).coerceAtLeast(0L)
    return when {
        diff < 60 -> "now"
        diff < 3_600 -> "${diff / 60} minutes ago"
        diff < 86_400 -> {
            val h = diff / 3_600
            if (h == 1L) "1 hour ago" else "$h hours ago"
        }
        diff < 7 * 86_400 -> {
            val d = diff / 86_400
            if (d == 1L) "1 day ago" else "$d days ago"
        }
        else -> {
            val w = diff / (7 * 86_400)
            if (w == 1L) "1 week ago" else "$w weeks ago"
        }
    }
}

fun homeRowDescription(row: HomeRow, now: Long): String {
    val parts = mutableListOf(row.title)
    if (row.pinned) parts.add("pinned")
    if (row.unread) parts.add("unread")
    parts.add(row.supporting)
    row.room?.let { room ->
        lastMessage(room)?.let { parts.add(spokenRelativeTime(it.created.epochSeconds, now)) }
    }
    return parts.joinToString(", ")
}
