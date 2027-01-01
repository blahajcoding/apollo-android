package dev.blahaj.apollo.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import dev.blahaj.apollo.client.EditEventOptions
import dev.blahaj.apollo.client.GifItem
import dev.blahaj.apollo.client.MessagePhoto
import dev.blahaj.apollo.client.PhoneMatchResponse
import dev.blahaj.apollo.client.PhoneStatus
import dev.blahaj.apollo.client.searchGifs as searchApolloGifs
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.client.ApolloClient
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.BlastStatus
import dev.blahaj.apollo.client.ChatActivity
import dev.blahaj.apollo.client.ProfilePrivacy
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.CreateStoryOptions
import dev.blahaj.apollo.client.CreateStoryResponse
import dev.blahaj.apollo.client.DiscoverResponse
import dev.blahaj.apollo.client.GetStoryMediaOptions
import dev.blahaj.apollo.client.GroupAccess
import dev.blahaj.apollo.client.GroupPreview
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.Message
import dev.blahaj.apollo.client.MessageQuote
import dev.blahaj.apollo.client.MessageNoteReply
import dev.blahaj.apollo.client.MessageReaction
import dev.blahaj.apollo.client.Note
import dev.blahaj.apollo.client.NotificationsHistoryResponse
import dev.blahaj.apollo.client.PollStateResult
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
import dev.blahaj.apollo.client.groupInviteCode
import java.io.IOException
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Combines a freshly synced room with what is already loaded. Drops messages at or below [Room.clearedThrough], and drops the old
 * pages when messages between them and the new window were never fetched. A single shared message (one just sent from here) does not
 * prove the window connects, so the check is on the window's oldest message.
 */
internal fun mergeRoom(existing: Room, incoming: Room): Room {
    // Cleared on another device: `/state` then has nothing left, and doesn't say why.
    if (incoming.messages.isEmpty() && existing.messages.size > 1 && incoming.hasEarlier != true) return incoming
    val clearedThrough = maxOf(incoming.clearedThrough ?: 0, existing.clearedThrough ?: 0).takeIf { it > 0 }
    val old = existing.messages.filter { clearedThrough == null || it.seq > clearedThrough }
    val new = incoming.messages.filter { clearedThrough == null || it.seq > clearedThrough }
    val oldest = new.minOfOrNull { it.seq }
    val oldestKnown = old.minOfOrNull { it.seq }
    val hasGap = incoming.hasEarlier == true && oldest != null && old.none { it.seq == oldest } && old.any { it.seq < oldest }
    // Messages newer than the window were sent from here after the server built its reply.
    val kept = if (hasGap) old.filter { message -> new.all { message.seq > it.seq } } else old
    return incoming.copy(
        messages = mergeRoomMessages(kept, new),
        hasEarlier = when {
            hasGap -> true
            oldestKnown != null && (oldest == null || oldestKnown < oldest) -> existing.hasEarlier ?: incoming.hasEarlier
            else -> incoming.hasEarlier ?: existing.hasEarlier
        },
        clearedThrough = clearedThrough,
    )
}

/** `/state` never carries poll results, so keep the ones already read or returned by a vote. */
internal fun mergeStory(existing: Story, incoming: Story): Story {
    val old = existing.poll ?: return incoming
    val new = incoming.poll ?: return incoming
    return incoming.copy(
        poll = new.copy(closed = new.closed ?: old.closed, choice = new.choice ?: old.choice, counts = new.counts ?: old.counts),
    )
}

internal fun mergeRoomMessages(existing: List<Message>, incoming: List<Message>): List<Message> {
    val bySeq = LinkedHashMap<Long, Message>()
    for (message in existing) bySeq[message.seq] = message
    for (message in incoming) bySeq[message.seq] = message
    return bySeq.values.sortedBy { it.seq }
}

class LiveApolloRepository(
    private val client: ApolloClient,
    scope: CoroutineScope,
    private val foreground: StateFlow<Boolean> = MutableStateFlow(true),
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
    private val onUnauthorized: suspend () -> Unit = {},
    autoStart: Boolean = true,
    override val sending: Sending = Sending(),
    private val outbox: Outbox? = null,
) : ApolloRepository {
    override val isDemo: Boolean = false
    private val _me = MutableStateFlow<UserProfile?>(null)
    override val me: StateFlow<UserProfile?> = _me
    private val _state = MutableStateFlow<AppState?>(null)
    override val state: StateFlow<AppState?> = _state
    private val _sync = MutableStateFlow<SyncStatus>(if (foreground.value) SyncStatus.Loading else SyncStatus.Idle)
    override val sync: StateFlow<SyncStatus> = _sync
    private val _needsProfile = MutableStateFlow(false)
    override val needsProfile: StateFlow<Boolean> = _needsProfile
    private val _pending = MutableStateFlow<Map<String, List<PendingMessage>>>(emptyMap())
    override val pendingMessages: StateFlow<Map<String, List<PendingMessage>>> = _pending

    private val activeRoom = MutableStateFlow<String?>(null)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val pollMutex = Mutex()
    /** Client ids the server accepted, still waiting to be seen in a synced room. */
    private val delivered = ConcurrentHashMap.newKeySet<String>()
    /** Messages the server already has my receipts for, so opening a chat again doesn't repeat them. */
    private val deliveryReceipts = ConcurrentHashMap.newKeySet<Long>()
    private val confirmingArrivals = Mutex()
    private val readReceipts = ConcurrentHashMap.newKeySet<Long>()

    // Everything this session starts lives here, so close() also stops sends and refreshes that are still running.
    private val job = SupervisorJob()
    private val scope = CoroutineScope(scope.coroutineContext + job).also {
        scope.coroutineContext[Job]?.invokeOnCompletion { job.cancel() }
    }
    private var loopJob: Job? = null
    private var foregroundJob: Job? = null

    init {
        if (outbox != null) this.scope.launch(Dispatchers.IO) { keepOutbox(outbox) }
        if (autoStart) startPolling()
    }

    /** Brings back what an earlier run of the app didn't get to send, then keeps the disk up to date. */
    private suspend fun keepOutbox(outbox: Outbox) {
        val now = clock()
        val old = outbox.load().map {
            // Nobody expects yesterday's message to go out by itself.
            if (it.state == PendingStatus.Sending && now - it.createdAt > RESUME_WITHIN_S) it.copy(state = PendingStatus.Failed("Not sent yet")) else it
        }
        if (old.isNotEmpty()) {
            _pending.update { map -> (old + map.values.flatten()).distinctBy { it.clientId }.groupBy { it.roomId } }
            scope.launch { resume(old.filter { it.state == PendingStatus.Sending }) }
        }
        _pending.collect { map -> outbox.sync(map.values.flatten()) }
    }

    private suspend fun resume(messages: List<PendingMessage>) {
        // First see what did arrive.
        _sync.first { it is SyncStatus.Idle && _state.value != null }
        _state.value?.let(::dropDeliveredPending)
        for (together in messages.groupBy { it.batch ?: it.clientId }.values) {
            val left = together.filter { isPending(it) }
            if (left.isNotEmpty()) send(left)
        }
    }

    private fun isPending(message: PendingMessage): Boolean =
        _pending.value[message.roomId].orEmpty().any { it.clientId == message.clientId }

    override fun launchSending(block: suspend CoroutineScope.() -> Unit) {
        scope.launch(Dispatchers.Main.immediate, block = block)
    }

    fun startPolling() {
        if (loopJob != null) return
        foregroundJob = scope.launch {
            var first = true
            foreground.collect { value ->
                if (first) {
                    first = false
                } else {
                    wake.trySend(Unit)
                }
            }
        }
        loopJob = scope.launch { pollLoop() }
    }

    override fun close() {
        inlineStoryImages.evictAll()
        job.cancel()
        outbox?.close()
        client.token = null
        loopJob = null
        foregroundJob = null
    }

    override fun setActiveRoom(roomId: String?) {
        activeRoom.value = roomId
        wake.trySend(Unit)
    }

    override suspend fun refresh() {
        pollOnce(activeRoom.value)
    }

    private suspend fun pollLoop() {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            if (!foreground.value) {
                wake.receive()
                continue
            }
            val ok = pollOnce(activeRoom.value)
            failures = if (ok) 0 else failures + 1
            val base = if (activeRoom.value != null) ROOM_POLL_MS else IDLE_POLL_MS
            val delayMs = if (failures == 0) {
                base
            } else {
                minOf(MAX_BACKOFF_MS, base * (1L shl minOf(failures, 4)))
            }
            withTimeoutOrNull(delayMs) { wake.receive() }
        }
    }

    private suspend fun pollOnce(roomId: String?): Boolean = pollMutex.withLock {
        if (_state.value == null && foreground.value && !_needsProfile.value) _sync.value = SyncStatus.Loading
        try {
            // A profile made while this was on its way must not be replaced by the older "none".
            if (_me.value == null) client.getMe()?.let { _me.value = it }
            _needsProfile.value = _me.value == null
            if (_needsProfile.value) {
                _sync.value = SyncStatus.Idle
                return@withLock true
            }
            val result = client.pollState(roomId = roomId, ignoreCachedEtag = false)
            if (result is PollStateResult.Updated) mergeState(result.state)
            _sync.value = SyncStatus.Idle
            scope.launch { confirmArrivals() }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            handleFailure(e)
            false
        }
    }

    /** Runs after every sync, so one that failed is tried again with the next. */
    private suspend fun confirmArrivals() {
        val state = _state.value
        if (!sendsReceipts(state) || !confirmingArrivals.tryLock()) return
        try {
            val me = _me.value?.id
            val arrived = state?.rooms.orEmpty().flatMap { it.messages }
                .filter { it.needsDelivery == true && it.sender != me && it.seq > 0 && it.seq !in deliveryReceipts }
                .map { it.seq }
                .distinct()
            if (arrived.isEmpty()) return
            val error = sendDeliveryReceipts(arrived).exceptionOrNull() ?: return
            if (error.refused()) deliveryReceipts.addAll(arrived)
        } finally {
            confirmingArrivals.unlock()
        }
    }

    private suspend fun forceRefresh() {
        pollMutex.withLock {
            try {
                val result = client.pollState(roomId = activeRoom.value, ignoreCachedEtag = true)
                if (result is PollStateResult.Updated) mergeState(result.state)
                _sync.value = SyncStatus.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                handleFailure(e)
            }
        }
    }

    private suspend fun handleFailure(error: Throwable) {
        if (!job.isActive) return
        if (error is ApolloApiException && error.status == 401) {
            _sync.value = SyncStatus.Error("Session expired")
            try {
                onUnauthorized()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // The callback is best effort; the session error is already reported.
            }
            return
        }
        _sync.value = when (error) {
            is ApolloApiException -> SyncStatus.Error(error.apiMessage?.takeIf { it.isNotBlank() } ?: "Request failed (${error.status})")
            is IOException -> SyncStatus.Offline(error.message?.takeIf { it.isNotBlank() } ?: "You're offline")
            else -> SyncStatus.Error(error.userMessage())
        }
    }

    private fun mergeState(incoming: AppState) {
        // Inside update: a reaction, send or history page that lands meanwhile must not be overwritten.
        _state.update { previous ->
            val oldRooms = previous?.rooms.orEmpty().associateBy { it.id }
            val oldStories = previous?.stories.orEmpty().associateBy { it.id }
            incoming.copy(
                rooms = incoming.rooms.map { room -> oldRooms[room.id]?.let { mergeRoom(it, room) } ?: room },
                stories = incoming.stories.map { story -> oldStories[story.id]?.let { mergeStory(it, story) } ?: story },
            )
        }
        dropDeliveredPending(incoming)
    }

    /** A send whose reply was lost still arrived if the server lists its client id; it must not also show as "Not sent". */
    private fun dropDeliveredPending(synced: AppState) {
        val accepted = delivered.toSet()
        if (_pending.value.isEmpty()) return
        val listed = synced.rooms.flatMapTo(HashSet()) { room -> room.messages.mapNotNull { it.clientID?.lowercase() } }
        _pending.update { map ->
            map.mapValues { (_, list) -> list.filterNot { it.clientId in accepted || it.clientId.lowercase() in listed } }
                .filterValues { it.isNotEmpty() }
        }
        delivered.removeAll(accepted)
    }

    private fun updateMessage(seq: Long, transform: (Message) -> Message) {
        _state.update { current ->
            current?.copy(rooms = current.rooms.map { room ->
                if (room.messages.none { it.seq == seq }) room
                else room.copy(messages = room.messages.map { if (it.seq == seq) transform(it) else it })
            })
        }
    }

    private suspend fun <T> apiCall(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // A refused action is the screen's to report; only an ended session concerns the whole app.
        if (e is ApolloApiException && e.status == 401) handleFailure(e)
        Result.failure(e)
    }

    private suspend fun <T> mutate(block: suspend () -> T): Result<T> {
        val result = apiCall(block)
        if (result.isSuccess) {
            refreshSoon()
        }
        return result
    }

    /** Waits briefly so screens can drop their optimistic value without a flash; a slow sync carries on by itself. */
    private suspend fun refreshSoon() {
        wake.trySend(Unit)
        val refresh = scope.launch { forceRefresh() }
        withContext(Dispatchers.Default) { withTimeoutOrNull(REFRESH_WAIT_MS) { refresh.join() } }
    }

    override fun avatarModel(userId: String, revision: String?): Any? = client.avatarUrl(userId, revision)

    override fun storyModel(story: Story): Any? {
        val image = story.image?.trim()
        if (!image.isNullOrEmpty()) {
            if (image.startsWith("https://")) return image
            val cached = inlineStoryImages.get(image)
            if (cached != null) return cached
            decodeBase64(image)?.let {
                inlineStoryImages.put(image, it)
                return it
            }
            return client.storyImageUrl(story.mediaId ?: story.id)
        }
        if (story.video) {
            // GET /stories/{id} returns the video poster; the video itself is storyVideoUrl.
            return client.storyImageUrl(story.mediaId ?: story.id)
        }
        return null
    }

    override fun storyCardModel(storyId: String): Any? {
        val known = _state.value?.stories?.firstOrNull { it.id.equals(storyId, ignoreCase = true) }
        return if (known != null) storyModel(known) else client.storyImageUrl(storyId)
    }

    override fun groupPhotoModel(room: Room): Any? = room.group?.picture?.let { client.groupPhotoUrl(room.id, it) }

    override fun messagePhotoUrl(seq: Long): String = client.messagePhotoUrl(seq)

    override fun storyVideoUrl(storyId: String): String = client.storyVideoUrl(storyId)

    override fun eventModel(event: MeetupEvent): Any? {
        val image = event.image ?: return null
        if (image.startsWith("https://")) return image
        return decodeBase64(image) ?: client.eventImageUrl(event.id, event.coverRevision)
    }

    // Stories can carry their picture inline. Decoding once keeps the same image when a tile scrolls back into view.
    private val inlineStoryImages = InlineImageCache()

    private fun decodeBase64(value: String): Bitmap? {
        val data = value.substringAfter("base64,", value)
        val bytes = try {
            Base64.getDecoder().decode(data)
        } catch (_: Exception) {
            return null
        }
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun getRoomHistory(roomId: String, before: Long?): Result<RoomHistoryResponse> = apiCall {
        val response = client.getRoomHistory(roomId, before)
        _state.update { current ->
            current?.copy(rooms = current.rooms.map { room ->
                if (room.id != roomId) return@map room
                val clearedThrough = maxOf(response.clearedThrough ?: 0, room.clearedThrough ?: 0).takeIf { it > 0 }
                room.copy(
                    messages = mergeRoomMessages(room.messages, response.messages)
                        .filter { clearedThrough == null || it.seq > clearedThrough },
                    hasEarlier = response.hasEarlier,
                    clearedThrough = clearedThrough,
                )
            })
        }
        response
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
    ): Result<Long?> {
        val pending = PendingMessage(
            clientId = clientId,
            roomId = roomId,
            text = text,
            photoJpeg = photoJpeg,
            snap = snap,
            gifId = gifId,
            reply = reply,
            mentions = mentions,
            createdAt = clock(),
            state = PendingStatus.Sending,
        )
        addPending(pending)
        return deliverPending(pending)
    }

    override suspend fun replyToNote(roomId: String, noteId: String, text: String, clientId: String): Result<Long?> {
        if (noteId.isBlank() || noteId == "." || noteId == ".." || text.isBlank()) {
            return Result.failure(IllegalArgumentException("Choose a note and enter a reply."))
        }
        val pending = PendingMessage(
            clientId = clientId,
            roomId = roomId,
            text = text,
            noteReply = MessageNoteReply(noteId),
            createdAt = clock(),
            state = PendingStatus.Sending,
        )
        addPending(pending)
        return deliverPending(pending)
    }

    override suspend fun sendVoice(roomId: String, audio: ByteArray, seconds: Double, clientId: String): Result<Long?> {
        val pending = PendingMessage(clientId = clientId, roomId = roomId, voice = audio, voiceSeconds = seconds, createdAt = clock())
        addPending(pending)
        return deliverPending(pending)
    }

    override suspend fun sendInOrder(roomId: String, items: List<Outgoing>): Result<Unit> {
        val batch = items.first().clientId
        val waiting = items.map {
            PendingMessage(
                clientId = it.clientId,
                roomId = roomId,
                text = it.text,
                photoJpeg = it.photoJpeg,
                snap = it.snap,
                video = it.video,
                batch = batch,
                createdAt = clock(),
            )
        }
        waiting.forEach(::addPending)
        return inRepositoryScope { send(waiting) }
    }

    /** Sends messages of one chat, one after the other, also when the app is closed meanwhile. */
    private suspend fun send(messages: List<PendingMessage>): Result<Unit> = sending.during(sendingItem(messages)) {
        deliverInOrder(messages).onFailure { sending.notSent(NotSent.ToChat(messages.first().roomId)) }
    }

    private fun sendingItem(messages: List<PendingMessage>): SendingItem {
        val media = messages.filter { it.photoJpeg != null || it.video != null || it.voice != null }
        val only = media.singleOrNull()
        return when {
            media.size > 1 -> SendingItem("Sending ${media.size} photos and videos", large = true)
            only?.video != null -> SendingItem("Sending a video", large = true)
            only?.voice != null -> SendingItem("Sending a voice message")
            only != null -> SendingItem("Sending a photo")
            else -> SendingItem("Sending a message")
        }
    }

    private suspend fun deliverInOrder(waiting: List<PendingMessage>): Result<Unit> {
        waiting.forEachIndexed { index, pending ->
            deliver(pending).onFailure { error ->
                waiting.drop(index + 1).forEach { later ->
                    updatePending(later.roomId, later.clientId) { it.copy(state = PendingStatus.Failed(WAITS_BEHIND)) }
                }
                return Result.failure(error)
            }
        }
        return Result.success(Unit)
    }

    override fun messageVideoUrl(seq: Long): String = client.messageVideoUrl(seq)

    override suspend fun getVoice(seq: Long): Result<ByteArray> = apiCall { client.getVoiceMessage(seq) }

    // Runs in the repository scope: leaving the chat screen must not cancel a send halfway.
    private suspend fun deliverPending(pending: PendingMessage): Result<Long?> = inRepositoryScope {
        sending.during(sendingItem(listOf(pending))) {
            deliver(pending).onFailure { sending.notSent(NotSent.ToChat(pending.roomId)) }
        }
    }

    private suspend fun <T> inRepositoryScope(send: suspend () -> Result<T>): Result<T> = try {
        scope.async { send() }.await()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        Result.failure(IllegalStateException("You signed out before this was sent."))
    }

    private suspend fun upload(pending: PendingMessage): Result<Long?> = apiCall {
        val noteId = pending.textNoteReply?.id
        if (noteId != null) client.replyToNote(pending.roomId, noteId, pending.text.orEmpty(), pending.clientId)
        else if (pending.voice != null) client.sendVoiceMessage(pending.roomId, pending.voice, pending.clientId)
        else if (pending.video != null) {
            val ready = pending.video.prepared()
            client.sendVideoMessage(pending.roomId, ready.mp4, ready.preview, pending.text, pending.clientId)
        } else client.sendMessage(
            roomId = pending.roomId,
            text = pending.text,
            photoJpeg = if (pending.snap == true) null else pending.photoJpeg,
            snapJpeg = if (pending.snap == true) pending.photoJpeg else null,
            gifId = pending.gifId,
            replyTo = pending.reply?.seq,
            mentions = pending.mentions,
            clientId = pending.clientId,
        )
    }

    private suspend fun deliver(pending: PendingMessage): Result<Long?> {
        var result = upload(pending)
        var tries = 0
        while (result.isFailure && sending.waitToTryAgain(result.exceptionOrNull(), tries++)) {
            // Only the answer may have been lost; then the message shows up here and is no longer pending.
            forceRefresh()
            if (!isPending(pending)) return Result.success(null)
            result = upload(pending)
        }
        return result.fold(
            onSuccess = { seq ->
                if (seq != null && insertSentMessage(pending, seq)) {
                    removePending(pending.roomId, pending.clientId)
                } else {
                    delivered.add(pending.clientId) // Keep the bubble until a sync shows the real message.
                }
                refreshSoon()
                Result.success(seq)
            },
            onFailure = { error ->
                updatePending(pending.roomId, pending.clientId) {
                    it.copy(state = PendingStatus.Failed(error.userMessage()))
                }
                Result.failure(error)
            },
        )
    }

    override suspend fun retryPending(roomId: String, clientId: String): Result<Long?> {
        val pending = _pending.value[roomId]?.firstOrNull { it.clientId == clientId }
            ?: return Result.failure(NoSuchElementException("Message not found."))
        if (pending.state == PendingStatus.Sending) {
            return Result.failure(IllegalStateException("Message is already sending."))
        }
        if (pending.batch != null) {
            val together = _pending.value[roomId].orEmpty().filter { it.batch == pending.batch && it.clientId !in delivered }
            if (together.any { it.state == PendingStatus.Sending }) return Result.failure(IllegalStateException("Message is already sending."))
            val again = together.map { it.copy(state = PendingStatus.Sending) }
            again.forEach { retrying -> updatePending(roomId, retrying.clientId) { retrying } }
            return inRepositoryScope { send(again) }.map { null }
        }
        val retrying = pending.copy(state = PendingStatus.Sending)
        updatePending(roomId, clientId) { retrying }
        return deliverPending(retrying)
    }

    override fun discardPending(roomId: String, clientId: String) {
        removePending(roomId, clientId)
    }

    private fun insertSentMessage(pending: PendingMessage, seq: Long): Boolean {
        val sender = _me.value?.id ?: return false
        if (_state.value?.rooms.orEmpty().none { it.id == pending.roomId }) return false
        val message = Message(
            clientID = pending.clientId,
            seq = seq,
            sender = sender,
            text = pending.text,
            sent = true,
            created = ApolloTime(clock()),
            image = (pending.photoJpeg ?: pending.video?.poster)?.let { Base64.getEncoder().encodeToString(it) },
            mentions = pending.mentions ?: emptyList(),
            gifID = pending.gifId,
            snap = pending.snap,
            voiceDuration = pending.voiceSeconds,
            videoDuration = pending.video?.seconds,
            reply = pending.reply,
            noteReply = pending.textNoteReply,
        )
        _state.update { current ->
            current?.copy(rooms = current.rooms.map { room ->
                if (room.id != pending.roomId) room
                else room.copy(messages = mergeRoomMessages(room.messages, listOf(message)))
            })
        }
        return true
    }

    private fun addPending(pending: PendingMessage) {
        _pending.update { map ->
            val list = map[pending.roomId].orEmpty().filterNot { it.clientId == pending.clientId } + pending
            map + (pending.roomId to list)
        }
    }

    private fun removePending(roomId: String, clientId: String) {
        _pending.update { map ->
            val list = map[roomId].orEmpty().filterNot { it.clientId == clientId }
            if (list.isEmpty()) map - roomId else map + (roomId to list)
        }
    }

    private fun updatePending(roomId: String, clientId: String, transform: (PendingMessage) -> PendingMessage) {
        _pending.update { map ->
            val list = map[roomId].orEmpty().map { if (it.clientId == clientId) transform(it) else it }
            if (list.isEmpty()) map - roomId else map + (roomId to list)
        }
    }

    override suspend fun reactMessage(seq: Long, reaction: String): Result<List<MessageReaction>> =
        mutate { client.reactMessage(seq, reaction).also { reactions -> updateMessage(seq) { it.copy(reactions = reactions) } } }

    override suspend fun unsendMessage(seq: Long): Result<Unit> = mutate {
        client.unsendMessage(seq)
        updateMessage(seq) { it.copy(unsent = true, text = null, image = null, reactions = emptyList()) }
    }

    override suspend fun editMessage(seq: Long, text: String, clientId: String): Result<Unit> = mutate {
        val revision = _state.value?.rooms?.firstNotNullOfOrNull { room -> room.messages.firstOrNull { it.seq == seq } }?.editCount ?: 0
        val now = client.editMessage(seq, text, revision, clientId)
        updateMessage(seq) { it.copy(text = text, editCount = now) }
    }

    private class Typing(val roomId: String, val nonce: String)

    private var typing: Typing? = null
    private val typingLock = Mutex()

    // In the repository's scope: leaving the chat must still take the sign away.
    override fun setTyping(roomId: String, active: Boolean) {
        scope.launch {
            typingLock.withLock {
                val now = typing?.takeIf { it.roomId == roomId }
                if (active && _state.value?.chatActivity?.typing == false) return@withLock
                if (!active && now == null) return@withLock
                val next = now ?: Typing(roomId, UUID.randomUUID().toString().uppercase())
                typing = next.takeIf { active }
                apiCall { client.setTyping(roomId, active, next.nonce, room(roomId)?.let(::lastMessage)?.seq) }
            }
        }
    }

    private fun room(roomId: String): Room? = _state.value?.rooms?.firstOrNull { it.id == roomId }

    private fun updateRoom(roomId: String, change: (Room) -> Room) =
        _state.update { current -> current?.copy(rooms = current.rooms.map { if (it.id == roomId) change(it) else it }) }

    private fun lastSeq(roomId: String): Long =
        room(roomId)?.let(::lastMessage)?.seq ?: throw IllegalStateException("There are no messages in this chat.")

    override suspend fun setChatPinned(roomId: String, pinned: Boolean): Result<Unit> = mutate {
        client.setChatPinned(roomId, pinned)
        updateRoom(roomId) { it.copy(pinPriority = if (pinned) it.pinPriority ?: it.revision ?: 0 else null) }
    }

    override suspend fun setChatMuted(roomId: String, until: Long): Result<Unit> = mutate {
        client.setChatMuted(roomId, until)
        updateRoom(roomId) { it.copy(mutedUntil = until.takeIf { it != 0L }) }
    }

    override suspend fun setChatUnread(roomId: String, unread: Boolean): Result<Unit> = mutate {
        val seq = lastSeq(roomId)
        val reminder = if (unread) client.markChatUnread(roomId, seq) else null
        if (!unread) client.markChatRead(roomId, seq, room(roomId)?.reminder)
        updateRoom(roomId) { it.copy(unread = unread, reminder = reminder) }
    }

    override suspend fun clearChat(roomId: String): Result<Unit> = mutate {
        val seq = lastSeq(roomId)
        client.clearChat(roomId, seq)
        updateRoom(roomId) { room ->
            room.copy(messages = room.messages.filter { it.seq > seq }, hasEarlier = false, clearedThrough = seq, unread = false, reminder = null)
        }
    }

    override suspend fun setBlocked(userId: String, blocked: Boolean): Result<Unit> = mutate {
        client.setBlocked(userId, blocked)
        _state.update { current ->
            if (blocked) current?.copy(friends = current.friends.filterNot { it.id == userId })
            else current?.copy(blocked = current.blocked.filterNot { it.id == userId })
        }
    }

    override suspend fun setProfile(
        name: String?,
        username: String?,
        birthday: String?,
        avatarJpeg: ByteArray?,
    ): Result<UserProfile> = mutate {
        val updated = client.setProfile(name, username, birthday, avatarJpeg)
        _me.value = updated
        _needsProfile.value = false
        updated
    }

    override suspend fun setBio(bio: String): Result<List<UserMention>> = mutate { client.setBio(bio) }

    override suspend fun setPrivacy(
        age: String?,
        bio: String?,
        friendCount: String?,
        messages: String?,
    ): Result<ProfilePrivacy> = mutate {
        client.setPrivacy(age, bio, friendCount, messages)
            .also { saved -> _state.update { it?.copy(profilePrivacy = saved) } }
    }

    override suspend fun setChatActivity(typing: Boolean?, receipts: Boolean?): Result<ChatActivity> = mutate {
        client.setChatActivity(typing, receipts).also { saved -> _state.update { it?.copy(chatActivity = saved) } }
    }

    override suspend fun setBlastsMuted(muted: Boolean): Result<Boolean> = mutate {
        client.setBlastsMuted(muted)
            .also { saved -> _state.update { it?.copy(blast = (it.blast ?: BlastStatus()).copy(muted = saved)) } }
    }

    override suspend fun createRoom(members: List<String>): Result<String> = mutate { client.createRoom(members) }

    override suspend fun previewGroup(link: String): Result<GroupPreview> = apiCall { client.previewGroup(link) }

    override suspend fun joinGroup(link: String): Result<String?> {
        val before = _state.value?.rooms.orEmpty().mapTo(HashSet()) { it.id }
        return mutate { client.joinGroup(link) }.map { id ->
            id ?: _state.value?.rooms.orEmpty().singleOrNull { it.group != null && it.id !in before }?.id
        }
    }

    override suspend fun groupInviteLink(roomId: String): Result<String> = apiCall {
        val invite = client.getGroupInvite(roomId)
        // The web address of a link isn't known when the server leaves it out; Apollo itself opens this form too.
        invite.link?.takeIf { groupInviteCode(it) != null } ?: "$GROUP_LINK_PREFIX${invite.code ?: error("This group has no link.")}"
    }

    override suspend fun setGroupAccess(roomId: String, access: GroupAccess): Result<Unit> =
        mutate { client.setGroupAccess(roomId, access, groupRevision(roomId)) }

    override suspend fun setGroupDetails(roomId: String, name: String?, photoJpeg: ByteArray?, removePhoto: Boolean): Result<Unit> =
        mutate { client.setGroupDetails(roomId, groupRevision(roomId), name, photoJpeg, removePhoto) }

    private fun groupRevision(roomId: String): Long =
        _state.value?.rooms?.firstOrNull { it.id == roomId }?.group?.revision ?: 0

    override suspend fun addToGroup(roomId: String, friendId: String): Result<Unit> = mutate { client.addToGroup(roomId, friendId) }

    override suspend fun leaveGroup(roomId: String): Result<Unit> = mutate {
        client.leaveGroup(roomId)
        _state.update { current -> current?.copy(rooms = current.rooms.filterNot { it.id == roomId }) }
    }

    override suspend fun setNote(text: String): Result<Note> = mutate { client.setNote(text) }

    override suspend fun deleteNote(noteId: String): Result<Unit> = mutate { client.deleteNote(noteId) }

    override suspend fun voteNote(noteId: String, vote: Int): Result<VoteNoteResponse> =
        mutate { client.voteNote(noteId, vote) }

    override suspend fun createStory(options: CreateStoryOptions): Result<CreateStoryResponse> =
        mutate { client.createStory(options) }

    override suspend fun reshareStory(story: Story, text: String, clientID: String): Result<CreateStoryResponse> =
        mutate { client.reshareStory(story.id, isPublic = story.public, text = text, clientID = clientID) }

    override suspend fun deleteStory(storyId: String): Result<Unit> = mutate { client.deleteStory(storyId) }

    override suspend fun setStoryAudience(storyId: String, public: Boolean): Result<Unit> =
        mutate { client.setStoryAudience(storyId, public) }

    override suspend fun setStoryPinned(storyId: String, pinned: Boolean): Result<Unit> =
        mutate { client.setStoryPinned(storyId, pinned) }

    override suspend fun getPollResults(storyId: String): Result<StoryPollReadResult> = apiCall {
        val result = client.getPollResults(storyId)
        _state.update { current ->
            current?.copy(stories = current.stories.map { story ->
                if (story.id != storyId) return@map story
                val poll = story.poll ?: return@map story
                story.copy(poll = poll.copy(closed = result.closed, choice = result.choice ?: poll.choice, counts = result.counts ?: poll.counts))
            })
        }
        result
    }

    override suspend fun votePoll(storyId: String, choice: Int): Result<StoryPollResult> = mutate {
        val result = client.votePoll(storyId, choice)
        _state.update { current ->
            current?.copy(stories = current.stories.map { story ->
                if (story.id != storyId) story
                else story.copy(poll = story.poll?.copy(closed = result.closed, choice = result.choice ?: choice, counts = result.counts))
            })
        }
        result
    }

    override suspend fun replyToStory(roomId: String, storyId: String, text: String, clientId: String): Result<Long?> =
        mutate { client.replyToStory(roomId, storyId, text, clientId) }

    override suspend fun getStory(storyId: String, messageSeq: Long?): Result<Story> = apiCall { client.getStoryDetail(storyId, messageSeq) }

    override fun markStoryViewed(storyId: String) {
        scope.launch {
            apiCall { client.markStoryViewed(storyId) }.onSuccess { count ->
                _state.update { current ->
                    current?.copy(stories = current.stories.map { if (it.id == storyId) it.copy(viewed = true, viewCount = count ?: it.viewCount) else it })
                }
            }
        }
    }

    override suspend fun getStoryViewers(storyId: String): Result<List<StoryViewer>> =
        apiCall { client.getStoryViewers(storyId) }

    override suspend fun getStoryRecipients(storyId: String, mode: StorySend): Result<StoryRecipients> =
        apiCall { client.getStoryRecipients(storyId, mode) }

    override suspend fun sendStory(storyId: String, mode: StorySend, people: List<String>): Result<StoryRecipients> =
        mutate { client.sendStory(storyId, mode, people) }

    override suspend fun revokeStoryInvite(storyId: String, person: String): Result<Unit> =
        mutate { client.revokeStoryInvite(storyId, person) }

    override suspend fun showStoryOnProfile(storyId: String, show: Boolean): Result<Unit> = mutate {
        client.showStoryOnProfile(storyId, show)
        _state.update { it?.copy(rooms = it.rooms.withInvitationAnswer(storyId, _me.value?.id, show)) }
    }

    override suspend fun getStoryMedia(storyId: String, thumbnailOnly: Boolean): Result<StoryMedia> = apiCall {
        client.getStoryMedia(storyId, GetStoryMediaOptions(thumbnailOnly = thumbnailOnly))
    }

    override suspend fun getProfile(userId: String): Result<ProfileDetailResponse> =
        apiCall { client.getProfile(userId) }

    override suspend fun findUser(username: String): Result<UserProfile> = apiCall { client.findUser(username) }

    override suspend fun discoverUsers(query: String?, cursor: String?): Result<DiscoverResponse> =
        apiCall { client.discoverUsers(query, cursor) }

    override suspend fun addFriend(userId: String): Result<Unit> = mutate { client.addFriend(userId) }

    override suspend fun acceptFriend(userId: String): Result<Unit> = mutate { client.acceptFriend(userId) }

    override suspend fun declineFriend(userId: String): Result<Unit> = mutate { client.declineFriend(userId) }

    override suspend fun cancelFriend(userId: String): Result<Unit> = mutate { client.cancelFriend(userId) }

    override suspend fun listNotifications(
        newFirst: Boolean?,
        before: String?,
        skip: JsonElement?,
    ): Result<NotificationsHistoryResponse> = apiCall { client.listNotifications(newFirst, before, skip) }

    override suspend fun createEvent(o: CreateEventOptions): Result<String> = mutate { client.createEvent(o) }

    override suspend fun rsvpEvent(
        eventId: String,
        going: Boolean,
        revision: Long?,
        invitees: List<String>?,
    ): Result<Unit> = mutate { client.rsvpEvent(eventId, going, revision, invitees) }

    override suspend fun cancelEvent(eventId: String, revision: Long?): Result<Unit> =
        mutate { client.cancelEvent(eventId, revision) }

    override suspend fun editEvent(o: EditEventOptions): Result<Unit> =
        mutate { client.editEvent(o) }

    override suspend fun setNotificationRead(id: Long, read: Boolean): Result<Unit> =
        mutate { client.setNotificationRead(id, read) }

    /** Apollo only takes one at a time. Carries on when the screen that asked is closed, and syncs once at the end. */
    override suspend fun markNotificationsRead(ids: List<Long>): Result<Unit> {
        if (ids.isEmpty()) return Result.success(Unit)
        return scope.async {
            val results = ids.map { id -> apiCall { client.setNotificationRead(id, true) } }
            if (results.any { it.isSuccess }) refreshSoon()
            results.firstOrNull { it.isFailure } ?: Result.success(Unit)
        }.await()
    }

    override suspend fun markNotificationOpened(id: Long): Result<Unit> =
        apiCall { client.markNotificationOpened(id) }

    override suspend fun clearNotifications(through: Long): Result<Unit> =
        mutate { client.clearNotifications(through) }

    override suspend fun voteStory(storyId: String, vote: Int): Result<Unit> =
        mutate { client.voteStory(storyId, vote) }

    override suspend fun reportMessage(seq: Long, reason: String): Result<Unit> =
        apiCall { client.reportMessage(seq, reason) }

    override suspend fun reportStory(storyId: String, reason: String): Result<Unit> =
        apiCall { client.reportStory(storyId, reason) }

    override suspend fun reportProfile(userId: String, reason: String): Result<Unit> =
        apiCall { client.reportProfile(userId, reason) }

    override suspend fun reportEvent(eventId: String, reason: String): Result<Unit> =
        apiCall { client.reportEvent(eventId, reason) }

    override suspend fun getMessagePhoto(seq: Long): Result<MessagePhoto> =
        apiCall { client.getMessagePhoto(seq) }

    override suspend fun openViewOncePhoto(seq: Long): Result<MessagePhoto> =
        apiCall { client.openViewOncePhoto(seq).also { updateMessage(seq) { it.copy(opened = true) } } }

    override suspend fun sendDeliveryReceipts(messageSeqs: List<Long>): Result<Unit> =
        sendOnce(messageSeqs, deliveryReceipts) { client.sendDeliveryReceipts(it) }

    override suspend fun sendReadReceipts(roomId: String, messageSeqs: List<Long>): Result<Unit> =
        sendOnce(messageSeqs, readReceipts) { client.sendReadReceipts(roomId, it) }

    private suspend fun sendOnce(seqs: List<Long>, sent: MutableSet<Long>, send: suspend (List<Long>) -> Unit): Result<Unit> {
        val new = seqs.filterNot { it in sent }
        if (new.isEmpty()) return Result.success(Unit)
        return apiCall { send(new) }.onSuccess { sent.addAll(new) }
    }

    override suspend fun removeFriend(userId: String): Result<Unit> =
        mutate { client.removeFriend(userId) }

    override suspend fun sendBlast(text: String, recipientIds: List<String>, id: String): Result<Unit> =
        mutate { client.sendBlast(text, recipientIds, id) }

    override suspend fun browseMusic(): Result<JsonObject> =
        apiCall { client.browseMusic() }

    override suspend fun getMusicPreview(clipId: String): Result<JsonObject> =
        apiCall { client.getMusicPreview(clipId) }

    override suspend fun fetchMusicClip(clipId: String): Result<JsonObject> =
        apiCall { client.fetchMusicClip(clipId) }

    override suspend fun getPhoneStatus(): Result<PhoneStatus> =
        apiCall { client.getPhoneStatus() }

    override suspend fun startPhoneVerification(number: String): Result<Unit> =
        apiCall { client.startPhoneVerification(number) }

    override suspend fun checkPhoneVerification(number: String, code: String): Result<Unit> =
        apiCall { client.checkPhoneVerification(number, code) }

    override suspend fun matchPhoneHashes(hashes: List<String>): Result<PhoneMatchResponse> =
        apiCall { client.matchPhoneHashes(hashes) }

    override suspend fun removePhoneNumber(): Result<Unit> =
        apiCall { client.removePhoneNumber() }

    override suspend fun logout(): Result<Unit> =
        apiCall { client.logout() }

    override suspend fun deleteAccount(): Result<Unit> =
        apiCall { client.deleteAccount() }

    override suspend fun searchGifs(query: String, apiKey: String?, limit: Int): Result<List<GifItem>> =
        apiCall { searchApolloGifs(query = query, apiKey = apiKey, limit = limit) }

    companion object {
        const val ROOM_POLL_MS = 3_000L
        const val IDLE_POLL_MS = 10_000L
        const val MAX_BACKOFF_MS = 60_000L
        private const val REFRESH_WAIT_MS = 2_500L
        private const val WAITS_BEHIND = "Waiting for the one before it"
        private const val RESUME_WITHIN_S = 24 * 60 * 60L
    }
}
