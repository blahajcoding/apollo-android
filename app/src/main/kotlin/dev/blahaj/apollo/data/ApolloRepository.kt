package dev.blahaj.apollo.data

import kotlinx.serialization.json.JsonElement
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.ProfilePrivacy
import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.CreateStoryOptions
import dev.blahaj.apollo.client.CreateStoryResponse
import dev.blahaj.apollo.client.DiscoverResponse
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.NotificationsHistoryResponse
import dev.blahaj.apollo.client.ProfileDetailResponse
import dev.blahaj.apollo.client.RoomHistoryResponse
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryMedia
import dev.blahaj.apollo.client.StoryPollReadResult
import dev.blahaj.apollo.client.StoryPollResult
import dev.blahaj.apollo.client.StoryViewer
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.client.VoteNoteResponse
import java.util.UUID
import kotlinx.coroutines.flow.StateFlow

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Loading : SyncStatus
    data class Offline(val message: String) : SyncStatus
    data class Error(val message: String) : SyncStatus
}

sealed interface PendingStatus {
    data object Sending : PendingStatus
    data class Failed(val message: String) : PendingStatus
}

data class PendingMessage(
    val clientId: String,
    val roomId: String,
    val text: String? = null,
    val photoJpeg: ByteArray? = null,
    val snap: Boolean? = null,
    val gifId: String? = null,
    val reply: MessageQuote? = null,
    val mentions: List<UserMention>? = null,
    val createdAt: Long = 0L,
    val state: PendingStatus = PendingStatus.Sending,
)

interface ApolloRepository {
    val isDemo: Boolean
    val me: StateFlow<UserProfile?>
    val state: StateFlow<AppState?>
    val sync: StateFlow<SyncStatus>
    val pendingMessages: StateFlow<Map<String, List<PendingMessage>>>

    suspend fun refresh()
    fun setActiveRoom(roomId: String?)
    fun close() {}

    fun avatarModel(userId: String, revision: String?): Any?
    fun storyModel(story: Story): Any?
    fun eventModel(event: MeetupEvent): Any?

    /** Where to download a chat photo that the server only flags. */
    fun messagePhotoUrl(seq: Long): String? = null

    /** Address of a story's video, or null when there is none to play (demo). */
    fun storyVideoUrl(storyId: String): String? = null

    suspend fun getRoomHistory(roomId: String, before: Long? = null): Result<RoomHistoryResponse>
    suspend fun sendMessage(
        roomId: String,
        text: String? = null,
        photoJpeg: ByteArray? = null,
        snap: Boolean? = null,
        gifId: String? = null,
        reply: MessageQuote? = null,
        mentions: List<UserMention>? = null,
        clientId: String = UUID.randomUUID().toString(),
    ): Result<Long?>
    suspend fun retryPending(roomId: String, clientId: String): Result<Long?>
    fun discardPending(roomId: String, clientId: String)

    suspend fun reactMessage(seq: Long, reaction: String): Result<List<MessageReaction>>
    suspend fun unsendMessage(seq: Long): Result<Unit>

    suspend fun setProfile(
        name: String? = null,
        username: String? = null,
        birthday: String? = null,
        avatarJpeg: ByteArray? = null,
    ): Result<UserProfile>
    suspend fun setBio(bio: String): Result<List<UserMention>>

    /** Values are "everyone", "friends" or "nobody"; fields left out stay as they are. */
    suspend fun setPrivacy(
        age: String? = null,
        bio: String? = null,
        friendCount: String? = null,
        messages: String? = null,
    ): Result<ProfilePrivacy>
    suspend fun setChatActivity(typing: Boolean? = null, receipts: Boolean? = null): Result<ChatActivity>
    suspend fun setBlastsMuted(muted: Boolean): Result<Boolean>

    suspend fun createRoom(members: List<String>): Result<String>

    suspend fun setNote(text: String): Result<Note>
    suspend fun deleteNote(noteId: String): Result<Unit>
    suspend fun voteNote(noteId: String, vote: Int): Result<VoteNoteResponse>

    suspend fun createStory(options: CreateStoryOptions): Result<CreateStoryResponse>
    suspend fun deleteStory(storyId: String): Result<Unit>
    suspend fun setStoryAudience(storyId: String, public: Boolean): Result<Unit>
    suspend fun setStoryPinned(storyId: String, pinned: Boolean): Result<Unit>
    suspend fun getPollResults(storyId: String): Result<StoryPollReadResult>
    suspend fun votePoll(storyId: String, choice: Int): Result<StoryPollResult>
    suspend fun getStoryViewers(storyId: String): Result<List<StoryViewer>>
    suspend fun getStoryMedia(storyId: String, thumbnailOnly: Boolean = false): Result<StoryMedia>

    suspend fun getProfile(userId: String): Result<ProfileDetailResponse>
    suspend fun findUser(username: String): Result<UserProfile>
    suspend fun discoverUsers(query: String? = null, cursor: String? = null): Result<DiscoverResponse>

    suspend fun addFriend(userId: String): Result<Unit>
    suspend fun acceptFriend(userId: String): Result<Unit>
    suspend fun declineFriend(userId: String): Result<Unit>
    suspend fun cancelFriend(userId: String): Result<Unit>

    suspend fun listNotifications(
        newFirst: Boolean? = null,
        before: String? = null,
        skip: JsonElement? = null,
    ): Result<NotificationsHistoryResponse>

    suspend fun createEvent(o: CreateEventOptions): Result<String>
    suspend fun rsvpEvent(
        eventId: String,
        going: Boolean,
        revision: Long? = null,
        invitees: List<String>? = null,
    ): Result<Unit>
    suspend fun cancelEvent(eventId: String, revision: Long? = null): Result<Unit>
}
