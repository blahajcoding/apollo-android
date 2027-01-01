package dev.blahaj.apollo.client

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Base64
import java.util.Date
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

sealed class PollStateResult {
    data object NotModified : PollStateResult()
    data class Updated(val state: AppState) : PollStateResult()
}

private const val CONFLICT_MARKER = "Your note changed. Reopen it to try again."
private const val CONFLICT_MESSAGE =
    "Your note changed. Reopen it to try again. A note already exists and cannot be changed directly. " +
        "Delete the existing note first (deleteNote / apollo_delete_note) or wait until it expires " +
        "(about 24 hours after creation)."

private val NUMERIC_DATE_REGEX = Regex("^\\d+(\\.\\d+)?$")

/** Apollo's limit of invitations to collaborate on one story. */
const val MAX_COLLABORATORS = 10

class ApolloClient(
    token: String? = null,
    val baseUrl: String = DEFAULT_APOLLO_BASE_URL,
    http: OkHttpClient = OkHttpClient(),
) {
    @Volatile
    var token: String? = token

    val http: OkHttpClient = http.newBuilder()
        .callTimeout(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val videoHttp: OkHttpClient = this.http.newBuilder()
        .callTimeout(VIDEO_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    private val transport = ApolloHttpTransport(
        baseUrl = baseUrl,
        tokenProvider = { this.token },
        jsonClient = this.http,
        videoClient = videoHttp,
        uploadClient = videoHttp.newBuilder().callTimeout(VIDEO_UPLOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS).build(),
    )

    @Volatile
    private var cachedEtag: String? = null

    @Volatile
    private var cachedState: AppState? = null

    fun getCachedEtag(): String? = cachedEtag

    fun getCachedState(): AppState? = cachedState

    suspend fun createChallenge(): String {
        val res = transport.requestJson(
            method = "POST",
            path = "/challenge",
            body = buildJsonObject { },
            requireAuth = false,
        )
        val obj = parseElement(res.body) as? JsonObject
        val nonce = (obj?.get("nonce") as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (nonce == null) throw IllegalStateException("POST /challenge did not return a string nonce.")
        return nonce
    }

    suspend fun login(provider: String, idToken: String): String {
        val res = transport.requestJson(
            method = "POST",
            path = "/login",
            body = buildJsonObject {
                put("provider", provider)
                put("token", idToken)
            },
            requireAuth = false,
        )
        val obj = parseElement(res.body) as? JsonObject
        val sessionToken = (obj?.get("token") as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (sessionToken == null) throw IllegalStateException("POST /login did not return a session token.")
        return sessionToken
    }

    suspend fun getMe(): UserProfile? {
        val res = transport.requestJson("GET", "/me")
        val element = parseElement(res.body)
            ?: throw IllegalStateException("Unexpected response shape from GET /me: expected UserProfile.")
        return unwrapUserProfile(element, "GET /me", allowNull = true)
    }

    suspend fun setProfile(
        name: String? = null,
        username: String? = null,
        birthday: String? = null,
        avatarJpeg: ByteArray? = null,
    ): UserProfile {
        var resolvedName = name
        var resolvedUsername = username
        var resolvedBirthday = birthday
        if (resolvedName == null || resolvedUsername == null || resolvedBirthday == null) {
            val current = getMe()
            if (current != null) {
                if (resolvedName == null) resolvedName = current.name
                if (resolvedUsername == null) resolvedUsername = current.username
                if (resolvedBirthday == null) resolvedBirthday = current.birthday
            }
        }
        val body = buildJsonObject {
            resolvedName?.let { put("name", it) }
            resolvedUsername?.let { put("username", it) }
            resolvedBirthday?.let { put("birthday", it) }
            avatarJpeg?.let { put("avatar", Base64.getEncoder().encodeToString(it)) }
        }
        val res = transport.requestJson("PUT", "/me", body = body)
        val element = parseElement(res.body)
            ?: throw IllegalStateException("Unexpected response shape from PUT /me: expected UserProfile.")
        return unwrapUserProfile(element, "PUT /me", allowNull = false)!!
    }

    suspend fun setBio(bio: String): List<UserMention> {
        val res = transport.requestJson("POST", "/me/bio", body = buildJsonObject { put("bio", bio) })
        val element = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /me/bio returned an invalid payload.")
        return try {
            decodeTolerant(SetBioResponse.serializer(), element).bioMentions
        } catch (e: Exception) {
            throw IllegalStateException("POST /me/bio returned an invalid payload.", e)
        }
    }

    suspend fun pollState(roomId: String? = null, ignoreCachedEtag: Boolean = false): PollStateResult {
        val headers = LinkedHashMap<String, String>()
        val effectiveEtag = if (ignoreCachedEtag) null else cachedEtag
        if (!effectiveEtag.isNullOrEmpty()) {
            headers["If-None-Match"] = effectiveEtag
        }
        if (!roomId.isNullOrEmpty()) {
            headers["X-Huddle-Room"] = roomId.lowercase()
        }
        val res = transport.requestJson("GET", "/state", headers = headers)
        if (res.status == 304) {
            return PollStateResult.NotModified
        }
        val state = parseState(res.body)
        cachedEtag = res.etag
        cachedState = state
        return PollStateResult.Updated(state)
    }

    private fun parseState(body: String?): AppState {
        val element = parseElement(body) as? JsonObject
            ?: throw IllegalStateException("GET /state returned an empty or non-object payload.")
        return try {
            decodeTolerant(AppState.serializer(), element)
        } catch (e: Exception) {
            throw IllegalStateException("GET /state returned an invalid payload.", e)
        }
    }

    /** Settings are sent whole, so each change starts from what the server has now. One at a time, or two quick changes undo each other. */
    private val settingsLock = Mutex()

    /** Leaves the cached state and etag alone: whoever polls must still get to see this update. */
    private suspend fun stateNow(): AppState = parseState(transport.requestJson("GET", "/state").body)

    private suspend fun <T : Any> postSetting(path: String, body: JsonObject, read: (ApiReply) -> T?): T {
        val res = transport.requestJson("POST", path, body = body)
        val reply = try {
            decodeTolerant(ApiReply.serializer(), parseElement(res.body) as JsonObject)
        } catch (e: Exception) {
            throw IllegalStateException("POST $path returned an invalid payload.", e)
        }
        return read(reply) ?: throw IllegalStateException("POST $path returned an invalid payload.")
    }

    /** Changes who sees each profile detail and who can message you. Fields left out stay as they are. */
    suspend fun setPrivacy(
        age: PrivacyAudience? = null,
        bio: PrivacyAudience? = null,
        friendCount: PrivacyAudience? = null,
        messages: PrivacyAudience? = null,
    ): ProfilePrivacy {
        require(listOfNotNull(age, bio, friendCount, messages).all { it in PRIVACY_AUDIENCES }) {
            "setPrivacy takes everyone, friends or nobody."
        }
        return settingsLock.withLock {
            val now = stateNow().profilePrivacy
            fun whole(change: PrivacyAudience?, current: PrivacyAudience?): PrivacyAudience =
                change ?: current?.takeIf { it in PRIVACY_AUDIENCES }
                    ?: throw IllegalStateException("GET /state returned missing or invalid privacy settings.")
            val body = buildJsonObject {
                put("age", whole(age, now?.age))
                put("bio", whole(bio, now?.bio))
                put("friendCount", whole(friendCount, now?.friendCount))
                put("messages", whole(messages, now?.messages))
            }
            postSetting("/me/privacy", body) { it.profilePrivacy }
        }
    }

    /** Changes whether others see you typing and reading. A field left out stays as it is. */
    suspend fun setChatActivity(typing: Boolean? = null, receipts: Boolean? = null): ChatActivity = settingsLock.withLock {
        val now = stateNow().chatActivity
        fun whole(change: Boolean?, current: Boolean?): Boolean =
            change ?: current ?: throw IllegalStateException("GET /state returned missing or invalid chat settings.")
        val body = buildJsonObject {
            put("typing", whole(typing, now?.typing))
            put("receipts", whole(receipts, now?.receipts))
        }
        postSetting("/me/chat", body) { it.chatActivity }
    }

    suspend fun setBlastsMuted(muted: Boolean): Boolean = settingsLock.withLock {
        postSetting("/me/blasts", buildJsonObject { put("muted", muted) }) { it.muted }
    }

    private suspend fun ensureState(forceRefresh: Boolean = false, roomId: String? = null): AppState {
        val result = pollState(roomId = roomId, ignoreCachedEtag = forceRefresh || cachedState == null)
        if (result is PollStateResult.Updated) return result.state
        cachedState?.let { return it }
        val fresh = pollState(roomId = roomId, ignoreCachedEtag = true)
        if (fresh is PollStateResult.Updated) return fresh.state
        throw IllegalStateException("GET /state returned 304 Not Modified without a cached snapshot.")
    }

    suspend fun listRooms(forceRefresh: Boolean = false): List<Room> =
        ensureState(forceRefresh = forceRefresh).rooms

    suspend fun createRoom(members: List<String>): String {
        val body = buildJsonObject {
            put("members", kotlinx.serialization.json.buildJsonArray { for (member in members) add(member) })
        }
        val res = transport.requestJson("POST", "/rooms", body = body)
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /rooms returned an invalid payload.")
        val id = (obj["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (id == null) throw IllegalStateException("POST /rooms did not return a room id.")
        return id
    }

    suspend fun sendMessage(
        roomId: String,
        text: String? = null,
        photoJpeg: ByteArray? = null,
        snapJpeg: ByteArray? = null,
        gifId: String? = null,
        replyTo: Long? = null,
        mentions: List<UserMention>? = null,
        clientId: String = UUID.randomUUID().toString(),
        noteReply: String? = null,
    ): Long? {
        val hasPhoto = photoJpeg != null && photoJpeg.isNotEmpty()
        val hasSnap = snapJpeg != null && snapJpeg.isNotEmpty()
        val hasGif = !gifId.isNullOrEmpty()
        val mediaCount = (if (hasPhoto) 1 else 0) + (if (hasSnap) 1 else 0) + (if (hasGif) 1 else 0)
        if (mediaCount > 1) {
            throw IllegalArgumentException("sendMessage accepts at most one of photoJpeg, snapJpeg, or gifId.")
        }
        if (text.isNullOrEmpty() && mediaCount == 0) {
            throw IllegalArgumentException("sendMessage requires at least one of text, photo, snap, or gifID.")
        }
        if (replyTo != null && replyTo <= 0L) {
            throw IllegalArgumentException("replyTo must be a positive integer message seq.")
        }
        // Combining a note reply with media hasn't been verified.
        val note = noteReply?.takeIf { photoJpeg == null && snapJpeg == null && gifId == null }
        if (note != null) {
            require(note.isNotBlank() && note != "." && note != "..") { "Choose a note and enter a reply." }
            require(!text.isNullOrBlank()) { "Enter a reply." }
        }
        val normalizedId = encodeUriComponent(roomId.lowercase())
        val body = buildJsonObject {
            put("clientID", clientId)
            put("autoRead", note == null)
            put("requestReceipts", true)
            // Required even when there are no words: without it Apollo answers "Check text.".
            put("text", text.orEmpty())
            if (hasPhoto) put("photo", Base64.getEncoder().encodeToString(photoJpeg))
            if (hasSnap) put("snap", Base64.getEncoder().encodeToString(snapJpeg))
            gifId?.let { put("gifID", it) }
            replyTo?.let { put("replyTo", it) }
            note?.let { put("noteReply", it.lowercase()) }
            mentions?.let {
                put("mentions", ApolloJson.encodeToJsonElement(ListSerializer(UserMention.serializer()), it))
            }
        }
        val res = transport.requestJson("POST", "/rooms/$normalizedId", body = body)
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /rooms/$normalizedId returned an invalid payload.")
        return parseNullableLong(obj["seq"])
    }

    /** The sound of a voice message: an M4A file. */
    suspend fun getVoiceMessage(seq: Long): ByteArray {
        val path = "/messages/$seq/voice"
        val res = transport.requestBinary(path)
        val type = res.contentType.substringBefore(';').trim().lowercase()
        if (res.data.isEmpty() || !(type.startsWith("audio/") || type == "video/mp4" || type == "application/octet-stream")) {
            throw IllegalStateException("GET $path did not return audio.")
        }
        return res.data
    }

    /** Sends an M4A recording of at most [MAX_VOICE_SECONDS]; the server works out how long it is. Returns the message's number. */
    suspend fun sendVoiceMessage(roomId: String, audio: ByteArray, clientId: String = UUID.randomUUID().toString()): Long? {
        require(audio.size >= 16 && String(audio, 4, 4, Charsets.ISO_8859_1) == "ftyp") { "That recording can't be sent." }
        require(audio.size <= MAX_VOICE_BYTES) { "That recording is too large to send." }
        val path = roomPath(roomId)
        val body = buildJsonObject {
            put("autoRead", false)
            put("voice", Base64.getEncoder().encodeToString(audio))
            put("text", "")
            put("clientID", clientId)
            put("requestReceipts", true)
        }
        val obj = parseElement(transport.requestJson("POST", path, body = body).body) as? JsonObject
            ?: throw IllegalStateException("POST $path returned an invalid payload.")
        return parseNullableLong(obj["seq"])
    }

    /**
     * Sends a finished H.264 MP4 of at most [MAX_CHAT_VIDEO_SECONDS] with a JPEG still of it. Returns the message's number.
     */
    suspend fun sendVideoMessage(
        roomId: String,
        video: ByteArray,
        preview: ByteArray,
        text: String? = null,
        clientId: String = UUID.randomUUID().toString(),
    ): Long? = withContext(Dispatchers.Default) {
        requireVideo(video, MAX_CHAT_VIDEO_BYTES)
        requireJpeg(preview)
        val path = roomPath(roomId, "video")
        val body = buildJsonObject {
            put("video", Base64.getEncoder().encodeToString(video))
            put("photo", Base64.getEncoder().encodeToString(preview))
            put("text", text.orEmpty())
            put("clientID", clientId)
            put("autoRead", false)
            put("requestReceipts", true)
        }
        val obj = parseElement(transport.requestJson("POST", path, body = body, videoUpload = true).body) as? JsonObject
            ?: throw IllegalStateException("POST $path returned an invalid payload.")
        parseNullableLong(obj["seq"])
    }

    private fun requireVideo(video: ByteArray, limit: Int) {
        require(video.size >= 16 && String(video, 4, 4, Charsets.ISO_8859_1) == "ftyp") { "That video can't be sent." }
        require(video.size <= limit) { "That video is too large to send." }
    }

    private fun requireJpeg(picture: ByteArray) =
        require(picture.size > 3 && picture[0] == 0xFF.toByte() && picture[1] == 0xD8.toByte()) { "That video has no usable preview." }

    suspend fun getRoomHistory(roomId: String, before: Long? = null): RoomHistoryResponse {
        val normalizedId = encodeUriComponent(roomId.lowercase())
        val body = buildJsonObject {
            before?.let { put("before", it) }
        }
        val res = transport.requestJson("POST", "/rooms/$normalizedId/history", body = body)
        val element = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /rooms/$normalizedId/history returned an invalid payload.")
        return try {
            decodeTolerant(RoomHistoryResponse.serializer(), element)
        } catch (e: Exception) {
            throw IllegalStateException("POST /rooms/$normalizedId/history returned an invalid payload.", e)
        }
    }

    suspend fun reactMessage(seq: Long, reaction: String): List<MessageReaction> {
        val id = encodeUriComponent(seq.toString())
        val res = transport.requestJson("POST", "/messages/$id/reaction", body = buildJsonObject {
            put("reaction", reaction)
        })
        val element = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /messages/$id/reaction returned an invalid payload.")
        return try {
            decodeTolerant(ApiReply.serializer(), element).reactions
        } catch (e: Exception) {
            throw IllegalStateException("POST /messages/$id/reaction returned an invalid payload.", e)
        }
    }

    suspend fun unsendMessage(seq: Long) {
        val id = encodeUriComponent(seq.toString())
        val res = transport.requestJson("POST", "/messages/$id/unsend", body = buildJsonObject { })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /messages/$id/unsend returned an invalid payload.")
    }

    suspend fun listNotes(forceRefresh: Boolean = false): List<Note> =
        ensureState(forceRefresh = forceRefresh).notes

    suspend fun setNote(text: String): Note {
        if (text.isBlank() || text.length > 60) {
            throw IllegalArgumentException("setNote requires a non-empty note of up to 60 characters.")
        }
        val res = try {
            transport.requestJson("POST", "/me/note", body = buildJsonObject { put("text", text) })
        } catch (e: ApolloApiException) {
            if (e.apiMessage?.contains(CONFLICT_MARKER) == true) {
                throw ApolloApiException(e.status, e.path, CONFLICT_MESSAGE, e.body)
            }
            throw e
        }
        val element = parseElement(res.body)
        if (element is JsonObject) {
            val error = element["error"]
            if (error is JsonPrimitive && error.isString && error.content.contains(CONFLICT_MARKER)) {
                throw ApolloApiException(
                    status = res.status,
                    path = "/me/note",
                    apiMessage = CONFLICT_MESSAGE,
                    body = res.body?.takeIf { it.isNotEmpty() },
                )
            }
            val note = element["note"]
            if (note is JsonObject && (note["id"] as? JsonPrimitive)?.isString == true) {
                return try {
                    decodeTolerant(Note.serializer(), note)
                } catch (e: Exception) {
                    throw IllegalStateException("POST /me/note returned an invalid payload.", e)
                }
            }
        }
        throw IllegalStateException("POST /me/note returned an invalid payload.")
    }

    suspend fun deleteNote(noteId: String) {
        if (noteId.isBlank()) {
            throw IllegalArgumentException("deleteNote requires a non-empty noteId.")
        }
        val res = transport.requestJson("POST", "/me/note", body = buildJsonObject { put("remove", noteId) })
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /me/note (delete) returned an invalid payload.")
        val ok = obj["ok"]
        if (ok !is JsonPrimitive || ok is JsonNull || ok.isString || ok.content != "true") {
            throw IllegalStateException("POST /me/note (delete) returned an invalid payload.")
        }
    }

    suspend fun voteNote(noteId: String, vote: Int): VoteNoteResponse {
        if (noteId.isBlank() || noteId == "." || noteId == "..") {
            throw IllegalArgumentException("voteNote requires a valid non-empty noteId.")
        }
        if (vote != 1 && vote != -1 && vote != 0) {
            throw IllegalArgumentException("voteNote requires vote to be 1 (upvote), -1 (downvote), or 0 (clear vote).")
        }
        val path = "/notes/${encodeUriComponent(noteId)}/vote"
        val res = transport.requestJson("POST", path, body = buildJsonObject { put("vote", vote) })
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST $path returned an invalid payload.")
        if (!isJsonNumber(obj["score"]) || !isJsonNumber(obj["vote"])) {
            throw IllegalStateException("POST $path returned an invalid payload.")
        }
        return try {
            decodeTolerant(VoteNoteResponse.serializer(), obj)
        } catch (e: Exception) {
            throw IllegalStateException("POST $path returned an invalid payload.", e)
        }
    }

    suspend fun listStories(forceRefresh: Boolean = false): List<Story> =
        ensureState(forceRefresh = forceRefresh).stories

    suspend fun createStory(options: CreateStoryOptions): CreateStoryResponse {
        if (options.photo.isNullOrEmpty() && options.text.isNullOrEmpty() && options.poll == null) {
            throw IllegalArgumentException("createStory requires at least one of photo (base64 JPEG), text, or poll.")
        }
        if (options.songLink != null && options.musicId != null) {
            throw IllegalArgumentException("createStory cannot specify both songLink and musicId.")
        }
        require(options.video == null || !options.photo.isNullOrEmpty()) { "A video story needs a still picture of it." }
        val body = buildJsonObject {
            put("public", options.isPublic ?: false)
            put("clientID", options.clientID ?: UUID.randomUUID().toString())
            options.photo?.let { put("photo", it) }
            options.video?.let { put("video", it) }
            // Required even when there are no words: without it Apollo answers "Check text.".
            put("text", options.text.orEmpty())
            options.overlayText?.let { put("overlayText", it) }
            options.notifyTags?.let {
                put("notifyTags", kotlinx.serialization.json.buildJsonArray { for (tag in it) add(tag) })
            }
            options.poll?.let { poll ->
                val question = poll.question.trim()
                val pollOptions = poll.options.map { it.trim() }.filter { it.isNotEmpty() }
                if (question.isEmpty()) {
                    throw IllegalArgumentException("createStory poll requires a non-empty question.")
                }
                if (pollOptions.size < 2 || pollOptions.size > 4) {
                    throw IllegalArgumentException("createStory poll requires between 2 and 4 non-empty options.")
                }
                put("poll", buildJsonObject {
                    put("question", question)
                    put("options", kotlinx.serialization.json.buildJsonArray { for (option in pollOptions) add(option) })
                    put("x", poll.x ?: 0.5)
                    put("y", poll.y ?: 0.5)
                    put("scale", poll.scale ?: 1.0)
                    put("rotation", poll.rotation ?: 0.0)
                    put("aspect", poll.aspect ?: 0.75)
                })
            }
            options.songLink?.let { put("songLink", parseAppleMusicSongLink(it).songLink) }
            options.musicId?.let { put("musicId", it) }
            options.musicVolume?.let { put("musicVolume", it) }
            options.originalVolume?.let { put("originalVolume", it) }
        }
        return postStory("/stories", body, videoUpload = options.video != null)
    }

    /**
     * Adds someone else's story to mine. It ends when the original does.
     * Send the same [clientID] again when trying again, so that it is posted only once.
     */
    suspend fun reshareStory(
        originalId: String,
        isPublic: Boolean,
        text: String = "",
        clientID: String = UUID.randomUUID().toString(),
    ): CreateStoryResponse {
        requireValidStoryId(originalId, "reshareStory")
        return postStory(
            "/story-reshares",
            buildJsonObject {
                put("original", originalId.lowercase())
                // Required even when there are no words, as for any story.
                put("text", text)
                put("public", isPublic)
                put("clientID", clientID.lowercase())
            },
        )
    }

    private suspend fun postStory(path: String, body: JsonObject, videoUpload: Boolean = false): CreateStoryResponse {
        val res = transport.requestJson("POST", path, body = body, videoUpload = videoUpload)
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST $path did not return a story id.")
        val id = (obj["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (id == null) throw IllegalStateException("POST $path did not return a story id.")
        return try {
            decodeTolerant(CreateStoryResponse.serializer(), obj)
        } catch (e: Exception) {
            throw IllegalStateException("POST $path did not return a story id.", e)
        }
    }

    suspend fun getPollResults(storyId: String): StoryPollReadResult {
        requireValidStoryId(storyId, "getPollResults")
        val path = "/stories/${encodeUriComponent(storyId)}/poll"
        val res = transport.requestJson("GET", path)
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("GET $path returned an invalid payload.")
        if (!isJsonBoolean(obj["closed"])) {
            throw IllegalStateException("GET $path returned an invalid payload.")
        }
        if (obj.containsKey("choice")) {
            val choice = obj["choice"]
            if (choice !is JsonNull && !isJsonNumber(choice)) {
                throw IllegalStateException("GET $path returned an invalid payload.")
            }
        }
        if (obj.containsKey("counts")) {
            val counts = obj["counts"]
            if (counts !is JsonArray || !counts.all { isJsonNumber(it) }) {
                throw IllegalStateException("GET $path returned an invalid payload.")
            }
        }
        return try {
            decodeTolerant(StoryPollReadResult.serializer(), obj)
        } catch (e: Exception) {
            throw IllegalStateException("GET $path returned an invalid payload.", e)
        }
    }

    suspend fun votePoll(storyId: String, choice: Int): StoryPollResult {
        requireValidStoryId(storyId, "votePoll")
        if (choice < 0) {
            throw IllegalArgumentException("votePoll requires choice to be a non-negative integer option index.")
        }
        val path = "/stories/${encodeUriComponent(storyId)}/poll"
        val res = transport.requestJson("POST", path, body = buildJsonObject { put("choice", choice) })
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST $path returned an invalid payload.")
        if (!isJsonBoolean(obj["closed"])) {
            throw IllegalStateException("POST $path returned an invalid payload.")
        }
        if (!obj.containsKey("choice")) {
            throw IllegalStateException("POST $path returned an invalid payload.")
        }
        val resultChoice = obj["choice"]
        if (resultChoice !is JsonNull && !isJsonNumber(resultChoice)) {
            throw IllegalStateException("POST $path returned an invalid payload.")
        }
        val counts = obj["counts"]
        if (counts !is JsonArray || !counts.all { isJsonNumber(it) }) {
            throw IllegalStateException("POST $path returned an invalid payload.")
        }
        return try {
            decodeTolerant(StoryPollResult.serializer(), obj)
        } catch (e: Exception) {
            throw IllegalStateException("POST $path returned an invalid payload.", e)
        }
    }

    suspend fun deleteStory(storyId: String) {
        requireValidStoryId(storyId, "deleteStory")
        val normalizedId = encodeUriComponent(storyId)
        val res = transport.requestJson("POST", "/stories/$normalizedId", body = buildJsonObject {
            put("action", "delete")
        })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /stories/$normalizedId (delete) returned an invalid payload.")
    }

    suspend fun setStoryAudience(storyId: String, public: Boolean) {
        requireValidStoryId(storyId, "setStoryAudience")
        val normalizedId = encodeUriComponent(storyId)
        val res = transport.requestJson("POST", "/stories/$normalizedId", body = buildJsonObject {
            put("action", "audience")
            put("public", public)
        })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /stories/$normalizedId returned an invalid payload.")
    }

    suspend fun setStoryPinned(storyId: String, pinned: Boolean) {
        requireValidStoryId(storyId, "setStoryPinned")
        val normalizedId = encodeUriComponent(storyId)
        val res = transport.requestJson("POST", "/stories/$normalizedId", body = buildJsonObject {
            put("action", "pin")
            put("pinned", pinned)
        })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /stories/$normalizedId returned an invalid payload.")
    }

    suspend fun getStoryMedia(
        storyId: String,
        options: GetStoryMediaOptions = GetStoryMediaOptions(),
    ): StoryMedia {
        requireValidStoryId(storyId, "getStoryMedia")
        var path = "/stories/${encodeUriComponent(storyId)}"
        if (!options.thumbnailOnly) {
            val state = ensureState()
            val story = state.stories.firstOrNull { it.id.equals(storyId, ignoreCase = true) }
            if (story?.video == true) path += "/video"
        }
        val res = transport.requestBinary(path)
        return toStoryMedia(res.data, res.contentType)
    }

    suspend fun getStoryViewers(storyId: String): List<StoryViewer> {
        val normalizedId = encodeUriComponent(storyId)
        val res = transport.requestJson("GET", "/stories/$normalizedId/viewers")
        val element = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("GET /stories/$normalizedId/viewers returned an invalid payload.")
        return try {
            decodeTolerant(StoryViewersResponse.serializer(), element).viewers
        } catch (e: Exception) {
            throw IllegalStateException("GET /stories/$normalizedId/viewers returned an invalid payload.", e)
        }
    }

    /** Who can get this story, and who already has it. */
    suspend fun getStoryRecipients(storyId: String, mode: StorySend): StoryRecipients {
        requireValidStoryId(storyId, "getStoryRecipients")
        val path = "/stories/${encodeUriComponent(storyId.lowercase())}/recipients"
        return postForRecipients(path, buildJsonObject { put("mode", mode.wire) })
    }

    /** Sends the story to each person as a chat message. An invitation also asks them to show it on their profile. */
    suspend fun sendStory(storyId: String, mode: StorySend, people: List<String>): StoryRecipients {
        requireValidStoryId(storyId, "sendStory")
        val ids = people.map { it.lowercase() }.distinct()
        require(ids.isNotEmpty()) { "Choose at least one person." }
        require(mode != StorySend.Invite || ids.size <= MAX_COLLABORATORS) { "You can invite up to $MAX_COLLABORATORS people." }
        val path = "/stories/${encodeUriComponent(storyId.lowercase())}/share"
        return postForRecipients(path, buildJsonObject {
            put("mode", mode.wire)
            put("recipients", kotlinx.serialization.json.buildJsonArray { for (id in ids) add(id) })
        })
    }

    private suspend fun postForRecipients(path: String, body: JsonObject): StoryRecipients {
        val res = transport.requestJson("POST", path, body = body)
        return try {
            val reply = parseElement(res.body) as JsonObject
            require("recipients" in reply && "sent" in reply)
            decodeTolerant(StoryRecipients.serializer(), reply)
        } catch (e: Exception) {
            throw IllegalStateException("POST $path returned an invalid payload.", e)
        }
    }

    /** Takes back an invitation to collaborate. The message about it stays in the chat. */
    suspend fun revokeStoryInvite(storyId: String, person: String) =
        respondToStory(storyId, buildJsonObject {
            put("action", "revoke")
            put("person", person.lowercase())
        })

    /** Answers an invitation: [show] the story on my profile, or take it off again. */
    suspend fun showStoryOnProfile(storyId: String, show: Boolean) =
        respondToStory(storyId, buildJsonObject { put("action", if (show) "join" else "hide") })

    private suspend fun respondToStory(storyId: String, body: JsonObject) {
        requireValidStoryId(storyId, "respondToStory")
        postAndCheck("/stories/${encodeUriComponent(storyId.lowercase())}/response", body)
    }

    /** For calls where success is all that matters; what the server says besides that is only noted. */
    private suspend fun postAndCheck(path: String, body: JsonObject): ApiReply? {
        val res = transport.requestJson("POST", path, body = body)
        val reply = runCatching { parseElement(res.body) }.getOrNull() as? JsonObject ?: return null
        return runCatching { decodeTolerant(ApiReply.serializer(), reply) }.getOrNull()
    }

    private fun roomPath(roomId: String, action: String? = null): String {
        require(roomId.isNotBlank() && roomId != "." && roomId != "..") { "A chat needs a valid id." }
        return "/rooms/${encodeUriComponent(roomId.lowercase())}" + if (action != null) "/$action" else ""
    }

    private fun inviteCode(linkOrCode: String): JsonObject {
        val code = requireNotNull(groupInviteCode(linkOrCode)) { GROUP_LINK_HELP }
        return buildJsonObject { put("code", code) }
    }

    suspend fun previewGroup(linkOrCode: String): GroupPreview {
        val res = transport.requestJson("POST", "/groups/preview", body = inviteCode(linkOrCode))
        return try {
            decodeTolerant(GroupPreview.serializer(), parseElement(res.body) as JsonObject)
        } catch (e: Exception) {
            throw IllegalStateException("POST /groups/preview returned an invalid payload.", e)
        }
    }

    /** Returns the group's room id, or null when the server doesn't name it. */
    suspend fun joinGroup(linkOrCode: String): String? =
        postAndCheck("/groups/join", inviteCode(linkOrCode))?.let { it.id ?: it.roomID }

    /** Only open groups have a link. */
    suspend fun getGroupInvite(roomId: String): GroupInvite {
        val path = roomPath(roomId, "invite")
        val res = transport.requestJson("GET", path)
        return try {
            val invite = decodeTolerant(GroupInvite.serializer(), parseElement(res.body) as JsonObject)
            invite.also { require(it.code != null || it.link != null) }
        } catch (e: Exception) {
            throw IllegalStateException("GET $path returned an invalid payload.", e)
        }
    }

    /** Only the creator can do this. [revision] is the group's current one, so nobody overwrites a change they haven't seen. */
    suspend fun setGroupAccess(roomId: String, access: GroupAccess, revision: Long) {
        postAndCheck(roomPath(roomId, "access"), buildJsonObject {
            put("mode", access.wire)
            put("revision", revision)
        })
    }

    /** Only the creator can do this. An empty name shows the members' names; a field left out stays as it is. */
    suspend fun setGroupDetails(
        roomId: String,
        revision: Long,
        name: String? = null,
        photoJpeg: ByteArray? = null,
        removePhoto: Boolean = false,
    ) {
        require(name == null || name.length <= GROUP_NAME_MAX) { "Use $GROUP_NAME_MAX characters or fewer." }
        require(photoJpeg == null || !removePhoto) { "Choose a new photo or remove it, not both." }
        postAndCheck(roomPath(roomId, "details"), buildJsonObject {
            put("revision", revision)
            name?.let { put("name", it) }
            photoJpeg?.let { put("photo", Base64.getEncoder().encodeToString(it)) }
            if (removePhoto) put("removePhoto", true)
        })
    }

    /** Works in open groups only, one friend at a time. */
    suspend fun addToGroup(roomId: String, friendId: String) {
        require(friendId.isNotBlank()) { "Choose a friend." }
        postAndCheck(roomPath(roomId, "add"), buildJsonObject { put("friend", friendId.lowercase()) })
    }

    suspend fun leaveGroup(roomId: String) {
        postAndCheck(roomPath(roomId, "leave"), buildJsonObject { })
    }

    fun groupPhotoUrl(roomId: String, picture: String): String =
        "${baseUrl.removeSuffix("/")}${roomPath(roomId, "photo")}?v=${encodeUriComponent(picture)}"

    suspend fun setChatPinned(roomId: String, pinned: Boolean) {
        postAndCheck(roomPath(roomId, "pin"), buildJsonObject { put("pinned", pinned) })
    }

    /** [until] is [MUTED_FOREVER], 0 to turn notifications back on, or the Unix time in seconds when the mute ends. */
    suspend fun setChatMuted(roomId: String, until: Long) {
        require(until >= MUTED_FOREVER) { "Choose how long to mute this chat." }
        postAndCheck(roomPath(roomId, "notifications"), buildJsonObject { put("until", until) })
    }

    /** [through] is a message still in the chat. Returns the mark, which the chat then carries as [Room.reminder]. */
    suspend fun markChatUnread(roomId: String, through: Long): String {
        val marker = UUID.randomUUID().toString().uppercase()
        postAndCheck(roomPath(roomId, "unread"), buildJsonObject {
            put("through", through)
            put("marker", marker)
        })
        return marker
    }

    /** Without the chat's [reminder], a mark I set myself stays. Not a read receipt. */
    suspend fun markChatRead(roomId: String, through: Long, reminder: String? = null) {
        postAndCheck(roomPath(roomId), buildJsonObject {
            put("action", "read")
            put("through", through)
            reminder?.takeIf { it.isNotEmpty() }?.let { put("reminder", it) }
        })
    }

    /** Clears messages up to [through] for me only. There is no way back. */
    suspend fun clearChat(roomId: String, through: Long) {
        postAndCheck(roomPath(roomId), buildJsonObject {
            put("action", "clear")
            put("through", through)
        })
    }

    /** Blocking also ends the friendship and hides shared chats and stories. */
    suspend fun setBlocked(userId: String, blocked: Boolean) {
        require(userId.isNotBlank()) { "Choose a person." }
        postAndCheck("/blocks", buildJsonObject {
            put("user", userId.lowercase())
            put("blocked", blocked)
        })
    }

    /** The reply arrives in the chat with a card of kind "reply". */
    suspend fun replyToStory(roomId: String, storyId: String, text: String, clientId: String = UUID.randomUUID().toString()): Long? {
        requireValidStoryId(storyId, "replyToStory")
        require(text.isNotBlank()) { "Enter a reply." }
        return postAndCheck(roomPath(roomId, "story"), buildJsonObject {
            put("text", text)
            put("clientID", clientId)
            put("storyReply", storyId.lowercase())
            put("requestReceipts", true)
            put("autoRead", false)
        })?.seq
    }

    /** Sends a text reply to a note in the chat with its owner. */
    suspend fun replyToNote(roomId: String, noteId: String, text: String, clientId: String = UUID.randomUUID().toString()): Long? {
        roomPath(roomId)
        return sendMessage(roomId = roomId, text = text, clientId = clientId, noteReply = noteId)
    }

    /** [revision] is the message's [Message.editCount]. Returns the new one. Reuse [clientId] to try the same edit again. */
    suspend fun editMessage(seq: Long, text: String, revision: Long, clientId: String = UUID.randomUUID().toString()): Long {
        require(text.isNotBlank()) { "A message can't be empty." }
        return postAndCheck("/messages/$seq/edit", buildJsonObject {
            put("clientID", clientId)
            put("revision", revision)
            put("text", text)
        })?.revision ?: (revision + 1)
    }

    /** Starting and stopping share a [nonce]. [after] is the newest message seen. */
    suspend fun setTyping(roomId: String, active: Boolean, nonce: String, after: Long? = null) {
        postAndCheck(roomPath(roomId, "typing"), buildJsonObject {
            put("active", active)
            put("nonce", nonce)
            if (active && after != null) put("after", after)
        })
    }

    /** A story by itself. [message] is the chat message whose card points at it. */
    suspend fun getStoryDetail(storyId: String, message: Long? = null): Story {
        requireValidStoryId(storyId, "getStoryDetail")
        val path = "/stories/${encodeUriComponent(storyId.lowercase())}/detail"
        val res = transport.requestJson("POST", path, body = buildJsonObject { message?.let { put("message", it) } })
        return try {
            decodeTolerant(StorySerializer, (parseElement(res.body) as JsonObject).getValue("story"))
        } catch (e: Exception) {
            throw IllegalStateException("POST $path returned an invalid payload.", e)
        }
    }

    /** Tells the author I saw it. Returns the new number of views. */
    suspend fun markStoryViewed(storyId: String): Int? {
        requireValidStoryId(storyId, "markStoryViewed")
        return postAndCheck("/stories/${encodeUriComponent(storyId.lowercase())}/view", buildJsonObject { })?.viewCount
    }

    suspend fun listEvents(forceRefresh: Boolean = false): List<MeetupEvent> =
        ensureState(forceRefresh = forceRefresh).events

    suspend fun getProfile(userId: String): ProfileDetailResponse {
        val normalizedId = encodeUriComponent(userId)
        val res = transport.requestJson("GET", "/profiles/$normalizedId")
        val element = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("GET /profiles/$normalizedId returned an invalid payload.")
        return try {
            decodeTolerant(ProfileDetailResponse.serializer(), element)
        } catch (e: Exception) {
            throw IllegalStateException("GET /profiles/$normalizedId returned an invalid payload.", e)
        }
    }

    suspend fun findUser(username: String): UserProfile {
        val res = transport.requestJson("POST", "/find", body = buildJsonObject { put("username", username) })
        val element = parseElement(res.body)
            ?: throw IllegalStateException("Unexpected response shape from POST /find: expected UserProfile.")
        return unwrapUserProfile(element, "POST /find", allowNull = false)!!
    }

    suspend fun discoverUsers(query: String? = null, cursor: String? = null): DiscoverResponse {
        val body = buildJsonObject {
            query?.let { put("query", it) }
            cursor?.let { put("cursor", it) }
        }
        val res = transport.requestJson("POST", "/discover", body = body)
        val element = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /discover returned an invalid payload.")
        return try {
            decodeTolerant(DiscoverResponse.serializer(), element)
        } catch (e: Exception) {
            throw IllegalStateException("POST /discover returned an invalid payload.", e)
        }
    }

    private suspend fun sendLinkAction(userId: String, action: String) {
        val res = transport.requestJson("POST", "/links", body = buildJsonObject {
            put("user", userId)
            put("action", action)
        })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /links ($action) returned an invalid payload.")
    }

    suspend fun addFriend(userId: String) = sendLinkAction(userId, "request")

    suspend fun acceptFriend(userId: String) = sendLinkAction(userId, "accept")

    suspend fun declineFriend(userId: String) = sendLinkAction(userId, "remove")

    suspend fun cancelFriend(userId: String) = sendLinkAction(userId, "remove")

    suspend fun listNotifications(
        newFirst: Boolean? = null,
        before: String? = null,
        skip: JsonElement? = null,
    ): NotificationsHistoryResponse {
        val body = buildJsonObject {
            newFirst?.let { put("newFirst", it) }
            // The cursor is string-or-number on the wire; echo numeric cursors back as numbers.
            before?.let { value ->
                val number = value.toLongOrNull()
                if (number != null) put("before", number) else put("before", value)
            }
            skip?.let { put("skip", it) }
        }
        val res = transport.requestJson("POST", "/notifications/history", body = body)
        val element = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /notifications/history returned an invalid payload.")
        return try {
            decodeTolerant(NotificationsHistoryResponse.serializer(), element)
        } catch (e: Exception) {
            throw IllegalStateException("POST /notifications/history returned an invalid payload.", e)
        }
    }

    suspend fun createEvent(o: CreateEventOptions): String {
        val title = o.title.trim()
        val location = o.location.trim()
        if (title.isEmpty()) throw IllegalArgumentException("createEvent requires a non-empty title.")
        if (location.isEmpty()) throw IllegalArgumentException("createEvent requires a non-empty location.")
        val body = buildJsonObject {
            put("title", title)
            put("location", location)
            put("date", toEpochSeconds(o.date))
            put("visibility", o.visibility ?: "friends")
            o.latitude?.let { put("latitude", it) }
            o.longitude?.let { put("longitude", it) }
            o.photo?.let { put("photo", it) }
            o.invitees?.let {
                put("invitees", kotlinx.serialization.json.buildJsonArray { for (invitee in it) add(invitee) })
            }
            o.clientID?.let { put("clientID", it) }
        }
        val res = transport.requestJson("POST", "/events", body = body)
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /events (create) returned an invalid payload.")
        val id = (obj["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw IllegalStateException("POST /events (create) returned an invalid payload.")
        return id
    }

    suspend fun rsvpEvent(eventId: String, going: Boolean, revision: Long? = null, invitees: List<String>? = null) {
        if (eventId.isBlank()) throw IllegalArgumentException("rsvpEvent requires a non-empty eventId.")
        val body = buildJsonObject {
            put("event", eventId)
            put("going", going)
            revision?.let { put("revision", it) }
            invitees?.let { ids -> put("invitees", kotlinx.serialization.json.buildJsonArray { for (id in ids) add(id) }) }
        }
        val res = transport.requestJson("POST", "/events", body = body)
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /events (rsvp) returned an invalid payload.")
    }

    suspend fun cancelEvent(eventId: String, revision: Long? = null) {
        if (eventId.isBlank()) throw IllegalArgumentException("cancelEvent requires a non-empty eventId.")
        val body = buildJsonObject {
            put("event", eventId)
            put("action", "cancel")
            revision?.let { put("revision", it) }
        }
        val res = transport.requestJson("POST", "/events", body = body)
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /events (cancel) returned an invalid payload.")
    }

    suspend fun editEvent(o: EditEventOptions) {
        val eventId = o.eventId.trim()
        if (eventId.isEmpty()) throw IllegalArgumentException("editEvent requires a non-empty eventId.")
        if (o.revision < 0L) throw IllegalArgumentException("editEvent requires a non-negative revision.")
        val title = o.title.trim()
        val location = o.location.trim()
        if (title.isEmpty()) throw IllegalArgumentException("editEvent requires a non-empty title.")
        if (location.isEmpty()) throw IllegalArgumentException("editEvent requires a non-empty location.")
        val visibility = o.visibility.trim().lowercase()
        if (visibility != "public" && visibility != "private") {
            throw IllegalArgumentException("editEvent visibility must be \"public\" or \"private\".")
        }
        val body = buildJsonObject {
            put("action", "edit")
            put("event", eventId.lowercase())
            put("revision", o.revision)
            put("title", title)
            put("location", location)
            put("date", toEpochSeconds(o.date))
            put("visibility", visibility)
            o.latitude?.let { put("latitude", it) }
            o.longitude?.let { put("longitude", it) }
            o.photo?.let { put("photo", it) }
            o.removePhoto?.let { put("removePhoto", it) }
            o.invitees?.let {
                put("invitees", kotlinx.serialization.json.buildJsonArray { for (invitee in it) add(invitee) })
            }
            o.clientID?.let { put("clientID", it) }
        }
        val res = transport.requestJson("POST", "/events", body = body)
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /events (edit) returned an invalid payload.")
    }

    // ---- Notifications ----

    suspend fun setNotificationRead(id: Long, read: Boolean) {
        if (id <= 0L) throw IllegalArgumentException("Notification id must be a positive integer.")
        val res = transport.requestJson(
            "POST",
            "/notifications/status",
            body = buildJsonObject {
                put("id", id)
                put("read", read)
            },
        )
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /notifications/status returned an invalid payload.")
    }

    suspend fun markNotificationOpened(id: Long) {
        if (id <= 0L) throw IllegalArgumentException("Notification id must be a positive integer.")
        val res = transport.requestJson(
            "POST",
            "/notifications/opened",
            body = buildJsonObject { put("id", id) },
        )
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /notifications/opened returned an invalid payload.")
    }

    suspend fun clearNotifications(through: Long) {
        if (through <= 0L) throw IllegalArgumentException("through must be a positive integer.")
        val res = transport.requestJson(
            "POST",
            "/notifications/clear",
            body = buildJsonObject { put("through", through) },
        )
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /notifications/clear returned an invalid payload.")
    }

    // ---- Story voting ----

    suspend fun voteStory(storyId: String, vote: Int) {
        requireValidStoryId(storyId, "voteStory")
        if (vote != -1 && vote != 0 && vote != 1) {
            throw IllegalArgumentException("vote must be -1, 0, or 1.")
        }
        val normalizedId = encodeUriComponent(storyId.lowercase())
        val res = transport.requestJson(
            "POST",
            "/stories/$normalizedId",
            body = buildJsonObject { put("vote", vote) },
        )
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /stories/$normalizedId (vote) returned an invalid payload.")
    }

    // ---- Reports ----

    private fun requireReason(reason: String): String {
        val trimmed = reason.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("reason must be a non-empty string.")
        return trimmed
    }

    private fun requireValidEntityId(id: String, label: String): String {
        val trimmed = id.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") {
            throw IllegalArgumentException("$label must be a valid non-empty ID.")
        }
        return encodeUriComponent(trimmed.lowercase())
    }

    suspend fun reportMessage(seq: Long, reason: String) {
        if (seq <= 0L) throw IllegalArgumentException("messageSeq must be a positive integer.")
        val path = "/messages/$seq/report"
        val res = transport.requestJson("POST", path, body = buildJsonObject { put("reason", requireReason(reason)) })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST $path returned an invalid payload.")
    }

    /** POST /stories/{storyId} with { reason } — note: no /report suffix and no action key. */
    suspend fun reportStory(storyId: String, reason: String) {
        val normalizedId = requireValidEntityId(storyId, "storyId")
        val path = "/stories/$normalizedId"
        val res = transport.requestJson("POST", path, body = buildJsonObject { put("reason", requireReason(reason)) })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST $path (report) returned an invalid payload.")
    }

    suspend fun reportProfile(userId: String, reason: String) {
        val normalizedId = requireValidEntityId(userId, "userId")
        val path = "/profiles/$normalizedId/report"
        val res = transport.requestJson("POST", path, body = buildJsonObject { put("reason", requireReason(reason)) })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST $path returned an invalid payload.")
    }

    suspend fun reportEvent(eventId: String, reason: String) {
        val normalizedId = requireValidEntityId(eventId, "eventId")
        val path = "/events/$normalizedId/report"
        val res = transport.requestJson("POST", path, body = buildJsonObject { put("reason", requireReason(reason)) })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST $path returned an invalid payload.")
    }

    // ---- Chat photos, view-once photos, receipts ----

    suspend fun getMessagePhoto(seq: Long): MessagePhoto {
        if (seq <= 0L) throw IllegalArgumentException("messageSeq must be a positive integer.")
        val path = "/messages/$seq/photo"
        val res = transport.requestBinary(path)
        if (res.data.isEmpty()) throw IllegalStateException("GET $path returned an empty image.")
        val contentType = res.contentType.substringBefore(';').trim().lowercase().ifEmpty { "image/jpeg" }
        if (!contentType.startsWith("image/") && contentType != "application/octet-stream") {
            throw IllegalStateException("GET $path did not return an image (content type: $contentType).")
        }
        return MessagePhoto(res.data, contentType)
    }

    private fun photoInJson(data: ByteArray): ByteArray? = runCatching {
        val fields = (parseElement(data.toString(Charsets.UTF_8)) as? JsonObject)?.values.orEmpty()
        val longest = fields.filterIsInstance<JsonPrimitive>().filter { it.isString }.maxByOrNull { it.content.length }
        longest?.let { Base64.getMimeDecoder().decode(it.content.substringAfter("base64,")) }
    }.getOrNull()?.takeIf { it.size > 100 }

    /** POST /messages/{seq}/open — one-time download of a view-once photo with Cache-Control: no-store. */
    suspend fun openViewOncePhoto(seq: Long): MessagePhoto {
        if (seq <= 0L) throw IllegalArgumentException("messageSeq must be a positive integer.")
        val path = "/messages/$seq/open"
        val res = transport.requestBinaryPost(path, headers = mapOf("Cache-Control" to "no-store"))
        if (res.data.isEmpty()) throw IllegalStateException("POST $path returned an empty image.")
        val contentType = res.contentType.substringBefore(';').trim().lowercase().ifEmpty { "image/jpeg" }
        if (res.data[0] == '{'.code.toByte()) {
            // Not known to happen, but the photo is given out once, so one that comes as base64 must not be lost.
            photoInJson(res.data)?.let { return MessagePhoto(it, "image/jpeg") }
        }
        if (!contentType.startsWith("image/") && contentType != "application/octet-stream") {
            throw IllegalStateException("POST $path did not return an image (content type: $contentType).")
        }
        return MessagePhoto(res.data, contentType)
    }

    suspend fun sendDeliveryReceipts(messageSeqs: List<Long>) {
        if (messageSeqs.isEmpty() || messageSeqs.any { it <= 0L }) {
            throw IllegalArgumentException("messages must be a non-empty list of positive integer seqs.")
        }
        val res = transport.requestJson(
            "POST",
            "/chat/delivery",
            body = buildJsonObject {
                put("messages", kotlinx.serialization.json.buildJsonArray { for (s in messageSeqs) add(s) })
            },
        )
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /chat/delivery returned an invalid payload.")
    }

    suspend fun sendReadReceipts(roomId: String, messageSeqs: List<Long>) {
        val normalizedId = requireValidEntityId(roomId, "roomId")
        if (messageSeqs.isEmpty() || messageSeqs.any { it <= 0L }) {
            throw IllegalArgumentException("messages must be a non-empty list of positive integer seqs.")
        }
        val path = "/rooms/$normalizedId/viewed"
        val res = transport.requestJson(
            "POST",
            path,
            body = buildJsonObject {
                put("messages", kotlinx.serialization.json.buildJsonArray { for (s in messageSeqs) add(s) })
            },
        )
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST $path returned an invalid payload.")
    }

    // ---- Unfriend ----

    suspend fun removeFriend(userId: String) {
        val trimmed = userId.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("removeFriend requires a non-empty userId.")
        sendLinkAction(trimmed.lowercase(), "remove")
    }

    // ---- Blasts ----

    suspend fun sendBlast(
        text: String,
        recipientIds: List<String>,
        id: String = UUID.randomUUID().toString(),
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("sendBlast requires non-empty text.")
        if (recipientIds.isEmpty()) throw IllegalArgumentException("sendBlast requires at least one recipientID.")
        val res = transport.requestJson(
            "POST",
            "/blasts",
            body = buildJsonObject {
                put("id", id)
                put("text", trimmed)
                put(
                    "recipientIDs",
                    kotlinx.serialization.json.buildJsonArray { for (rid in recipientIds) add(rid.lowercase()) },
                )
            },
        )
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /blasts returned an invalid payload.")
    }

    // ---- Music (gated when server musicEnabled is false) ----

    suspend fun musicAction(action: String, clipId: String? = null): JsonObject {
        val body = buildJsonObject {
            put("action", action)
            clipId?.let { put("clipId", it) }
        }
        val res = transport.requestJson("POST", "/music", body = body)
        return parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /music ($action) returned an invalid payload.")
    }

    suspend fun browseMusic(): JsonObject = musicAction("browse")

    suspend fun getMusicPreview(clipId: String): JsonObject = musicAction("play", clipId)

    suspend fun fetchMusicClip(clipId: String): JsonObject = musicAction("fetch", clipId)

    // ---- Phone status & verification (client-only) ----

    suspend fun getPhoneStatus(): PhoneStatus {
        val res = transport.requestJson("GET", "/phone")
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("GET /phone returned an invalid payload.")
        return try {
            ApolloJson.decodeFromJsonElement(PhoneStatus.serializer(), obj)
        } catch (e: Exception) {
            throw IllegalStateException("GET /phone returned an invalid payload.", e)
        }
    }

    suspend fun startPhoneVerification(number: String) {
        val trimmed = number.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("startPhoneVerification requires a non-empty phone number.")
        val res = transport.requestJson("POST", "/phone/start", body = buildJsonObject { put("number", trimmed) })
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /phone/start returned an invalid payload.")
    }

    suspend fun checkPhoneVerification(number: String, code: String) {
        val trimmedNumber = number.trim()
        val trimmedCode = code.trim()
        if (trimmedNumber.isEmpty() || trimmedCode.isEmpty()) {
            throw IllegalArgumentException("checkPhoneVerification requires non-empty number and code.")
        }
        val res = transport.requestJson(
            "POST",
            "/phone/check",
            body = buildJsonObject {
                put("number", trimmedNumber)
                put("code", trimmedCode)
            },
        )
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /phone/check returned an invalid payload.")
    }

    suspend fun matchPhoneHashes(hashes: List<String>): PhoneMatchResponse {
        if (hashes.isEmpty() || hashes.size > 5000) {
            throw IllegalArgumentException("matchPhoneHashes requires between 1 and 5000 phone hashes.")
        }
        val res = transport.requestJson(
            "POST",
            "/phone/match",
            body = buildJsonObject {
                put("hashes", kotlinx.serialization.json.buildJsonArray { for (h in hashes) add(h) })
            },
        )
        val obj = parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /phone/match returned an invalid payload.")
        return try {
            ApolloJson.decodeFromJsonElement(PhoneMatchResponse.serializer(), obj)
        } catch (e: Exception) {
            throw IllegalStateException("POST /phone/match returned an invalid payload.", e)
        }
    }

    suspend fun removePhoneNumber() {
        val res = transport.requestJson("POST", "/phone/remove", body = buildJsonObject {})
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /phone/remove returned an invalid payload.")
    }

    // ---- Account logout & deletion (client-only) ----

    suspend fun logout() {
        val res = transport.requestJson("POST", "/logout", body = buildJsonObject {})
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("POST /logout returned an invalid payload.")
    }

    suspend fun deleteAccount() {
        val res = transport.requestJson("DELETE", "/me")
        parseElement(res.body) as? JsonObject
            ?: throw IllegalStateException("DELETE /me returned an invalid payload.")
    }

    fun avatarUrl(userId: String, revision: String?): String {
        val base = baseUrl.removeSuffix("/")
        val id = encodeUriComponent(userId)
        val revisionPart = revision?.takeIf { it.isNotEmpty() }?.let { "?v=${encodeUriComponent(it)}" } ?: ""
        return "$base/avatar/$id$revisionPart"
    }

    fun storyImageUrl(storyId: String): String =
        "${baseUrl.removeSuffix("/")}/stories/${encodeUriComponent(storyId)}"

    fun eventImageUrl(eventId: String, revision: Long?): String =
        "${baseUrl.removeSuffix("/")}/events/${encodeUriComponent(eventId)}/photo" + (revision?.let { "?v=$it" } ?: "")

    fun messagePhotoUrl(seq: Long): String = "${baseUrl.removeSuffix("/")}/messages/$seq/photo"

    fun messageVideoUrl(seq: Long): String = "${baseUrl.removeSuffix("/")}/messages/$seq/video"

    fun storyVideoUrl(storyId: String): String =
        "${baseUrl.removeSuffix("/")}/stories/${encodeUriComponent(storyId)}/video"

    private fun toEpochSeconds(input: Any): Long {
        val seconds: Long = when (input) {
            is Date -> floor(input.time / 1000.0).toLong()
            is Instant -> input.epochSecond
            is OffsetDateTime -> input.toEpochSecond()
            is LocalDateTime -> input.toEpochSecond(ZoneOffset.UTC)
            is Number -> secondsFromNumber(input.toDouble(), input)
            is String -> {
                val trimmed = input.trim()
                if (NUMERIC_DATE_REGEX.matches(trimmed)) {
                    secondsFromNumber(trimmed.toDouble(), input)
                } else {
                    parseDateString(trimmed, input)
                }
            }
            else -> throw IllegalArgumentException("Invalid event date: $input")
        }
        if (seconds <= 0L) throw IllegalArgumentException("Invalid event date: $input")
        return seconds
    }

    private fun secondsFromNumber(value: Double, original: Any): Long {
        if (!value.isFinite()) throw IllegalArgumentException("Invalid event date: $original")
        return if (value > 1e12) floor(value / 1000.0).toLong() else floor(value).toLong()
    }

    private fun parseDateString(text: String, original: Any): Long {
        val candidates = listOf(text, text.replaceFirst(' ', 'T'))
        for (candidate in candidates) {
            runCatching { Instant.parse(candidate).epochSecond }.getOrNull()?.let { return it }
            runCatching { OffsetDateTime.parse(candidate).toEpochSecond() }.getOrNull()?.let { return it }
            runCatching { LocalDateTime.parse(candidate).toEpochSecond(ZoneOffset.UTC) }.getOrNull()?.let { return it }
            runCatching { LocalDate.parse(candidate).atStartOfDay().toEpochSecond(ZoneOffset.UTC) }
                .getOrNull()?.let { return it }
        }
        throw IllegalArgumentException("Invalid event date: $original")
    }
}

private fun parseElement(body: String?): JsonElement? {
    if (body.isNullOrEmpty()) return null
    return runCatching { ApolloJson.parseToJsonElement(body) }.getOrNull()
}

private fun unwrapUserProfile(
    element: JsonElement,
    endpoint: String,
    allowNull: Boolean,
): UserProfile? {
    val errorMessage = "Unexpected response shape from $endpoint: expected UserProfile."
    if (element !is JsonObject) throw IllegalStateException(errorMessage)
    if (element.containsKey("profile")) {
        val profileElement = element["profile"]
        if (profileElement is JsonNull) {
            if (allowNull) return null
            throw IllegalStateException(errorMessage)
        }
        if (profileElement !is JsonObject) throw IllegalStateException(errorMessage)
        val id = profileElement["id"]
        if (id !is JsonPrimitive || !id.isString) throw IllegalStateException(errorMessage)
        return try {
            decodeTolerant(UserProfile.serializer(), profileElement)
        } catch (e: Exception) {
            throw IllegalStateException(errorMessage, e)
        }
    }
    val id = element["id"]
    if (id !is JsonPrimitive || !id.isString) throw IllegalStateException(errorMessage)
    return try {
        decodeTolerant(UserProfile.serializer(), element)
    } catch (e: Exception) {
        throw IllegalStateException(errorMessage, e)
    }
}

private fun parseNullableLong(element: JsonElement?): Long? {
    val primitive = element as? JsonPrimitive ?: return null
    if (primitive is JsonNull) return null
    val raw = primitive.content.trim()
    return raw.toLongOrNull() ?: raw.toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong()
}

private fun isJsonNumber(element: JsonElement?): Boolean {
    if (element !is JsonPrimitive || element is JsonNull || element.isString) return false
    return element.content.toDoubleOrNull()?.isFinite() == true
}

private fun isJsonBoolean(element: JsonElement?): Boolean {
    if (element !is JsonPrimitive || element is JsonNull || element.isString) return false
    return element.content == "true" || element.content == "false"
}

private fun requireValidStoryId(storyId: String, functionName: String) {
    if (storyId.isBlank() || storyId == "." || storyId == "..") {
        throw IllegalArgumentException("$functionName requires a valid non-empty storyId.")
    }
}

private val MEDIA_EXTENSIONS = mapOf(
    "image/jpeg" to "jpg",
    "image/jpg" to "jpg",
    "image/png" to "png",
    "image/gif" to "gif",
    "image/webp" to "webp",
    "image/heic" to "heic",
    "image/heif" to "heif",
    "image/avif" to "avif",
    "video/mp4" to "mp4",
    "video/quicktime" to "mov",
    "video/webm" to "webm",
)

private fun detectMediaType(data: ByteArray): String? {
    if (data.size >= 3 && data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte() && data[2] == 0xFF.toByte()) {
        return "image/jpeg"
    }
    if (data.size >= 8 && data.copyOfRange(0, 8).contentEquals(
            byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10),
        )
    ) {
        return "image/png"
    }
    if (data.size >= 6) {
        val header = String(data, 0, 6, Charsets.US_ASCII)
        if (header == "GIF87a" || header == "GIF89a") return "image/gif"
    }
    if (data.size >= 12) {
        val riff = String(data, 0, 4, Charsets.US_ASCII)
        val webp = String(data, 8, 4, Charsets.US_ASCII)
        if (riff == "RIFF" && webp == "WEBP") return "image/webp"
    }
    if (data.size >= 12 && String(data, 4, 4, Charsets.US_ASCII) == "ftyp") {
        val brand = String(data, 8, 4, Charsets.US_ASCII)
        return when (brand) {
            "qt  " -> "video/quicktime"
            "heic", "heix", "hevc", "hevx" -> "image/heic"
            "mif1", "msf1" -> "image/heif"
            "avif", "avis" -> "image/avif"
            else -> "video/mp4"
        }
    }
    if (data.size >= 4 && data[0] == 0x1A.toByte() && data[1] == 0x45.toByte() &&
        data[2] == 0xDF.toByte() && data[3] == 0xA3.toByte()
    ) {
        return "video/webm"
    }
    return null
}

internal fun toStoryMedia(data: ByteArray, header: String): StoryMedia {
    if (data.isEmpty()) throw IllegalStateException("Apollo returned empty story media.")
    var contentType = header.substringBefore(';').trim().lowercase()
    if (contentType.isEmpty() || contentType == "application/octet-stream" ||
        contentType == "binary/octet-stream"
    ) {
        contentType = detectMediaType(data) ?: "application/octet-stream"
    }
    if (contentType == "image/jpg") contentType = "image/jpeg"
    if (!contentType.startsWith("image/") && !contentType.startsWith("video/") &&
        contentType != "application/octet-stream"
    ) {
        throw IllegalStateException("Apollo did not return story media (content type: $contentType).")
    }
    val extension = MEDIA_EXTENSIONS[contentType] ?: "bin"
    return StoryMedia(data, contentType, extension)
}
