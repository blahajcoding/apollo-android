package dev.blahaj.apollo.ui.foundation

import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.ProfilePrivacy
import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.CreateStoryOptions
import dev.blahaj.apollo.client.CreateStoryResponse
import dev.blahaj.apollo.client.DiscoverPerson
import dev.blahaj.apollo.client.DiscoverResponse
import dev.blahaj.apollo.client.Going
import dev.blahaj.apollo.client.GroupAccess
import dev.blahaj.apollo.client.GroupPreview
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.NotificationsHistoryResponse
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.client.ProfileDetailResponse
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.RoomHistoryResponse
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryPoll
import dev.blahaj.apollo.client.StoryMedia
import dev.blahaj.apollo.client.StoryPollReadResult
import dev.blahaj.apollo.client.StoryPollResult
import dev.blahaj.apollo.client.StoryRecipients
import dev.blahaj.apollo.client.StorySend
import dev.blahaj.apollo.client.StoryViewer
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.client.VoteNoteResponse
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.PendingMessage
import dev.blahaj.apollo.data.SyncStatus
import kotlinx.coroutines.flow.MutableStateFlow

object FakeData {
    val me = UserProfile(
        id = "u-me",
        name = "Avery Quinn",
        username = "averyq",
        age = 27,
        birthday = "1999-04-12",
        revision = "1",
        lastSeen = ApolloTime(1_800_000_000),
        canMessage = true,
    )
    val mina = UserProfile("u-mina", "Mina Okafor", "minao", 26, revision = "1", lastSeen = ApolloTime(1_800_000_400))
    val theo = UserProfile("u-theo", "Theo Lindqvist", "theol", 29, revision = "1")
    val rafi = UserProfile("u-rafi", "Rafi Haddad", "rafi.h", 25, revision = "1")
    val suki = UserProfile("u-suki", "Suki Tan", "sukitan", 24, revision = "1")
    val friends = listOf(mina, theo, rafi, suki)
    val stories = listOf(
        Story(id = "s-1", author = mina.id, text = "Tea at five?", public = true, viewed = false, created = ApolloTime(1_800_000_100)),
        Story(
            id = "s-2",
            author = theo.id,
            text = "Sunset run",
            poll = StoryPoll(question = "Which trail?", options = listOf("North", "South")),
            public = false,
            created = ApolloTime(1_800_000_200),
        ),
    )
    val events = listOf(
        MeetupEvent(
            id = "e-1",
            title = "Courtyard picnic",
            location = "Riverside park",
            date = ApolloTime(1_800_100_000),
            going = Going(count = 3, me = true),
            host = PersonRef(mina.id, mina),
            attendees = listOf(PersonRef(mina.id, mina), PersonRef(theo.id, theo)),
            visibility = "public",
        ),
        MeetupEvent(
            id = "e-2",
            title = "Board game evening",
            location = "Community hall",
            date = ApolloTime(1_800_200_000),
            going = Going(count = 2, me = false),
            host = PersonRef(suki.id, suki),
            visibility = "friends",
        ),
    )
    val rooms = listOf(
        Room(
            id = "r-1",
            members = listOf(PersonRef(mina.id, mina)),
            unread = true,
            messages = listOf(
                Message(seq = 1, sender = mina.id, text = "Still on for tea?", created = ApolloTime(1_800_000_000)),
            ),
            canSend = true,
        ),
    )
    val state = AppState(
        friends = friends,
        incoming = listOf(rafi, suki),
        stories = stories,
        events = events,
        rooms = rooms,
        notes = listOf(Note("n-1", mina.id, "Bring the blue mug", 1_800_050_000, 2, 0)),
        unseenNotifications = 4,
    )
}

class FakeApolloRepository(
    initialMe: UserProfile? = FakeData.me,
    initialState: AppState? = FakeData.state,
) : ApolloRepository {
    override val isDemo: Boolean = true
    override val me: MutableStateFlow<UserProfile?> = MutableStateFlow(initialMe)
    override val state: MutableStateFlow<AppState?> = MutableStateFlow(initialState)
    override val sync: MutableStateFlow<SyncStatus> = MutableStateFlow(SyncStatus.Idle)
    override val needsProfile: MutableStateFlow<Boolean> = MutableStateFlow(initialMe == null)
    override val pendingMessages: MutableStateFlow<Map<String, List<PendingMessage>>> = MutableStateFlow(emptyMap())
    var refreshCalls = 0
    var setProfileCalls = 0
    var onRefresh: (suspend () -> Unit)? = null
    var onSetProfile: (suspend (String?, String?, String?, ByteArray?) -> Result<UserProfile>)? = null

    override suspend fun refresh() {
        refreshCalls++
        onRefresh?.invoke()
        sync.value = SyncStatus.Idle
    }

    override fun setActiveRoom(roomId: String?) {}

    override fun avatarModel(userId: String, revision: String?): Any? = null

    override fun storyModel(story: Story): Any? = null

    override fun eventModel(event: MeetupEvent): Any? = null

    override suspend fun getRoomHistory(roomId: String, before: Long?): Result<RoomHistoryResponse> =
        Result.success(RoomHistoryResponse())

    override suspend fun sendMessage(
        roomId: String,
        text: String?,
        photoJpeg: ByteArray?,
        snap: Boolean?,
        gifId: String?,
        reply: MessageQuote?,
        mentions: List<UserMention>?,
        clientId: String,
    ): Result<Long?> = Result.success(1L)

    override suspend fun sendVoice(roomId: String, audio: ByteArray, seconds: Double, clientId: String): Result<Long?> = Result.success(1L)

    override suspend fun sendInOrder(roomId: String, items: List<dev.blahaj.apollo.data.Outgoing>): Result<Unit> = Result.success(Unit)

    override suspend fun getVoice(seq: Long): Result<ByteArray> = Result.success(ByteArray(0))

    override suspend fun retryPending(roomId: String, clientId: String): Result<Long?> = Result.success(1L)

    override fun discardPending(roomId: String, clientId: String) {}

    override suspend fun reactMessage(seq: Long, reaction: String): Result<List<MessageReaction>> =
        Result.success(emptyList())

    override suspend fun unsendMessage(seq: Long): Result<Unit> = Result.success(Unit)

    override suspend fun editMessage(seq: Long, text: String, clientId: String): Result<Unit> = Result.success(Unit)

    override suspend fun setChatPinned(roomId: String, pinned: Boolean): Result<Unit> = Result.success(Unit)

    override suspend fun setChatMuted(roomId: String, until: Long): Result<Unit> = Result.success(Unit)

    override suspend fun setChatUnread(roomId: String, unread: Boolean): Result<Unit> = Result.success(Unit)

    override suspend fun clearChat(roomId: String): Result<Unit> = Result.success(Unit)

    override suspend fun setBlocked(userId: String, blocked: Boolean): Result<Unit> = Result.success(Unit)

    override suspend fun replyToStory(roomId: String, storyId: String, text: String, clientId: String): Result<Long?> = Result.success(1L)

    override suspend fun getStory(storyId: String, messageSeq: Long?): Result<Story> =
        Result.failure(NoSuchElementException("This story is no longer available."))

    override suspend fun setProfile(
        name: String?,
        username: String?,
        birthday: String?,
        avatarJpeg: ByteArray?,
    ): Result<UserProfile> {
        setProfileCalls++
        onSetProfile?.let { return it(name, username, birthday, avatarJpeg) }
        return Result.success(me.value ?: FakeData.me)
    }

    override suspend fun setBio(bio: String): Result<List<UserMention>> = Result.success(emptyList())

    override suspend fun setPrivacy(age: String?, bio: String?, friendCount: String?, messages: String?): Result<ProfilePrivacy> =
        Result.success(ProfilePrivacy(age, bio, friendCount, messages))

    override suspend fun setChatActivity(typing: Boolean?, receipts: Boolean?): Result<ChatActivity> =
        Result.success(ChatActivity(typing, receipts))

    override suspend fun setBlastsMuted(muted: Boolean): Result<Boolean> = Result.success(muted)

    override suspend fun createRoom(members: List<String>): Result<String> = Result.success("r-new")

    override suspend fun previewGroup(link: String): Result<GroupPreview> = Result.success(GroupPreview("Hikers", 4))

    override suspend fun joinGroup(link: String): Result<String?> = Result.success("r-joined")

    override suspend fun groupInviteLink(roomId: String): Result<String> = Result.success("friends://group/code")

    override suspend fun setGroupAccess(roomId: String, access: GroupAccess): Result<Unit> = Result.success(Unit)

    override suspend fun setGroupDetails(roomId: String, name: String?, photoJpeg: ByteArray?, removePhoto: Boolean): Result<Unit> =
        Result.success(Unit)

    override suspend fun addToGroup(roomId: String, friendId: String): Result<Unit> = Result.success(Unit)

    override suspend fun leaveGroup(roomId: String): Result<Unit> = Result.success(Unit)

    override suspend fun getStoryRecipients(storyId: String, mode: StorySend): Result<StoryRecipients> =
        Result.success(StoryRecipients(recipients = FakeData.friends.map { it.id }))

    override suspend fun sendStory(storyId: String, mode: StorySend, people: List<String>): Result<StoryRecipients> =
        Result.success(StoryRecipients(recipients = people, sent = people))

    override suspend fun revokeStoryInvite(storyId: String, person: String): Result<Unit> = Result.success(Unit)

    override suspend fun showStoryOnProfile(storyId: String, show: Boolean): Result<Unit> = Result.success(Unit)

    override suspend fun setNote(text: String): Result<Note> =
        Result.success(Note("n-new", FakeData.me.id, text, 0, 0, 0))

    override suspend fun deleteNote(noteId: String): Result<Unit> = Result.success(Unit)

    override suspend fun voteNote(noteId: String, vote: Int): Result<VoteNoteResponse> =
        Result.success(VoteNoteResponse(score = vote, vote = vote))

    override suspend fun createStory(options: CreateStoryOptions): Result<CreateStoryResponse> =
        Result.success(CreateStoryResponse(id = "s-new"))
    override suspend fun reshareStory(story: dev.blahaj.apollo.client.Story, text: String, clientID: String): Result<CreateStoryResponse> =
        Result.success(CreateStoryResponse(id = "s-new"))

    override suspend fun deleteStory(storyId: String): Result<Unit> = Result.success(Unit)

    override suspend fun setStoryAudience(storyId: String, public: Boolean): Result<Unit> = Result.success(Unit)

    override suspend fun setStoryPinned(storyId: String, pinned: Boolean): Result<Unit> = Result.success(Unit)

    override suspend fun getPollResults(storyId: String): Result<StoryPollReadResult> =
        Result.success(StoryPollReadResult(closed = false))

    override suspend fun votePoll(storyId: String, choice: Int): Result<StoryPollResult> =
        Result.success(StoryPollResult(closed = false, choice = choice, counts = listOf(1, 0)))

    override suspend fun getStoryViewers(storyId: String): Result<List<StoryViewer>> = Result.success(emptyList())

    override suspend fun getStoryMedia(storyId: String, thumbnailOnly: Boolean): Result<StoryMedia> =
        Result.success(StoryMedia(ByteArray(0), "image/jpeg", "jpg"))

    override suspend fun getProfile(userId: String): Result<ProfileDetailResponse> {
        val profile = (FakeData.friends + FakeData.me).firstOrNull { it.id == userId } ?: FakeData.mina
        return Result.success(ProfileDetailResponse(profile = profile, bio = "Invented sample bio."))
    }

    override suspend fun findUser(username: String): Result<UserProfile> = Result.success(FakeData.mina)

    override suspend fun discoverUsers(query: String?, cursor: String?): Result<DiscoverResponse> =
        Result.success(DiscoverResponse(people = listOf(DiscoverPerson(FakeData.rafi, 3)), next = null))

    override suspend fun addFriend(userId: String): Result<Unit> = Result.success(Unit)

    override suspend fun acceptFriend(userId: String): Result<Unit> = Result.success(Unit)

    override suspend fun declineFriend(userId: String): Result<Unit> = Result.success(Unit)

    override suspend fun cancelFriend(userId: String): Result<Unit> = Result.success(Unit)

    override suspend fun listNotifications(
        newFirst: Boolean?,
        before: String?,
        skip: kotlinx.serialization.json.JsonElement?,
    ): Result<NotificationsHistoryResponse> = Result.success(NotificationsHistoryResponse())

    override suspend fun createEvent(o: CreateEventOptions): Result<String> = Result.success("e-new")

    override suspend fun rsvpEvent(
        eventId: String,
        going: Boolean,
        revision: Long?,
        invitees: List<String>?,
    ): Result<Unit> = Result.success(Unit)

    override suspend fun cancelEvent(eventId: String, revision: Long?): Result<Unit> = Result.success(Unit)
}
