package dev.blahaj.apollo.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import dev.blahaj.apollo.client.EditEventOptions
import dev.blahaj.apollo.client.GifItem
import dev.blahaj.apollo.client.MessagePhoto
import dev.blahaj.apollo.client.PhoneMatchResponse
import dev.blahaj.apollo.client.PhoneStatus
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.ProfilePrivacy
import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.CreateStoryOptions
import dev.blahaj.apollo.client.CreateStoryResponse
import dev.blahaj.apollo.client.DiscoverResponse
import dev.blahaj.apollo.client.GroupAccess
import dev.blahaj.apollo.client.GroupPreview
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageNoteReply
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.NotificationsHistoryResponse
import dev.blahaj.apollo.client.ProfileDetailResponse
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.RoomHistoryResponse
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryMedia
import dev.blahaj.apollo.client.StoryPollReadResult
import dev.blahaj.apollo.client.StoryPollResult
import dev.blahaj.apollo.client.StoryRecipients
import dev.blahaj.apollo.client.StorySend
import dev.blahaj.apollo.client.StoryViewer
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.client.VoteNoteResponse
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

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

/** A finished video file and a still picture of it, ready to upload. */
class PreparedVideo(val mp4: ByteArray, val preview: ByteArray)

/** A part of a video on the phone, and all that is needed to convert it again after a restart. */
@Serializable
data class VideoSource(val uri: String, val startMs: Long, val endMs: Long, val durationMs: Long, val width: Int, val height: Int)

/** A video to send. Its file is made only when its turn comes; until then [poster] stands for it in the chat. */
class VideoToSend(
    val seconds: Double,
    val poster: ByteArray,
    val source: VideoSource? = null,
    private val prepare: suspend () -> PreparedVideo,
) {
    private var ready: PreparedVideo? = null

    /** Kept, so a retry doesn't do the work again. */
    suspend fun prepared(): PreparedVideo = ready ?: prepare().also { ready = it }
}

/** One of several messages that go out together. */
class Outgoing(
    val text: String? = null,
    val photoJpeg: ByteArray? = null,
    val snap: Boolean? = null,
    val video: VideoToSend? = null,
    val clientId: String = UUID.randomUUID().toString(),
)

data class PendingMessage(
    val clientId: String,
    val roomId: String,
    val text: String? = null,
    val photoJpeg: ByteArray? = null,
    val snap: Boolean? = null,
    val gifId: String? = null,
    val reply: MessageQuote? = null,
    val mentions: List<UserMention>? = null,
    /** An M4A recording, [voiceSeconds] long. */
    val voice: ByteArray? = null,
    val voiceSeconds: Double? = null,
    val video: VideoToSend? = null,
    /** Shared by messages of one [ApolloRepository.sendInOrder], which must arrive in that order. */
    val batch: String? = null,
    val createdAt: Long = 0L,
    val state: PendingStatus = PendingStatus.Sending,
    val noteReply: MessageNoteReply? = null,
) {
    /** Only text messages carry a note reference; combining one with media hasn't been verified. */
    val textNoteReply: MessageNoteReply?
        get() = noteReply?.takeIf {
            !it.id.isNullOrBlank() && !text.isNullOrBlank() && photoJpeg == null && snap != true &&
                gifId == null && voice == null && voiceSeconds == null && video == null
        }
}

private val NO_SENDING = Sending()

interface ApolloRepository {
    val isDemo: Boolean
    val me: StateFlow<UserProfile?>
    val state: StateFlow<AppState?>
    val sync: StateFlow<SyncStatus>

    /** True once Apollo has said this sign-in has no profile. Until one is made, everything but `/me` is refused. */
    val needsProfile: StateFlow<Boolean>
    val pendingMessages: StateFlow<Map<String, List<PendingMessage>>>

    /** What is on its way right now. */
    val sending: Sending get() = NO_SENDING

    /** Runs [block] for as long as this account is signed in, whichever screens close meanwhile. */
    fun launchSending(block: suspend CoroutineScope.() -> Unit) {
        CoroutineScope(Dispatchers.Main.immediate + SupervisorJob()).launch(block = block)
    }

    suspend fun refresh()
    fun setActiveRoom(roomId: String?)
    fun close() {}

    fun avatarModel(userId: String, revision: String?): Any?
    fun storyModel(story: Story): Any?
    fun eventModel(event: MeetupEvent): Any?

    /** A story's picture when only its id is known, as in a chat card. */
    fun storyCardModel(storyId: String): Any? = null

    /** The photo someone gave the group, or null when it has none. */
    fun groupPhotoModel(room: Room): Any? = null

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
    /** Sends a private text reply to a note, with the same pending message and retry as [sendMessage]. */
    suspend fun replyToNote(
        roomId: String,
        noteId: String,
        text: String,
        clientId: String = UUID.randomUUID().toString(),
    ): Result<Long?> = Result.failure(UnsupportedOperationException("Note replies aren't available here."))

    /** Sends a recording ([audio] is an M4A file) like [sendMessage], with the same pending message and retry. */
    suspend fun sendVoice(roomId: String, audio: ByteArray, seconds: Double, clientId: String = UUID.randomUUID().toString()): Result<Long?>

    /**
     * Sends [items] one after another. When one fails the rest wait behind it, and retrying any of them carries on from there, so the
     * order holds.
     */
    suspend fun sendInOrder(roomId: String, items: List<Outgoing>): Result<Unit>

    /** Address of a chat video, or null when there is none to play (demo). */
    fun messageVideoUrl(seq: Long): String? = null

    /** The sound of a voice message, as an M4A file. */
    suspend fun getVoice(seq: Long): Result<ByteArray>
    suspend fun retryPending(roomId: String, clientId: String): Result<Long?>
    fun discardPending(roomId: String, clientId: String)

    suspend fun reactMessage(seq: Long, reaction: String): Result<List<MessageReaction>>
    suspend fun unsendMessage(seq: Long): Result<Unit>

    /** Pass the same [clientId] to try the same edit again. */
    suspend fun editMessage(seq: Long, text: String, clientId: String = UUID.randomUUID().toString()): Result<Unit>

    /** Shows or hides that I'm typing, unless that is turned off in Settings. */
    fun setTyping(roomId: String, active: Boolean) {}

    suspend fun setChatPinned(roomId: String, pinned: Boolean): Result<Unit>

    /** [until] is `MUTED_FOREVER`, 0 for not muted, or the Unix time in seconds when the mute ends. */
    suspend fun setChatMuted(roomId: String, until: Long): Result<Unit>
    suspend fun setChatUnread(roomId: String, unread: Boolean): Result<Unit>

    /** Removes the messages so far, for me only. */
    suspend fun clearChat(roomId: String): Result<Unit>
    suspend fun setBlocked(userId: String, blocked: Boolean): Result<Unit>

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

    /** [link] is a group link or its code. */
    suspend fun previewGroup(link: String): Result<GroupPreview>

    /** Gives the group's room id, or null when it can't be told which chat it is. */
    suspend fun joinGroup(link: String): Result<String?>

    /** The link to send to others. Only public groups have one. */
    suspend fun groupInviteLink(roomId: String): Result<String>
    suspend fun setGroupAccess(roomId: String, access: GroupAccess): Result<Unit>

    /** An empty name shows the members' names; what is left out stays as it is. */
    suspend fun setGroupDetails(
        roomId: String,
        name: String? = null,
        photoJpeg: ByteArray? = null,
        removePhoto: Boolean = false,
    ): Result<Unit>
    suspend fun addToGroup(roomId: String, friendId: String): Result<Unit>
    suspend fun leaveGroup(roomId: String): Result<Unit>

    suspend fun setNote(text: String): Result<Note>
    suspend fun deleteNote(noteId: String): Result<Unit>
    suspend fun voteNote(noteId: String, vote: Int): Result<VoteNoteResponse>

    suspend fun createStory(options: CreateStoryOptions): Result<CreateStoryResponse>
    /** Adds someone else's [story] to mine, for the same audience. Keep [clientID] when trying again. */
    suspend fun reshareStory(story: Story, text: String, clientID: String): Result<CreateStoryResponse>
    suspend fun deleteStory(storyId: String): Result<Unit>
    suspend fun setStoryAudience(storyId: String, public: Boolean): Result<Unit>
    suspend fun setStoryPinned(storyId: String, pinned: Boolean): Result<Unit>
    suspend fun getPollResults(storyId: String): Result<StoryPollReadResult>
    suspend fun votePoll(storyId: String, choice: Int): Result<StoryPollResult>
    suspend fun getStoryRecipients(storyId: String, mode: StorySend): Result<StoryRecipients>
    suspend fun sendStory(storyId: String, mode: StorySend, people: List<String>): Result<StoryRecipients>
    suspend fun revokeStoryInvite(storyId: String, person: String): Result<Unit>

    /** Puts a story I was invited to on my profile, or takes it off. */
    suspend fun showStoryOnProfile(storyId: String, show: Boolean): Result<Unit>
    suspend fun replyToStory(roomId: String, storyId: String, text: String, clientId: String): Result<Long?>

    /** A story that isn't in the synced list; [messageSeq] is the chat message whose card shows it. */
    suspend fun getStory(storyId: String, messageSeq: Long? = null): Result<Story>

    /** Counts me as a viewer of someone else's story. */
    fun markStoryViewed(storyId: String) {}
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
    suspend fun editEvent(o: EditEventOptions): Result<Unit> =
        Result.failure(UnsupportedOperationException("editEvent"))

    suspend fun setNotificationRead(id: Long, read: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("setNotificationRead"))

    /** Goes on past the ones that fail and returns the first failure. */
    suspend fun markNotificationsRead(ids: List<Long>): Result<Unit> =
        ids.map { setNotificationRead(it, true) }.firstOrNull { it.isFailure } ?: Result.success(Unit)
    suspend fun markNotificationOpened(id: Long): Result<Unit> =
        Result.failure(UnsupportedOperationException("markNotificationOpened"))
    suspend fun clearNotifications(through: Long): Result<Unit> =
        Result.failure(UnsupportedOperationException("clearNotifications"))

    suspend fun voteStory(storyId: String, vote: Int): Result<Unit> =
        Result.failure(UnsupportedOperationException("voteStory"))

    suspend fun reportMessage(seq: Long, reason: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("reportMessage"))
    suspend fun reportStory(storyId: String, reason: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("reportStory"))
    suspend fun reportProfile(userId: String, reason: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("reportProfile"))
    suspend fun reportEvent(eventId: String, reason: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("reportEvent"))

    suspend fun getMessagePhoto(seq: Long): Result<MessagePhoto> =
        Result.failure(UnsupportedOperationException("getMessagePhoto"))
    suspend fun openViewOncePhoto(seq: Long): Result<MessagePhoto> =
        Result.failure(UnsupportedOperationException("openViewOncePhoto"))
    suspend fun sendDeliveryReceipts(messageSeqs: List<Long>): Result<Unit> =
        Result.failure(UnsupportedOperationException("sendDeliveryReceipts"))
    suspend fun sendReadReceipts(roomId: String, messageSeqs: List<Long>): Result<Unit> =
        Result.failure(UnsupportedOperationException("sendReadReceipts"))

    suspend fun removeFriend(userId: String): Result<Unit> = cancelFriend(userId)

    suspend fun sendBlast(text: String, recipientIds: List<String>, id: String = UUID.randomUUID().toString()): Result<Unit> =
        Result.failure(UnsupportedOperationException("sendBlast"))

    suspend fun browseMusic(): Result<JsonObject> =
        Result.failure(UnsupportedOperationException("browseMusic"))
    suspend fun getMusicPreview(clipId: String): Result<JsonObject> =
        Result.failure(UnsupportedOperationException("getMusicPreview"))
    suspend fun fetchMusicClip(clipId: String): Result<JsonObject> =
        Result.failure(UnsupportedOperationException("fetchMusicClip"))

    suspend fun getPhoneStatus(): Result<PhoneStatus> =
        Result.failure(UnsupportedOperationException("getPhoneStatus"))
    suspend fun startPhoneVerification(number: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("startPhoneVerification"))
    suspend fun checkPhoneVerification(number: String, code: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("checkPhoneVerification"))
    suspend fun matchPhoneHashes(hashes: List<String>): Result<PhoneMatchResponse> =
        Result.failure(UnsupportedOperationException("matchPhoneHashes"))
    suspend fun removePhoneNumber(): Result<Unit> =
        Result.failure(UnsupportedOperationException("removePhoneNumber"))

    suspend fun logout(): Result<Unit> = Result.success(Unit)
    suspend fun deleteAccount(): Result<Unit> =
        Result.failure(UnsupportedOperationException("deleteAccount"))

    suspend fun searchGifs(query: String, apiKey: String? = null, limit: Int = 20): Result<List<GifItem>> =
        Result.success(emptyList())
}
