// The live API sends booleans as true/false in some places and 0/1 in others.
@file:UseSerializers(TolerantBoolSerializer::class)

package dev.blahaj.apollo.client

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.JsonElement

typealias EventVisibility = String
typealias LinkAction = String

/** "everyone", "friends" or "nobody". Nobody means only you can see it or, for messages, that no one can message you. */
typealias PrivacyAudience = String

val PRIVACY_AUDIENCES: List<PrivacyAudience> = listOf("everyone", "friends", "nobody")
typealias NoteVote = Int

@Serializable(with = ApolloTimeSerializer::class)
@JvmInline
value class ApolloTime(val epochSeconds: Long)

@Serializable
data class UserMention(
    val id: String,
    val username: String,
)

@Serializable
data class ProfilePrivacy(
    @Serializable(with = TolerantStringOrNullSerializer::class) val age: String? = null,
    @Serializable(with = TolerantStringOrNullSerializer::class) val bio: String? = null,
    @Serializable(with = TolerantStringOrNullSerializer::class) val friendCount: String? = null,
    @Serializable(with = TolerantStringOrNullSerializer::class) val messages: String? = null,
)

/** Whether others see that you are typing and that you have read their messages. */
@Serializable
data class ChatActivity(
    val typing: Boolean? = null,
    val receipts: Boolean? = null,
)

@Serializable
data class UserProfile(
    val id: String,
    val name: String,
    val username: String,
    val age: Int? = null,
    val birthday: String? = null,
    @Serializable(with = TolerantStringOrNullSerializer::class) val revision: String? = null,
    val lastSeen: ApolloTime? = null,
    val localPicture: String? = null,
    val canMessage: Boolean? = null,
    val verified: Boolean? = null,
)

@Serializable
data class MessageReaction(
    val emoji: String,
    val count: Int,
    val mine: Boolean,
)

@Serializable
data class MessageQuote(
    val seq: Long,
    val sender: String,
    val text: String? = null,
    @Serializable(with = ImageRefSerializer::class) val image: String? = null,
    val gifID: String? = null,
    val voiceDuration: Double? = null,
    val videoDuration: Double? = null,
)

/** What the values in [Message.receipts] mean, going by live messages; the iOS code hasn't been checked. */
const val RECEIPT_DELIVERED = 1
const val RECEIPT_READ = 2

@Serializable
data class Message(
    val clientID: String? = null,
    val seq: Long,
    val sender: String,
    val text: String? = null,
    val sent: Boolean? = null,
    val created: ApolloTime,
    @Serializable(with = ImageRefSerializer::class) val image: String? = null,
    @Serializable(with = LenientMentions::class) val mentions: List<UserMention> = emptyList(),
    val blast: Boolean? = null,
    val gifID: String? = null,
    val voiceDuration: Double? = null,
    val videoDuration: Double? = null,
    val snap: Boolean? = null,
    val opened: Boolean? = null,
    val expired: Boolean? = null,
    @Serializable(with = LenientReactions::class) val reactions: List<MessageReaction> = emptyList(),
    val storyCard: StoryCard? = null,
    @Serializable(with = LenientMessageNoteReply::class) val noteReply: MessageNoteReply? = null,
    /** On my own messages: how far each recipient got, by user id. See [RECEIPT_DELIVERED] and [RECEIPT_READ]. */
    @Serializable(with = ReceiptsSerializer::class) val receipts: Map<String, Int> = emptyMap(),
    val needsDelivery: Boolean? = null,
    val needsRead: Boolean? = null,
    val unsent: Boolean? = null,
    /** How often it was edited, which is also what an edit has to name as the version it replaces. Absent when never edited. */
    @Serializable(with = TolerantLongOrNullSerializer::class) val editCount: Long? = null,
    val reply: MessageQuote? = null,
)

/** The note a chat message replies to. Its text is in the current [AppState.notes]. */
@Serializable
data class MessageNoteReply(
    val id: String? = null,
)

/** A story sent into a chat. Once the story is gone the server keeps only [kind]. */
@Serializable
data class StoryCard(
    /** "tag" for an invitation to collaborate, "share" for a story someone sent, "reply" for the one a message answers (seen live, no status). */
    val kind: String,
    @Serializable(with = TolerantStringOrNullSerializer::class) val id: String? = null,
    /** "sent" for the sender; "pending", "listed" or "hidden" for the person invited. */
    @Serializable(with = TolerantStringOrNullSerializer::class) val status: String? = null,
    /** "friends" or "public". */
    @Serializable(with = TolerantStringOrNullSerializer::class) val audience: String? = null,
    @Serializable(with = TolerantLongOrNullSerializer::class) val expires: Long? = null,
) {
    val isInvitation: Boolean get() = kind == "tag"
    val isReply: Boolean get() = kind == "reply"
}

/** What sending a story does: ask someone to put it on their profile too, or only show it to them. */
enum class StorySend(internal val wire: String) { Invite("invite"), Share("share") }

@Serializable
data class StoryRecipients(
    /** When listing: who can get the story. After sending: who was asked for. */
    @Serializable(with = LenientStrings::class) val recipients: List<String> = emptyList(),
    /** Everyone who already has it. */
    @Serializable(with = LenientStrings::class) val sent: List<String> = emptyList(),
    val isPublic: Boolean? = null,
    /** Invitations left for this story; only for [StorySend.Invite]. */
    val remaining: Int? = null,
)

@Serializable
data class GroupPreview(
    @Serializable(with = TolerantStringOrNullSerializer::class) val name: String? = null,
    val count: Int,
    val member: Boolean = false,
)

@Serializable
data class GroupInvite(
    @Serializable(with = TolerantStringOrNullSerializer::class) val code: String? = null,
    @Serializable(with = TolerantStringOrNullSerializer::class) val link: String? = null,
)

enum class GroupAccess(internal val wire: String) {
    /** Anyone with the link can join, and members can add friends. */
    Open("open"),
    Close("close"),

    /** A new link; the old one stops working. */
    ReplaceLink("replace"),
}

@Serializable
data class GroupDetails(
    val creator: String? = null,
    val name: String? = null,
    @Serializable(with = TolerantLongOrNullSerializer::class) val revision: Long? = null,
    /** Changes with the group's photo; null when there is none (the server sends 0). */
    @Serializable(with = ImageRefSerializer::class) val picture: String? = null,
    val isPublic: Boolean? = null,
)

@Serializable(with = PersonRefSerializer::class)
data class PersonRef(
    val id: String,
    val profile: UserProfile? = null,
)

@Serializable(with = GoingSerializer::class)
data class Going(
    val count: Int? = null,
    val me: Boolean? = null,
)

/** Muted until turned back on. */
const val MUTED_FOREVER = -1L

/** iOS stops recording a voice message here. */
const val MAX_VOICE_SECONDS = 60
internal const val MAX_VOICE_BYTES = 2 * 1024 * 1024
const val MAX_CHAT_VIDEO_SECONDS = 60
const val MAX_CHAT_VIDEO_BYTES = 8_000_000
const val MAX_STORY_VIDEO_SECONDS = 10
const val MAX_STORY_VIDEO_BYTES = 5_000_000

@Serializable
data class Room(
    val id: String,
    @Serializable(with = LenientPersonRefs::class) val members: List<PersonRef> = emptyList(),
    /** The server says only whether there are unread messages, not how many. */
    val unread: Boolean = false,
    @Serializable(with = LenientMessages::class) val messages: List<Message> = emptyList(),
    val canSend: Boolean = false,
    val pastGroup: Boolean? = null,
    val group: GroupDetails? = null,
    @Serializable(with = LenientStrings::class) val typing: List<String> = emptyList(),
    /** Set while I marked the chat as unread myself; reading it has to name this. */
    @Serializable(with = TolerantStringOrNullSerializer::class) val reminder: String? = null,
    /** Present while the chat is pinned. */
    @Serializable(with = TolerantLongOrNullSerializer::class) val pinPriority: Long? = null,
    /** [MUTED_FOREVER], or when the mute ends in Unix seconds. Absent when not muted. */
    @Serializable(with = TolerantLongOrNullSerializer::class) val mutedUntil: Long? = null,
    @Serializable(with = TolerantLongOrNullSerializer::class) val revision: Long? = null,
    val pulse: JsonElement? = null,
    val hasEarlier: Boolean? = null,
    val clearedThrough: Long? = null,
)

@Serializable
data class RoomHistoryResponse(
    @Serializable(with = LenientMessages::class) val messages: List<Message> = emptyList(),
    val hasEarlier: Boolean = false,
    val clearedThrough: Long? = null,
    @Serializable(with = TolerantLongOrNullSerializer::class) val revision: Long? = null,
)

@Serializable
data class StoryPollResult(
    val closed: Boolean,
    val choice: Int? = null,
    @Serializable(with = LenientInts::class) val counts: List<Int> = emptyList(),
)

@Serializable
data class StoryPollReadResult(
    val closed: Boolean,
    val choice: Int? = null,
    @Serializable(with = NullableLenientInts::class) val counts: List<Int>? = null,
)

@Serializable
data class StoryPoll(
    val question: String? = null,
    @Serializable(with = LenientStrings::class) val options: List<String> = emptyList(),
    val x: Double? = null,
    val y: Double? = null,
    val scale: Double? = null,
    val rotation: Double? = null,
    val aspect: Double? = null,
    val closed: Boolean? = null,
    val choice: Int? = null,
    @Serializable(with = NullableLenientInts::class) val counts: List<Int>? = null,
)

@Serializable
data class Story(
    val id: String,
    val author: String,
    val text: String? = null,
    val score: Int? = null,
    val vote: Int? = null,
    @Serializable(with = ImageRefSerializer::class) val image: String? = null,
    val public: Boolean = false,
    val created: ApolloTime = ApolloTime(0),
    val viewed: Boolean = false,
    val viewCount: Int? = null,
    val otherUpvotes: Int? = null,
    val poll: StoryPoll? = null,
    @Serializable(with = TolerantBoolSerializer::class) val video: Boolean = false,
    val musicId: String? = null,
    val songLink: String? = null,
    val musicVolume: Double? = null,
    val originalVolume: Double? = null,
    @Serializable(with = LenientMentions::class) val mentions: List<UserMention> = emptyList(),
    @Serializable(with = LenientPersonRefs::class) val collaborators: List<PersonRef> = emptyList(),
    /** Filled when the server sends the author as a person instead of an id, see [StorySerializer]. */
    val authorProfile: UserProfile? = null,
    /** Set on a reshared story: whose story it was, and the story whose photo or video to show. */
    val resharedFrom: UserProfile? = null,
    val mediaId: String? = null,
    /** The story this one reshares, as far as the server tells: without when it was posted, its votes or its poll. */
    val original: Story? = null,
    /** What was written when resharing. [text] is then what the original says. */
    val caption: String? = null,
)

@Serializable
data class StoryViewer(
    val person: UserProfile,
    val viewedAt: ApolloTime,
)

@Serializable
data class StoryViewersResponse(
    @Serializable(with = LenientViewers::class) val viewers: List<StoryViewer> = emptyList(),
)

@Serializable
data class MeetupEvent(
    val id: String,
    val title: String,
    val location: String? = null,
    val date: ApolloTime = ApolloTime(0),
    val going: Going = Going(),
    val host: PersonRef? = null,
    @Serializable(with = LenientPersonRefs::class) val attendees: List<PersonRef> = emptyList(),
    @Serializable(with = ImageRefSerializer::class) val image: String? = null,
    val visibility: String? = null,
    @Serializable(with = LenientPersonRefs::class) val invitees: List<PersonRef> = emptyList(),
    val invited: Boolean? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @Serializable(with = TolerantLongOrNullSerializer::class) val revision: Long? = null,
    @Serializable(with = TolerantLongOrNullSerializer::class) val coverRevision: Long? = null,
)

@Serializable
data class NotificationItem(
    val id: String,
    val kind: String,
    val actor: PersonRef? = null,
    val name: String? = null,
    val created: ApolloTime = ApolloTime(0),
    val seen: Boolean = false,
    val roomID: String? = null,
    val eventID: String? = null,
    val eventTitle: String? = null,
    val seq: Long? = null,
    val preview: String? = null,
    /** The actor's photo revision. */
    @Serializable(with = TolerantStringOrNullSerializer::class) val revision: String? = null,
    val opened: Boolean? = null,
    val invited: Boolean? = null,
    val responseCount: Int? = null,
)

@Serializable
data class NotificationCursor(
    @Serializable(with = TolerantStringOrNullSerializer::class) val before: String? = null,
    /** Opaque: the live server sends a list here. Send it back as it came. */
    val skip: JsonElement? = null,
)

@Serializable
data class NotificationsHistoryResponse(
    @Serializable(with = LenientNotifications::class) val items: List<NotificationItem> = emptyList(),
    val more: Boolean = false,
    @Serializable(with = TolerantStringOrNullSerializer::class) val through: String? = null,
    val cursor: NotificationCursor? = null,
)

@Serializable
data class BlastStatus(
    val nextAvailable: ApolloTime? = null,
    val muted: Boolean? = null,
)

@Serializable
data class AppState(
    @Serializable(with = LenientUserProfiles::class) val friends: List<UserProfile> = emptyList(),
    @Serializable(with = LenientUserProfiles::class) val incoming: List<UserProfile> = emptyList(),
    @Serializable(with = LenientUserProfiles::class) val outgoing: List<UserProfile> = emptyList(),
    @Serializable(with = LenientUserProfiles::class) val blocked: List<UserProfile> = emptyList(),
    @Serializable(with = LenientStories::class) val stories: List<Story> = emptyList(),
    @Serializable(with = LenientNotes::class) val notes: List<Note> = emptyList(),
    @Serializable(with = LenientRooms::class) val rooms: List<Room> = emptyList(),
    @Serializable(with = LenientNotifications::class) val notifications: List<NotificationItem> = emptyList(),
    val unseenNotifications: Int = 0,
    @Serializable(with = LenientEvents::class) val events: List<MeetupEvent> = emptyList(),
    val blast: BlastStatus? = null,
    val profilePrivacy: ProfilePrivacy? = null,
    val role: String? = null,
    val canCancelEvents: Boolean? = null,
    val canRetryStories: Boolean? = null,
    val receiptRoutes: Boolean? = null,
    val canReportMessages: Boolean? = null,
    val canReportProfiles: Boolean? = null,
    val canReportEvents: Boolean? = null,
    val storyCards: Boolean? = null,
    val chatVideos: Boolean? = null,
    val groupDetails: Boolean? = null,
    val publicGroups: Boolean? = null,
    val chatActivity: ChatActivity? = null,
    val messageControls: Boolean? = null,
    val messageEditing: Boolean? = null,
    val chatPins: Boolean? = null,
    val conversationSettings: Boolean? = null,
    val collaborationInvites: Boolean? = null,
    val storyReshares: Boolean? = null,
    val accountVerified: Boolean? = null,
    val accountApolloAffiliated: Boolean? = null,
    val sharedUpvotes: Boolean? = null,
    val lastAttended: JsonElement? = null,
    val musicEnabled: Boolean? = null,
)

@Serializable
data class ProfileDetailResponse(
    val profile: UserProfile,
    val bio: String? = null,
    @Serializable(with = LenientMentions::class) val bioMentions: List<UserMention> = emptyList(),
    @Serializable(with = LenientStories::class) val pins: List<Story> = emptyList(),
    val friendCount: Int? = null,
    @Serializable(with = LenientStories::class) val stories: List<Story> = emptyList(),
    val canMessage: Boolean? = null,
    val profilePrivacy: ProfilePrivacy? = null,
)

@Serializable
data class DiscoverPerson(
    val person: UserProfile,
    val mutualCount: Int? = null,
)

@Serializable
data class DiscoverResponse(
    @Serializable(with = LenientDiscoverPeople::class) val people: List<DiscoverPerson> = emptyList(),
    val next: String? = null,
)

@Serializable
data class LoginRequest(
    val provider: String,
    val token: String,
)

@Serializable
data class ApiReply(
    val token: String? = null,
    val nonce: String? = null,
    val id: String? = null,
    @Serializable(with = TolerantStringOrNullSerializer::class) val roomID: String? = null,
    @Serializable(with = TolerantStringOrNullSerializer::class) val status: String? = null,
    @Serializable(with = TolerantLongOrNullSerializer::class) val seq: Long? = null,
    val profile: UserProfile? = null,
    @Serializable(with = LenientReactions::class) val reactions: List<MessageReaction> = emptyList(),
    val chatActivity: ChatActivity? = null,
    val viewCount: Int? = null,
    @Serializable(with = LenientMentions::class) val mentions: List<UserMention> = emptyList(),
    @Serializable(with = LenientMentions::class) val bioMentions: List<UserMention> = emptyList(),
    val profilePrivacy: ProfilePrivacy? = null,
    val recipientCount: Int? = null,
    val nextAvailable: ApolloTime? = null,
    val muted: Boolean? = null,
    @Serializable(with = TolerantLongOrNullSerializer::class) val revision: Long? = null,
    @Serializable(with = TolerantLongOrNullSerializer::class) val coverRevision: Long? = null,
    val unseenNotifications: Int? = null,
    val replayed: Boolean? = null,
    val created: ApolloTime? = null,
    val isPublic: Boolean? = null,
)

@Serializable
data class OkResponse(
    val ok: Boolean? = null,
)

@Serializable
data class SendMessageOptions(
    val text: String? = null,
    val clientID: String? = null,
    val autoRead: Boolean? = null,
    val requestReceipts: Boolean? = null,
    val photo: String? = null,
    /** Base64-encoded JPEG view-once photo attachment (mutually exclusive with photo/gifID). */
    val snap: String? = null,
    val gifID: String? = null,
    /** Seq of the message being replied to (actual wire key: replyTo). */
    val replyTo: Long? = null,
    val mentions: List<UserMention>? = null,
)

@Serializable
data class StoryPollInput(
    val question: String,
    val options: List<String>,
    val x: Double? = null,
    val y: Double? = null,
    val scale: Double? = null,
    val rotation: Double? = null,
    val aspect: Double? = null,
)

@Serializable
data class CreateStoryOptions(
    val photo: String? = null,
    /** A finished H.264 MP4 in base64; [photo] is then its still picture. */
    val video: String? = null,
    val text: String? = null,
    val isPublic: Boolean? = null,
    val clientID: String? = null,
    val overlayText: String? = null,
    val notifyTags: List<String>? = null,
    val poll: StoryPollInput? = null,
    val songLink: String? = null,
    val musicId: String? = null,
    val musicVolume: Double? = null,
    val originalVolume: Double? = null,
)

@Serializable
data class CreateStoryResponse(
    val id: String,
    @Serializable(with = LenientMentions::class) val mentions: List<UserMention> = emptyList(),
    val created: ApolloTime? = null,
    val isPublic: Boolean? = null,
)

@Serializable
data class SetProfileOptions(
    val name: String? = null,
    val username: String? = null,
    val birthday: String? = null,
    val avatar: String? = null,
)

@Serializable
data class SetBioResponse(
    val ok: Boolean? = null,
    @Serializable(with = LenientMentions::class) val bioMentions: List<UserMention> = emptyList(),
)

data class CreateEventOptions(
    val title: String,
    val location: String,
    val date: Any,
    val visibility: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val photo: String? = null,
    val invitees: List<String>? = null,
    val clientID: String? = null,
)

@Serializable
data class CreateEventResponse(
    val ok: Boolean = false,
    val id: String,
)

data class RsvpEventOptions(
    val eventId: String,
    val going: Boolean,
    val revision: Long? = null,
    val invitees: List<String>? = null,
)

data class CancelEventOptions(
    val eventId: String,
    val revision: Long? = null,
)

@Serializable
data class Note(
    val id: String,
    val owner: String,
    val text: String,
    val expires: Long,
    val score: Int,
    val vote: Int,
)

@Serializable
data class SetNoteResponse(
    val note: Note,
)

@Serializable
data class VoteNoteResponse(
    val score: Int,
    val vote: Int,
)

@Serializable
data class DeleteNoteResponse(
    val ok: Boolean,
)

data class StoryMedia(
    val data: ByteArray,
    val contentType: String,
    val extension: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StoryMedia) return false
        return data.contentEquals(other.data) && contentType == other.contentType && extension == other.extension
    }

    override fun hashCode(): Int {
        var result = data.contentHashCode()
        result = 31 * result + contentType.hashCode()
        result = 31 * result + extension.hashCode()
        return result
    }
}

data class GetStoryMediaOptions(
    val thumbnailOnly: Boolean = false,
)

data class EditEventOptions(
    val eventId: String,
    /** Current event revision (required by the server to avoid overwriting concurrent changes). */
    val revision: Long,
    val title: String,
    val location: String,
    /** Unix epoch seconds (Long), ISO-8601 String, or java.util.Date. */
    val date: Any,
    /** Server requires "public" or "private" on edit. */
    val visibility: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Optional replacement base64-encoded JPEG cover photo. */
    val photo: String? = null,
    val removePhoto: Boolean? = null,
    val invitees: List<String>? = null,
    val clientID: String? = null,
)

data class MessagePhoto(
    val data: ByteArray,
    val contentType: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MessagePhoto) return false
        return data.contentEquals(other.data) && contentType == other.contentType
    }

    override fun hashCode(): Int = 31 * data.contentHashCode() + contentType.hashCode()
}

@Serializable
data class PhoneStatus(
    val available: Boolean = false,
    val verified: Boolean = false,
)

@Serializable
data class PhoneMatchResponse(
    @Serializable(with = LenientUserProfiles::class) val matches: List<UserProfile> = emptyList(),
    @Serializable(with = LenientUserProfiles::class) val people: List<UserProfile> = emptyList(),
)

val REPORT_REASONS: List<String> = listOf(
    "Spam",
    "Inappropriate content",
    "Harassment",
    "Other",
)
