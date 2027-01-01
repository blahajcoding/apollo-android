package dev.blahaj.apollo.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import dev.blahaj.apollo.client.EditEventOptions
import dev.blahaj.apollo.client.GifItem
import dev.blahaj.apollo.client.MessagePhoto
import dev.blahaj.apollo.client.PhoneMatchResponse
import dev.blahaj.apollo.client.PhoneStatus
import dev.blahaj.apollo.client.searchGifs as searchApolloGifs
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.BlastStatus
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.ProfilePrivacy
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.CreateStoryOptions
import dev.blahaj.apollo.client.CreateStoryResponse
import dev.blahaj.apollo.client.DiscoverPerson
import dev.blahaj.apollo.client.DiscoverResponse
import dev.blahaj.apollo.client.Going
import dev.blahaj.apollo.client.GROUP_LINK_HELP
import dev.blahaj.apollo.client.GroupAccess
import dev.blahaj.apollo.client.GroupDetails
import dev.blahaj.apollo.client.GroupPreview
import dev.blahaj.apollo.client.MAX_COLLABORATORS
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageNoteReply
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.NotificationsHistoryResponse
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.ProfileDetailResponse
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.RoomHistoryResponse
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryCard
import dev.blahaj.apollo.client.StoryMedia
import dev.blahaj.apollo.client.StoryPoll
import dev.blahaj.apollo.client.StoryPollReadResult
import dev.blahaj.apollo.client.StoryPollResult
import dev.blahaj.apollo.client.StoryRecipients
import dev.blahaj.apollo.client.StorySend
import dev.blahaj.apollo.client.StoryViewer
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.client.VoteNoteResponse
import dev.blahaj.apollo.client.groupInviteCode
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

class DemoApolloRepository(
    scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) : ApolloRepository {
    private val seed = buildDemoSeed(clock())

    override val isDemo: Boolean = true
    private val _me = MutableStateFlow(seed.me)
    override val me: StateFlow<UserProfile?> = _me
    private val _state = MutableStateFlow(seed.state)
    override val state: StateFlow<AppState?> = _state
    private val _sync = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    override val sync: StateFlow<SyncStatus> = _sync
    override val needsProfile: StateFlow<Boolean> = MutableStateFlow(false)
    private val _pending = MutableStateFlow<Map<String, List<PendingMessage>>>(emptyMap())
    override val pendingMessages: StateFlow<Map<String, List<PendingMessage>>> = _pending

    private val bios = seed.bios.toMutableMap()
    private val suggestions = seed.suggestions.toMutableList()
    private val viewers = seed.viewers.toMutableMap()
    private val pinned = seed.pinned.mapValues { it.value.toMutableSet() }.toMutableMap()
    private val customAvatars = mutableMapOf<String, ByteArray>()
    private val avatarCache = mutableMapOf<String, Bitmap>()
    private val coverCache = mutableMapOf<String, Bitmap>()
    private val storySent = mutableMapOf<Pair<String, StorySend>, LinkedHashSet<String>>()
    private val groupCodes = mutableMapOf<String, String>()
    private val groupPhotos = mutableMapOf<String, Bitmap>()
    private val voices = mutableMapOf<Long, ByteArray>()
    private var nextSeq: Long = (seed.state.rooms.flatMap { it.messages }.maxOfOrNull { it.seq } ?: 0L) + 1
    private var idCounter = 100
    private var activeRoom: String? = null

    override suspend fun refresh() {
        _sync.value = SyncStatus.Idle
    }

    override fun setActiveRoom(roomId: String?) {
        activeRoom = roomId
    }

    override fun avatarModel(userId: String, revision: String?): Any? {
        val key = "$userId:${revision.orEmpty()}"
        return synchronized(avatarCache) {
            avatarCache.getOrPut(key) {
                customAvatars[userId]?.let { decodeBitmap(it) } ?: DemoImages.avatar(userId + revision.orEmpty())
            }
        }
    }

    private val storyImageCache = InlineImageCache()

    override fun storyModel(story: Story): Any? {
        val image = story.image ?: return null
        storyImageCache.get(image)?.let { return it }
        return decodeBase64(image)?.also { storyImageCache.put(image, it) }
    }

    override fun eventModel(event: MeetupEvent): Any? {
        event.image?.let { image -> decodeBase64(image)?.let { return it } }
        return synchronized(coverCache) {
            coverCache.getOrPut(event.id) { DemoImages.cover(event.id) }
        }
    }

    override suspend fun getRoomHistory(roomId: String, before: Long?): Result<RoomHistoryResponse> = resultOf {
        val room = requireRoom(roomId)
        val all = room.messages.sortedBy { it.seq }
        val page = if (before == null) all else all.filter { it.seq < before }
        RoomHistoryResponse(
            messages = page,
            hasEarlier = false,
            clearedThrough = room.clearedThrough,
            revision = room.revision,
        )
    }

    override suspend fun sendMessage(
        roomId: String,
        text: String?,
        photoJpeg: ByteArray?,
        snap: Boolean?,
        gifId: String?,
        reply: MessageQuote?,
        mentions: List<UserMention>?,
        clientId: String,
    ): Result<Long?> = resultOf {
        if (text.isNullOrBlank() && photoJpeg == null && gifId == null) {
            throw IllegalArgumentException("sendMessage requires at least one of text, photo, or gifID.")
        }
        val room = requireRoom(roomId)
        if (!room.canSend) throw IllegalStateException("You can't message this person right now.")
        val now = clock()
        val seq = nextSeq++
        val message = Message(
            clientID = clientId,
            seq = seq,
            sender = requireMe().id,
            text = text,
            sent = true,
            created = ApolloTime(now),
            image = photoJpeg?.let { Base64.getEncoder().encodeToString(it) },
            mentions = mentions ?: emptyList(),
            gifID = gifId,
            snap = snap,
            reply = reply,
        )
        addMessage(roomId, message)
        seq
    }

    override suspend fun replyToNote(roomId: String, noteId: String, text: String, clientId: String): Result<Long?> = resultOf {
        require(noteId.isNotBlank() && text.isNotBlank()) { "Choose a note and enter a reply." }
        val room = requireRoom(roomId)
        if (!room.canSend) throw IllegalStateException("You can't message this person right now.")
        val message = Message(
            clientID = clientId,
            seq = nextSeq++,
            sender = requireMe().id,
            text = text,
            sent = true,
            created = ApolloTime(clock()),
            noteReply = MessageNoteReply(noteId),
        )
        addMessage(roomId, message)
        message.seq
    }

    private fun addMessage(roomId: String, message: Message) = updateState { st ->
        st.copy(rooms = st.rooms.map { roomItem ->
            if (roomItem.id == roomId) {
                roomItem.copy(messages = (roomItem.messages + message).sortedBy { it.seq }, revision = (roomItem.revision ?: 0L) + 1)
            } else {
                roomItem
            }
        })
    }

    override suspend fun sendVoice(roomId: String, audio: ByteArray, seconds: Double, clientId: String): Result<Long?> = resultOf {
        if (!requireRoom(roomId).canSend) throw IllegalStateException("You can't message this person right now.")
        val seq = nextSeq++
        voices[seq] = audio
        addMessage(roomId, Message(clientID = clientId, seq = seq, sender = requireMe().id, sent = true, created = ApolloTime(clock()), voiceDuration = seconds))
        seq
    }

    override suspend fun sendInOrder(roomId: String, items: List<Outgoing>): Result<Unit> = resultOf {
        if (!requireRoom(roomId).canSend) throw IllegalStateException("You can't message this person right now.")
        items.forEach {
            addMessage(
                roomId,
                Message(
                    clientID = it.clientId,
                    seq = nextSeq++,
                    sender = requireMe().id,
                    text = it.text,
                    sent = true,
                    created = ApolloTime(clock()),
                    image = (it.photoJpeg ?: it.video?.poster)?.let { bytes -> Base64.getEncoder().encodeToString(bytes) },
                    snap = it.snap,
                    videoDuration = it.video?.seconds,
                ),
            )
        }
    }

    override suspend fun getVoice(seq: Long): Result<ByteArray> =
        voices[seq]?.let { Result.success(it) } ?: Result.failure(NoSuchElementException("This demo message has no sound."))

    override suspend fun retryPending(roomId: String, clientId: String): Result<Long?> =
        Result.failure(NoSuchElementException("Message not found."))

    override fun discardPending(roomId: String, clientId: String) {
        _pending.value = _pending.value.toMutableMap().also { map ->
            val list = map[roomId]?.filterNot { it.clientId == clientId } ?: return@also
            if (list.isEmpty()) map.remove(roomId) else map[roomId] = list
        }
    }

    override suspend fun reactMessage(seq: Long, reaction: String): Result<List<MessageReaction>> = resultOf {
        var result: List<MessageReaction>? = null
        updateState { st ->
            st.copy(rooms = st.rooms.map { room ->
                if (room.messages.none { it.seq == seq }) return@map room
                room.copy(messages = room.messages.map { message ->
                    if (message.seq != seq) return@map message
                    val next = message.reactions
                        .mapNotNull { existing ->
                            val count = existing.count - if (existing.mine) 1 else 0
                            if (count <= 0) null else existing.copy(count = count, mine = false)
                        }
                        .toMutableList()
                    if (reaction.isNotEmpty()) {
                        val index = next.indexOfFirst { it.emoji == reaction }
                        if (index >= 0) next[index] = next[index].copy(count = next[index].count + 1, mine = true)
                        else next.add(MessageReaction(reaction, 1, true))
                    }
                    result = next
                    message.copy(reactions = next)
                })
            })
        }
        result ?: throw NoSuchElementException("Message not found.")
    }

    override suspend fun unsendMessage(seq: Long): Result<Unit> = resultOf {
        var found = false
        updateState { st ->
            st.copy(rooms = st.rooms.map { room ->
                if (room.messages.none { it.seq == seq }) return@map room
                found = true
                room.copy(
                    messages = room.messages.map { message ->
                        if (message.seq != seq) message
                        else {
                            if (message.sender != requireMe().id) {
                                throw IllegalArgumentException("You can only unsend your own messages.")
                            }
                            message.copy(
                                unsent = true,
                                text = null,
                                image = null,
                                gifID = null,
                                voiceDuration = null,
                                videoDuration = null,
                                snap = null,
                                reactions = emptyList(),
                                reply = null,
                            )
                        }
                    },
                    revision = (room.revision ?: 0L) + 1,
                )
            })
        }
        if (!found) throw NoSuchElementException("Message not found.")
    }

    override suspend fun setProfile(
        name: String?,
        username: String?,
        birthday: String?,
        avatarJpeg: ByteArray?,
    ): Result<UserProfile> = resultOf {
        val current = requireMe()
        val newName = name?.let {
            if (it.isBlank()) throw IllegalArgumentException("Check your name.")
            it.trim()
        } ?: current.name
        val newUsername = username?.let {
            val clean = it.trim().removePrefix("@")
            if (!USERNAME_REGEX.matches(clean)) {
                throw IllegalArgumentException("Use 3-24 letters, numbers, underscores or single interior periods.")
            }
            clean
        } ?: current.username
        val newBirthday = birthday?.trim()?.takeIf { it.isNotEmpty() } ?: current.birthday
        val newAge = if (birthday != null) ageFromBirthday(newBirthday ?: throw IllegalArgumentException("Check your age.")) else current.age
        avatarJpeg?.let { customAvatars[current.id] = it }
        val updated = current.copy(
            name = newName,
            username = newUsername,
            birthday = newBirthday,
            age = newAge,
            revision = (current.revision?.toIntOrNull()?.plus(1) ?: 2).toString(),
            lastSeen = ApolloTime(clock()),
        )
        _me.value = updated
        replaceProfileInState(updated)
        updated
    }

    override suspend fun setBio(bio: String): Result<List<UserMention>> = resultOf {
        if (bio.length > 160) throw IllegalArgumentException("Bio is too long.")
        bios[requireMe().id] = bio
        parseMentions(bio)
    }

    override suspend fun setPrivacy(
        age: String?,
        bio: String?,
        friendCount: String?,
        messages: String?,
    ): Result<ProfilePrivacy> = resultOf {
        val now = _state.value.profilePrivacy ?: ProfilePrivacy()
        val saved = ProfilePrivacy(age ?: now.age, bio ?: now.bio, friendCount ?: now.friendCount, messages ?: now.messages)
        _state.update { it.copy(profilePrivacy = saved) }
        saved
    }

    override suspend fun setChatActivity(typing: Boolean?, receipts: Boolean?): Result<ChatActivity> = resultOf {
        val now = _state.value.chatActivity ?: ChatActivity()
        val saved = ChatActivity(typing ?: now.typing, receipts ?: now.receipts)
        _state.update { it.copy(chatActivity = saved) }
        saved
    }

    override suspend fun setBlastsMuted(muted: Boolean): Result<Boolean> = resultOf {
        _state.update { it.copy(blast = (it.blast ?: BlastStatus()).copy(muted = muted)) }
        muted
    }

    override suspend fun createRoom(members: List<String>): Result<String> = resultOf {
        val me = requireMe()
        val ids = members.filter { it != me.id }.distinct()
        if (ids.isEmpty()) throw IllegalArgumentException("Choose at least one person.")
        val profiles = ids.map { id -> findProfile(id) ?: throw NoSuchElementException("Person not found.") }
        if (profiles.size == 1) {
            val existing = _state.value?.rooms?.firstOrNull { room ->
                room.group == null && room.members.map { it.id } == listOf(profiles[0].id)
            }
            if (existing != null) return@resultOf existing.id
        }
        val roomId = "room-${idCounter++}"
        val room = Room(
            id = roomId,
            members = profiles.map { PersonRef(it.id, it) },
            unread = false,
            messages = emptyList(),
            canSend = true,
            group = if (profiles.size > 1) GroupDetails(creator = me.id, revision = 1, isPublic = false) else null,
            revision = 1,
            hasEarlier = false,
        )
        updateState { st -> st.copy(rooms = listOf(room) + st.rooms) }
        suggestions.removeAll { it.id in ids }
        roomId
    }

    override suspend fun setNote(text: String): Result<Note> = resultOf {
        if (text.isBlank() || text.length > 60) throw IllegalArgumentException("Write a note of up to 60 characters.")
        val me = requireMe()
        val st = _state.value ?: throw IllegalStateException("State not ready.")
        if (st.notes.any { it.owner == me.id }) {
            throw IllegalStateException("Your note changed. Reopen it to try again.")
        }
        val note = Note(
            id = "note-${idCounter++}",
            owner = me.id,
            text = text,
            expires = clock() + 24 * 3600,
            score = 0,
            vote = 0,
        )
        updateState { current -> current.copy(notes = listOf(note) + current.notes) }
        note
    }

    override suspend fun deleteNote(noteId: String): Result<Unit> = resultOf {
        val me = requireMe()
        val st = _state.value ?: throw IllegalStateException("State not ready.")
        val note = st.notes.firstOrNull { it.id == noteId }
        if (note == null || note.owner != me.id) throw NoSuchElementException("That note is no longer available")
        updateState { current -> current.copy(notes = current.notes.filterNot { it.id == noteId }) }
    }

    override suspend fun voteNote(noteId: String, vote: Int): Result<VoteNoteResponse> = resultOf {
        if (vote !in -1..1) throw IllegalArgumentException("Invalid vote.")
        val me = requireMe()
        var response: VoteNoteResponse? = null
        updateState { st ->
            st.copy(notes = st.notes.map { note ->
                if (note.id != noteId) return@map note
                if (note.owner == me.id) throw IllegalArgumentException("That note is no longer available")
                val score = note.score - note.vote + vote
                response = VoteNoteResponse(score, vote)
                note.copy(score = score, vote = vote)
            })
        }
        response ?: throw NoSuchElementException("That note is no longer available")
    }

    override suspend fun createStory(options: CreateStoryOptions): Result<CreateStoryResponse> = resultOf {
        if (options.photo.isNullOrBlank() && options.text.isNullOrBlank() && options.poll == null) {
            throw IllegalArgumentException("createStory requires at least one of photo, text, or poll.")
        }
        if (options.songLink != null && options.musicId != null) {
            throw IllegalArgumentException("createStory cannot specify both songLink and musicId.")
        }
        val me = requireMe()
        val now = clock()
        val poll = options.poll?.let { input ->
            val question = input.question.trim()
            if (question.isEmpty()) throw IllegalArgumentException("Add a poll question.")
            val pollOptions = input.options.map { it.trim() }.filter { it.isNotEmpty() }
            if (pollOptions.size !in 2..4) throw IllegalArgumentException("Add two to four answers.")
            StoryPoll(
                question = question,
                options = pollOptions,
                x = input.x ?: 0.5,
                y = input.y ?: 0.5,
                scale = input.scale ?: 1.0,
                rotation = input.rotation ?: 0.0,
                aspect = input.aspect ?: 0.75,
                counts = List(pollOptions.size) { 0 },
            )
        }
        val songLink = options.songLink?.let { parseSongLink(it) }
        val story = Story(
            id = "story-${idCounter++}",
            author = me.id,
            text = options.text,
            score = 0,
            vote = 0,
            image = options.photo,
            public = options.isPublic ?: false,
            created = ApolloTime(now),
            viewed = false,
            viewCount = 0,
            poll = poll,
            songLink = songLink,
            musicId = options.musicId,
            musicVolume = options.musicVolume,
            originalVolume = options.originalVolume,
        )
        updateState { st -> st.copy(stories = listOf(story) + st.stories) }
        CreateStoryResponse(
            id = story.id,
            mentions = emptyList(),
            created = ApolloTime(now),
            isPublic = story.public,
        )
    }

    override suspend fun reshareStory(story: Story, text: String, clientID: String): Result<CreateStoryResponse> = resultOf {
        val me = requireMe()
        if (story.author == me.id || _state.value?.stories.orEmpty().any { it.author == me.id && it.original?.id == story.id }) {
            throw IllegalArgumentException("This story is unavailable or already on your story.")
        }
        val now = clock()
        val author = story.authorProfile ?: _state.value?.friends?.firstOrNull { it.id == story.author }
        val hasMedia = story.image != null || story.video
        val mine = Story(
            id = "story-${idCounter++}",
            author = me.id,
            text = story.text,
            caption = text.ifBlank { null },
            score = 0,
            vote = 0,
            image = story.image,
            video = story.video,
            public = story.public,
            created = ApolloTime(now),
            viewCount = 0,
            resharedFrom = author,
            mediaId = if (hasMedia) story.mediaId ?: story.id else null,
            original = story.copy(authorProfile = author),
        )
        updateState { st -> st.copy(stories = listOf(mine) + st.stories) }
        CreateStoryResponse(id = mine.id, created = ApolloTime(now), isPublic = mine.public)
    }

    override suspend fun deleteStory(storyId: String): Result<Unit> = resultOf {
        val me = requireMe()
        val story = _state.value?.stories?.firstOrNull { it.id == storyId }
            ?: throw NoSuchElementException("Story not found.")
        if (story.author != me.id) throw IllegalArgumentException("You can only delete your own story.")
        updateState { st -> st.copy(stories = st.stories.filterNot { it.id == storyId }) }
        pinned[me.id]?.remove(storyId)
        viewers.remove(storyId)
    }

    override suspend fun setStoryAudience(storyId: String, public: Boolean): Result<Unit> = resultOf {
        val me = requireMe()
        var found = false
        updateState { st ->
            st.copy(stories = st.stories.map { story ->
                if (story.id != storyId) return@map story
                if (story.author != me.id) throw IllegalArgumentException("You can only change your own story.")
                found = true
                story.copy(public = public)
            })
        }
        if (!found) throw NoSuchElementException("Story not found.")
    }

    override suspend fun setStoryPinned(storyId: String, pinned: Boolean): Result<Unit> = resultOf {
        val me = requireMe()
        val story = _state.value?.stories?.firstOrNull { it.id == storyId }
            ?: throw NoSuchElementException("Story not found.")
        if (story.author != me.id) throw IllegalArgumentException("You can only pin your own story.")
        val set = this.pinned.getOrPut(me.id) { mutableSetOf() }
        if (pinned) set.add(storyId) else set.remove(storyId)
    }

    override suspend fun getPollResults(storyId: String): Result<StoryPollReadResult> = resultOf {
        val story = _state.value?.stories?.firstOrNull { it.id == storyId }
            ?: throw NoSuchElementException("Story not found.")
        val poll = story.poll ?: throw NoSuchElementException("This story has no poll.")
        val counts = if (story.author == requireMe().id || poll.choice != null) {
            poll.counts ?: List(poll.options.size) { 0 }
        } else {
            null
        }
        StoryPollReadResult(closed = poll.closed ?: false, choice = poll.choice, counts = counts)
    }

    override suspend fun votePoll(storyId: String, choice: Int): Result<StoryPollResult> = resultOf {
        val me = requireMe()
        var result: StoryPollResult? = null
        updateState { st ->
            st.copy(stories = st.stories.map { story ->
                if (story.id != storyId) return@map story
                if (story.author == me.id) throw IllegalArgumentException("You can't vote in your own poll.")
                val poll = story.poll ?: throw NoSuchElementException("This story has no poll.")
                if (choice !in poll.options.indices) throw IllegalArgumentException("Choose an answer.")
                val counts = (poll.counts ?: List(poll.options.size) { 0 }).toMutableList()
                while (counts.size < poll.options.size) counts.add(0)
                val old = poll.choice
                if (old != null && old in counts.indices) counts[old] = maxOf(0, counts[old] - 1)
                counts[choice] += 1
                val pollResult = StoryPollResult(closed = poll.closed ?: false, choice = choice, counts = counts.toList())
                result = pollResult
                story.copy(poll = poll.copy(choice = choice, counts = counts.toList()))
            })
        }
        result ?: throw NoSuchElementException("Story not found.")
    }

    override suspend fun getStoryViewers(storyId: String): Result<List<StoryViewer>> = resultOf {
        _state.value?.stories?.firstOrNull { it.id == storyId }
            ?: throw NoSuchElementException("Story not found.")
        viewers[storyId].orEmpty()
    }

    override suspend fun getStoryMedia(storyId: String, thumbnailOnly: Boolean): Result<StoryMedia> = resultOf {
        val story = _state.value?.stories?.firstOrNull { it.id == storyId }
            ?: throw NoSuchElementException("Story not found.")
        val image = story.image ?: throw NoSuchElementException("This story has no media.")
        val data = image.substringAfter("base64,", image)
        val bytes = try {
            Base64.getDecoder().decode(data)
        } catch (_: Exception) {
            throw IllegalArgumentException("This story media is invalid.")
        }
        StoryMedia(bytes, "image/jpeg", "jpg")
    }

    override suspend fun getProfile(userId: String): Result<ProfileDetailResponse> = resultOf {
        val me = requireMe()
        val profile = if (userId == me.id) me else findProfile(userId) ?: throw NoSuchElementException("Profile not found.")
        val st = _state.value ?: throw IllegalStateException("State not ready.")
        val isSelf = profile.id == me.id
        val isFriend = st.friends.any { it.id == profile.id }
        val bio = bios[profile.id]
        ProfileDetailResponse(
            profile = profile,
            bio = bio,
            bioMentions = parseMentions(bio.orEmpty()),
            pins = if (isSelf || isFriend) {
                pinned[profile.id].orEmpty().mapNotNull { id -> st.stories.firstOrNull { it.id == id } }
            } else {
                emptyList()
            },
            friendCount = when {
                isSelf -> st.friends.size
                isFriend -> 12 + (profile.id.hashCode() and Int.MAX_VALUE) % 40
                else -> null
            },
            stories = st.stories.filter { it.author == profile.id && (isSelf || it.public) },
            canMessage = profile.canMessage ?: true,
            profilePrivacy = if (isSelf) st.profilePrivacy else null,
        )
    }

    override suspend fun findUser(username: String): Result<UserProfile> = resultOf {
        val clean = username.trim().removePrefix("@").trim()
        if (clean.isEmpty()) throw IllegalArgumentException("Enter a username.")
        knownProfiles().firstOrNull { it.username.equals(clean, ignoreCase = true) }
            ?: throw NoSuchElementException("No one called '@$clean'")
    }

    override suspend fun discoverUsers(query: String?, cursor: String?): Result<DiscoverResponse> = resultOf {
        val q = query?.trim().orEmpty().lowercase()
        val matches = suggestions.filter { profile ->
            q.isEmpty() || profile.name.lowercase().contains(q) || profile.username.lowercase().contains(q)
        }
        val offset = cursor?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val page = matches.drop(offset).take(PAGE_SIZE)
        val next = if (offset + page.size < matches.size) (offset + page.size).toString() else null
        DiscoverResponse(
            people = page.map { DiscoverPerson(it, mutualCount = (it.id.hashCode() and Int.MAX_VALUE) % 12) },
            next = next,
        )
    }

    override suspend fun addFriend(userId: String): Result<Unit> = resultOf {
        val profile = findProfile(userId) ?: throw NoSuchElementException("Person not found.")
        val st = _state.value ?: throw IllegalStateException("State not ready.")
        if (st.friends.any { it.id == userId }) throw IllegalArgumentException("You're already friends.")
        if (st.incoming.any { it.id == userId }) {
            updateState { current ->
                current.copy(
                    incoming = current.incoming.filterNot { it.id == userId },
                    friends = current.friends + profile,
                )
            }
        } else {
            updateState { current ->
                current.copy(
                    outgoing = if (current.outgoing.any { it.id == userId }) current.outgoing else current.outgoing + profile,
                )
            }
        }
        suggestions.removeAll { it.id == userId }
    }

    override suspend fun acceptFriend(userId: String): Result<Unit> = resultOf {
        val st = _state.value ?: throw IllegalStateException("State not ready.")
        val profile = st.incoming.firstOrNull { it.id == userId }
            ?: throw NoSuchElementException("Request unavailable.")
        updateState { current ->
            current.copy(
                incoming = current.incoming.filterNot { it.id == userId },
                friends = if (current.friends.any { it.id == userId }) current.friends else current.friends + profile,
            )
        }
        suggestions.removeAll { it.id == userId }
    }

    override suspend fun declineFriend(userId: String): Result<Unit> = resultOf {
        val st = _state.value ?: throw IllegalStateException("State not ready.")
        if (st.incoming.none { it.id == userId }) throw NoSuchElementException("Request unavailable.")
        updateState { current -> current.copy(incoming = current.incoming.filterNot { it.id == userId }) }
    }

    override suspend fun cancelFriend(userId: String): Result<Unit> = resultOf {
        val st = _state.value ?: throw IllegalStateException("State not ready.")
        val inOutgoing = st.outgoing.any { it.id == userId }
        val inFriends = st.friends.any { it.id == userId }
        if (!inOutgoing && !inFriends) throw NoSuchElementException("Request unavailable.")
        updateState { current ->
            current.copy(
                outgoing = current.outgoing.filterNot { it.id == userId },
                friends = current.friends.filterNot { it.id == userId },
            )
        }
    }

    override suspend fun listNotifications(
        newFirst: Boolean?,
        before: String?,
        skip: JsonElement?,
    ): Result<NotificationsHistoryResponse> = resultOf {
        val st = _state.value ?: throw IllegalStateException("State not ready.")
        val beforeEpoch = before?.toLongOrNull()
        val filtered = st.notifications
            .filter { item -> beforeEpoch == null || item.created.epochSeconds < beforeEpoch }
            .let { if (newFirst == true) it.sortedWith(compareBy<dev.blahaj.apollo.client.NotificationItem> { it.seen }.thenByDescending { it.created.epochSeconds }) else it }
        val page = filtered.drop(((skip as? JsonPrimitive)?.intOrNull ?: 0).coerceAtLeast(0))
        NotificationsHistoryResponse(items = page, more = false, through = page.lastOrNull()?.id, cursor = null)
    }

    override suspend fun createEvent(o: CreateEventOptions): Result<String> = resultOf {
        val me = requireMe()
        if (o.title.isBlank()) throw IllegalArgumentException("Add an event name.")
        if (o.location.isBlank()) throw IllegalArgumentException("Add a place.")
        val date = epochSeconds(o.date)
        val now = clock()
        if (date <= now) throw IllegalArgumentException("Pick a time in the future.")
        val visibility = o.visibility?.takeIf { it in setOf("public", "friends", "private") } ?: "friends"
        val invitees = o.invitees.orEmpty().map { id ->
            val profile = findProfile(id) ?: throw NoSuchElementException("Person not found.")
            PersonRef(profile.id, profile)
        }
        val event = MeetupEvent(
            id = "event-${idCounter++}",
            title = o.title.trim(),
            location = o.location.trim(),
            date = ApolloTime(date),
            going = Going(1, true),
            host = PersonRef(me.id, me),
            attendees = listOf(PersonRef(me.id, me)),
            image = o.photo,
            visibility = visibility,
            invitees = invitees,
            latitude = o.latitude,
            longitude = o.longitude,
            revision = 1,
            coverRevision = 1,
        )
        updateState { st -> st.copy(events = (st.events + event).sortedBy { it.date.epochSeconds }) }
        event.id
    }

    override suspend fun rsvpEvent(
        eventId: String,
        going: Boolean,
        revision: Long?,
        invitees: List<String>?,
    ): Result<Unit> = resultOf {
        val me = requireMe()
        val invitedRefs = invitees.orEmpty().distinct().map { id ->
            val profile = findProfile(id) ?: throw NoSuchElementException("Person not found.")
            PersonRef(profile.id, profile)
        }
        var found = false
        updateState { st ->
            st.copy(events = st.events.map { event ->
                if (event.id != eventId) return@map event
                found = true
                val mergedInvitees = event.invitees.toMutableList()
                for (ref in invitedRefs) {
                    if (mergedInvitees.none { it.id == ref.id }) mergedInvitees.add(ref)
                }
                val wasGoing = event.going.me == true
                if (wasGoing == going) return@map event.copy(invitees = mergedInvitees)
                val attendees = event.attendees.toMutableList()
                if (going) {
                    if (attendees.none { it.id == me.id }) attendees.add(PersonRef(me.id, me))
                } else {
                    attendees.removeAll { it.id == me.id }
                }
                val currentCount = event.going.count ?: event.attendees.size
                val count = when {
                    going -> currentCount + 1
                    else -> maxOf(0, currentCount - 1)
                }
                event.copy(
                    going = Going(count, going),
                    attendees = attendees,
                    invitees = mergedInvitees,
                    revision = (event.revision ?: 0L) + 1,
                )
            })
        }
        if (!found) throw NoSuchElementException("Event not found.")
    }

    override suspend fun cancelEvent(eventId: String, revision: Long?): Result<Unit> = resultOf {
        val me = requireMe()
        val event = _state.value?.events?.firstOrNull { it.id == eventId }
            ?: throw NoSuchElementException("Event not found.")
        if (event.host?.id != me.id) throw IllegalArgumentException("Only the host can cancel this event.")
        updateState { st -> st.copy(events = st.events.filterNot { it.id == eventId }) }
    }

    override fun storyCardModel(storyId: String): Any? =
        _state.value?.stories?.firstOrNull { it.id == storyId }?.let(::storyModel)

    override fun groupPhotoModel(room: Room): Any? = room.group?.picture?.let { groupPhotos[room.id] }

    override suspend fun editMessage(seq: Long, text: String, clientId: String): Result<Unit> = resultOf {
        updateState { st ->
            st.copy(rooms = st.rooms.map { room ->
                room.copy(messages = room.messages.map { if (it.seq == seq) it.copy(text = text, editCount = (it.editCount ?: 0) + 1) else it })
            })
        }
    }

    override suspend fun setChatPinned(roomId: String, pinned: Boolean): Result<Unit> = resultOf {
        updateRoom(requireRoom(roomId).id) { it.copy(pinPriority = if (pinned) it.revision ?: 0 else null) }
    }

    override suspend fun setChatMuted(roomId: String, until: Long): Result<Unit> = resultOf {
        updateRoom(requireRoom(roomId).id) { it.copy(mutedUntil = until.takeIf { it != 0L }) }
    }

    override suspend fun setChatUnread(roomId: String, unread: Boolean): Result<Unit> = resultOf {
        updateRoom(requireRoom(roomId).id) { it.copy(unread = unread, reminder = if (unread) "demo" else null) }
    }

    override suspend fun clearChat(roomId: String): Result<Unit> = resultOf {
        updateRoom(requireRoom(roomId).id) { it.copy(messages = emptyList(), hasEarlier = false, unread = false, reminder = null) }
    }

    override suspend fun setBlocked(userId: String, blocked: Boolean): Result<Unit> = resultOf {
        val person = findProfile(userId) ?: throw NoSuchElementException("User unavailable.")
        updateState { st ->
            if (!blocked) return@updateState st.copy(blocked = st.blocked.filterNot { it.id == userId })
            st.copy(
                friends = st.friends.filterNot { it.id == userId },
                blocked = st.blocked.filterNot { it.id == userId } + person,
                stories = st.stories.filterNot { it.author == userId },
                rooms = st.rooms.filterNot { room -> room.group == null && room.members.any { it.id == userId } },
            )
        }
    }

    override suspend fun replyToStory(roomId: String, storyId: String, text: String, clientId: String): Result<Long?> = resultOf {
        val story = requireStory(storyId)
        val message = Message(
            clientID = clientId,
            seq = nextSeq++,
            sender = requireMe().id,
            text = text,
            sent = true,
            created = ApolloTime(clock()),
            storyCard = StoryCard("reply", story.id, audience = if (story.public) "public" else "friends", expires = story.created.epochSeconds + 24 * 3600),
        )
        updateRoom(requireRoom(roomId).id) { it.copy(messages = it.messages + message) }
        message.seq
    }

    override suspend fun getStory(storyId: String, messageSeq: Long?): Result<Story> = resultOf { requireStory(storyId) }

    override fun markStoryViewed(storyId: String) =
        updateState { st -> st.copy(stories = st.stories.map { if (it.id == storyId) it.copy(viewed = true) else it }) }

    private fun requireStory(storyId: String): Story =
        _state.value?.stories?.firstOrNull { it.id == storyId } ?: throw NoSuchElementException("This story is no longer available.")

    override suspend fun getStoryRecipients(storyId: String, mode: StorySend): Result<StoryRecipients> =
        resultOf { recipientsNow(requireStory(storyId), mode, _state.value?.friends.orEmpty().map { it.id } - requireStory(storyId).author) }

    private fun recipientsNow(story: Story, mode: StorySend, people: List<String>): StoryRecipients {
        val sent = storySent[story.id to mode].orEmpty()
        return StoryRecipients(
            recipients = people,
            sent = sent.toList(),
            isPublic = story.public,
            remaining = if (mode == StorySend.Invite) MAX_COLLABORATORS - sent.size else null,
        )
    }

    override suspend fun sendStory(storyId: String, mode: StorySend, people: List<String>): Result<StoryRecipients> {
        val story = resultOf { requireStory(storyId) }.getOrElse { return Result.failure(it) }
        for (person in people) {
            val roomId = createRoom(listOf(person)).getOrElse { return Result.failure(it) }
            val message = Message(
                seq = nextSeq++,
                sender = requireMe().id,
                text = if (mode == StorySend.Invite) "Invited you to collaborate on a story" else "Shared a story",
                sent = true,
                created = ApolloTime(clock()),
                storyCard = StoryCard(
                    kind = if (mode == StorySend.Invite) "tag" else "share",
                    id = story.id,
                    status = "sent",
                    audience = if (story.public) "public" else "friends",
                    expires = story.created.epochSeconds + 24 * 3600,
                ),
            )
            updateRoom(roomId) { it.copy(messages = it.messages + message) }
        }
        storySent.getOrPut(storyId to mode) { linkedSetOf() } += people
        return Result.success(recipientsNow(story, mode, people))
    }

    override suspend fun revokeStoryInvite(storyId: String, person: String): Result<Unit> = resultOf {
        storySent[storyId to StorySend.Invite]?.remove(person)
        updateState { st ->
            st.copy(stories = st.stories.map { story ->
                if (story.id == storyId) story.copy(collaborators = story.collaborators.filterNot { it.id == person }) else story
            })
        }
    }

    override suspend fun showStoryOnProfile(storyId: String, show: Boolean): Result<Unit> = resultOf {
        val me = requireMe()
        requireStory(storyId)
        updateState { st ->
            st.copy(
                rooms = st.rooms.withInvitationAnswer(storyId, me.id, show),
                stories = st.stories.map { story ->
                    if (story.id != storyId) return@map story
                    val others = story.collaborators.filterNot { it.id == me.id }
                    story.copy(collaborators = if (show) others + PersonRef(me.id, me) else others)
                },
            )
        }
    }

    override suspend fun previewGroup(link: String): Result<GroupPreview> = resultOf {
        val code = groupInviteCode(link) ?: throw IllegalArgumentException(GROUP_LINK_HELP)
        val mine = _state.value?.rooms?.firstOrNull { it.group != null && groupCodes[it.id] == code }
        GroupPreview(mine?.group?.name ?: DEMO_GROUP, mine?.let { groupSize(it, requireMe().id) } ?: 3, member = mine != null)
    }

    override suspend fun joinGroup(link: String): Result<String?> = resultOf {
        val code = groupInviteCode(link) ?: throw IllegalArgumentException(GROUP_LINK_HELP)
        groupCodes.entries.firstOrNull { it.value == code }?.key ?: "room-${idCounter++}".also { id ->
            val people = _state.value?.friends.orEmpty().takeLast(2)
            val room = Room(
                id = id,
                members = people.map { PersonRef(it.id, it) },
                canSend = true,
                group = GroupDetails(creator = people.firstOrNull()?.id, name = DEMO_GROUP, revision = 1, isPublic = true),
            )
            groupCodes[id] = code
            updateState { st -> st.copy(rooms = listOf(room) + st.rooms) }
        }
    }

    override suspend fun groupInviteLink(roomId: String): Result<String> = resultOf {
        if (requireRoom(roomId).group?.isPublic != true) throw IllegalStateException("Link unavailable.")
        GROUP_LINK_PREFIX + groupCodes.getOrPut(roomId) { UUID.randomUUID().toString() }
    }

    private fun requireOwnGroup(roomId: String) {
        if (requireRoom(roomId).group?.creator != requireMe().id) {
            throw IllegalStateException("Only the group creator can edit this group.")
        }
    }

    private fun updateGroup(roomId: String, change: (GroupDetails) -> GroupDetails) = updateRoom(roomId) { room ->
        room.copy(group = room.group?.let { change(it).copy(revision = (it.revision ?: 0) + 1) })
    }

    override suspend fun setGroupAccess(roomId: String, access: GroupAccess): Result<Unit> = resultOf {
        requireOwnGroup(roomId)
        if (access != GroupAccess.Open) groupCodes.remove(roomId)
        updateGroup(roomId) { it.copy(isPublic = access != GroupAccess.Close) }
    }

    override suspend fun setGroupDetails(roomId: String, name: String?, photoJpeg: ByteArray?, removePhoto: Boolean): Result<Unit> =
        resultOf {
            requireOwnGroup(roomId)
            photoJpeg?.let { bytes -> decodeBitmap(bytes)?.let { groupPhotos[roomId] = it } }
            updateGroup(roomId) { group ->
                group.copy(
                    name = if (name == null) group.name else name.trim().ifEmpty { null },
                    picture = when {
                        removePhoto -> null
                        photoJpeg != null -> "${idCounter++}"
                        else -> group.picture
                    },
                )
            }
        }

    override suspend fun addToGroup(roomId: String, friendId: String): Result<Unit> = resultOf {
        val friend = findProfile(friendId) ?: throw NoSuchElementException("That friend can't join this group.")
        if (requireRoom(roomId).group?.isPublic != true) throw IllegalStateException("You can only add friends to an open public group.")
        updateRoom(roomId) { room -> room.copy(members = room.members.filterNot { it.id == friendId } + PersonRef(friend.id, friend)) }
    }

    override suspend fun leaveGroup(roomId: String): Result<Unit> = resultOf {
        requireRoom(roomId)
        updateState { st -> st.copy(rooms = st.rooms.filterNot { it.id == roomId }) }
    }

    private fun updateRoom(roomId: String, change: (Room) -> Room) =
        updateState { st -> st.copy(rooms = st.rooms.map { if (it.id == roomId) change(it) else it }) }

    private fun requireMe(): UserProfile = _me.value ?: throw IllegalStateException("Not signed in.")

    private fun requireRoom(roomId: String): Room =
        _state.value?.rooms?.firstOrNull { it.id == roomId } ?: throw NoSuchElementException("Room not found.")

    private fun updateState(transform: (AppState) -> AppState) {
        val current = _state.value ?: return
        _state.value = transform(current)
    }

    private fun knownProfiles(): List<UserProfile> {
        val profiles = mutableListOf<UserProfile>()
        _me.value?.let { profiles.add(it) }
        _state.value?.let { st ->
            profiles += st.friends
            profiles += st.incoming
            profiles += st.outgoing
            profiles += st.blocked
            st.rooms.forEach { room -> room.members.forEach { ref -> ref.profile?.let { profiles.add(it) } } }
            st.events.forEach { event ->
                event.host?.profile?.let { profiles.add(it) }
                event.attendees.forEach { ref -> ref.profile?.let { profiles.add(it) } }
                event.invitees.forEach { ref -> ref.profile?.let { profiles.add(it) } }
            }
            st.notifications.forEach { item -> item.actor?.profile?.let { profiles.add(it) } }
        }
        viewers.values.forEach { list -> list.forEach { profiles.add(it.person) } }
        profiles += suggestions
        return profiles.distinctBy { it.id }
    }

    private fun findProfile(id: String): UserProfile? = knownProfiles().firstOrNull { it.id == id }

    private fun replaceProfileInState(updated: UserProfile) {
        fun ref(personRef: PersonRef): PersonRef =
            if (personRef.id == updated.id) personRef.copy(profile = updated) else personRef
        updateState { st ->
            st.copy(
                friends = st.friends.map { if (it.id == updated.id) updated else it },
                incoming = st.incoming.map { if (it.id == updated.id) updated else it },
                outgoing = st.outgoing.map { if (it.id == updated.id) updated else it },
                events = st.events.map { event ->
                    event.copy(
                        host = event.host?.let { ref(it) },
                        attendees = event.attendees.map { ref(it) },
                        invitees = event.invitees.map { ref(it) },
                    )
                },
            )
        }
    }

    private fun parseMentions(text: String): List<UserMention> {
        if (text.isBlank()) return emptyList()
        val known = knownProfiles()
        val result = mutableListOf<UserMention>()
        for (match in MENTION_REGEX.findAll(text)) {
            val handle = match.groupValues[1].trimEnd('.')
            val profile = known.firstOrNull { it.username.equals(handle, ignoreCase = true) }
            if (profile != null && result.none { it.id == profile.id }) {
                result.add(UserMention(profile.id, profile.username))
            }
        }
        return result
    }

    private fun ageFromBirthday(birthday: String): Int {
        val date = try {
            LocalDate.parse(birthday)
        } catch (_: Exception) {
            throw IllegalArgumentException("Check your age.")
        }
        val today = Instant.ofEpochSecond(clock()).atZone(ZoneOffset.UTC).toLocalDate()
        val years = Period.between(date, today).years
        if (years < 18) throw IllegalArgumentException("Check your age.")
        return years
    }

    override suspend fun editEvent(o: EditEventOptions): Result<Unit> = runCatching {
        val vis = o.visibility.trim().lowercase()
        require(vis == "public" || vis == "private") { "Choose Public or Private." }
        val newTitle = o.title.trim()
        val newLocation = o.location.trim()
        require(newTitle.isNotEmpty() && newLocation.isNotEmpty()) { "Title and location are required." }
        val whenSeconds = epochSeconds(o.date)
        _state.update { current ->
            val st = current ?: return@update current
            st.copy(
                events = st.events.map { ev ->
                    if (ev.id != o.eventId) ev
                    else ev.copy(
                        title = newTitle,
                        location = newLocation,
                        date = ApolloTime(whenSeconds),
                        visibility = vis,
                        latitude = o.latitude ?: ev.latitude,
                        longitude = o.longitude ?: ev.longitude,
                        revision = (ev.revision ?: 0L) + 1L,
                    )
                },
            )
        }
    }

    override suspend fun setNotificationRead(id: Long, read: Boolean): Result<Unit> = runCatching {
        val key = id.toString()
        _state.update { current ->
            val st = current ?: return@update current
            val updated = st.notifications.map { n -> if (n.id == key) n.copy(seen = read) else n }
            st.copy(notifications = updated, unseenNotifications = updated.count { !it.seen })
        }
    }

    override suspend fun markNotificationOpened(id: Long): Result<Unit> = setNotificationRead(id, true)

    override suspend fun clearNotifications(through: Long): Result<Unit> = runCatching {
        _state.update { current ->
            val st = current ?: return@update current
            val remaining = st.notifications.filter { (it.id.toLongOrNull() ?: Long.MAX_VALUE) > through }
            st.copy(notifications = remaining, unseenNotifications = remaining.count { !it.seen })
        }
    }

    override suspend fun voteStory(storyId: String, vote: Int): Result<Unit> = runCatching {
        require(vote == -1 || vote == 0 || vote == 1) { "Invalid vote." }
        _state.update { current ->
            val st = current ?: return@update current
            st.copy(
                stories = st.stories.map { s ->
                    if (s.id != storyId) s
                    else {
                        val delta = vote - (s.vote ?: 0)
                        s.copy(vote = vote, score = (s.score ?: 0) + delta)
                    }
                },
            )
        }
    }

    override suspend fun reportMessage(seq: Long, reason: String): Result<Unit> = Result.success(Unit)
    override suspend fun reportStory(storyId: String, reason: String): Result<Unit> = Result.success(Unit)
    override suspend fun reportProfile(userId: String, reason: String): Result<Unit> = Result.success(Unit)
    override suspend fun reportEvent(eventId: String, reason: String): Result<Unit> = Result.success(Unit)

    override suspend fun getMessagePhoto(seq: Long): Result<MessagePhoto> = runCatching {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val out = java.io.ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        MessagePhoto(out.toByteArray(), "image/jpeg")
    }

    override suspend fun openViewOncePhoto(seq: Long): Result<MessagePhoto> = getMessagePhoto(seq)

    override suspend fun sendDeliveryReceipts(messageSeqs: List<Long>): Result<Unit> = Result.success(Unit)
    override suspend fun sendReadReceipts(roomId: String, messageSeqs: List<Long>): Result<Unit> = Result.success(Unit)

    override suspend fun removeFriend(userId: String): Result<Unit> = cancelFriend(userId)

    override suspend fun sendBlast(text: String, recipientIds: List<String>, id: String): Result<Unit> = runCatching {
        require(text.isNotBlank()) { "Check text." }
        require(recipientIds.isNotEmpty()) { "Choose at least one friend." }
        _state.update { current ->
            val st = current ?: return@update current
            st.copy(blast = (st.blast ?: dev.blahaj.apollo.client.BlastStatus()).copy(nextAvailable = ApolloTime(clock() + 7L * 86400L)))
        }
    }

    override suspend fun browseMusic(): Result<JsonObject> =
        Result.failure(IllegalStateException("Music is not available yet."))
    override suspend fun getMusicPreview(clipId: String): Result<JsonObject> =
        Result.failure(IllegalStateException("Music is not available yet."))
    override suspend fun fetchMusicClip(clipId: String): Result<JsonObject> =
        Result.failure(IllegalStateException("Music is not available yet."))

    override suspend fun getPhoneStatus(): Result<PhoneStatus> =
        Result.success(PhoneStatus(available = false, verified = false))
    override suspend fun startPhoneVerification(number: String): Result<Unit> =
        Result.failure(IllegalStateException("Phone verification is not available yet."))
    override suspend fun checkPhoneVerification(number: String, code: String): Result<Unit> =
        Result.failure(IllegalStateException("Phone verification is not available yet."))
    override suspend fun matchPhoneHashes(hashes: List<String>): Result<PhoneMatchResponse> =
        Result.success(PhoneMatchResponse())
    override suspend fun removePhoneNumber(): Result<Unit> = Result.success(Unit)

    override suspend fun logout(): Result<Unit> = Result.success(Unit)
    override suspend fun deleteAccount(): Result<Unit> = Result.success(Unit)

    override suspend fun searchGifs(query: String, apiKey: String?, limit: Int): Result<List<GifItem>> = runCatching {
        searchApolloGifs(query = query, apiKey = apiKey, limit = limit)
    }

    private fun parseSongLink(raw: String): String {
        val trimmed = raw.trim()
        if (APPLE_SONG_REGEX.matches(trimmed)) return trimmed
        val country = APPLE_URL_COUNTRY_REGEX.find(trimmed)?.groupValues?.get(1)?.lowercase() ?: "us"
        val track = APPLE_URL_TRACK_REGEX.find(trimmed)?.groupValues?.get(1)
            ?: APPLE_URL_ALBUM_TRACK_REGEX.find(trimmed)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("That's not an Apple Music song link.")
        return "apple:$country:$track"
    }

    private fun epochSeconds(value: Any): Long = when (value) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull() ?: throw IllegalArgumentException("Pick a valid date.")
        else -> throw IllegalArgumentException("Pick a valid date.")
    }

    private fun decodeBase64(value: String): Bitmap? {
        val data = value.substringAfter("base64,", value)
        val bytes = try {
            Base64.getDecoder().decode(data)
        } catch (_: Exception) {
            return null
        }
        return decodeBitmap(bytes)
    }

    private fun decodeBitmap(bytes: ByteArray): Bitmap? = try {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val DEMO_GROUP = "Sunday Runners"
        private const val PAGE_SIZE = 10
        private val USERNAME_REGEX = Regex("^(?=.{3,24}$)[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*$")
        private val MENTION_REGEX = Regex("@([A-Za-z0-9_.]+)")
        private val APPLE_SONG_REGEX = Regex("^apple:[a-z]{2}:[1-9][0-9]{0,17}$")
        private val APPLE_URL_COUNTRY_REGEX = Regex("music\\.apple\\.com/([a-zA-Z]{2})/")
        private val APPLE_URL_TRACK_REGEX = Regex("/song/(?:[^/]+/)?(\\d+)")
        private val APPLE_URL_ALBUM_TRACK_REGEX = Regex("[?&]i=(\\d+)")
    }
}
