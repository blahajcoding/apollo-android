package dev.blahaj.apollo.ui.events

import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.ApolloApiException
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.PersonRef
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.goingStatus
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

/** Server message for snackbars; falls back to the exception message. */
fun Throwable.serverText(): String =
    (this as? ApolloApiException)?.apiMessage?.takeIf { it.isNotBlank() }
        ?: message?.takeIf { it.isNotBlank() }
        ?: "Something went wrong"

/** Runs an optimistic update and rolls the UI back when the repository call fails. */
suspend fun <T> optimisticResult(
    onApply: () -> Unit = {},
    onRollback: () -> Unit,
    call: suspend () -> Result<T>,
): Result<T> {
    onApply()
    val result = call()
    if (result.isFailure) onRollback()
    return result
}

suspend fun rsvpWithRollback(
    repo: dev.blahaj.apollo.data.ApolloRepository,
    eventId: String,
    going: Boolean,
    revision: Long? = null,
    onApply: () -> Unit = {},
    onRollback: () -> Unit,
): Result<Unit> = optimisticResult(onApply, onRollback) { repo.rsvpEvent(eventId, going, revision) }

data class EventSections(
    val plans: List<MeetupEvent>,
    val discover: List<MeetupEvent>,
)

fun isHost(event: MeetupEvent, meId: String?): Boolean = meId != null && event.host?.id == meId

fun isGoing(event: MeetupEvent, meId: String?): Boolean = event.goingStatus(meId) == true

/** "Your plans" = going, hosting or invited. Everything else is "Discover". */
fun splitEvents(events: List<MeetupEvent>, meId: String?): EventSections {
    val sorted = events.sortedBy { it.date.epochSeconds }
    val (plans, discover) = sorted.partition { event ->
        isHost(event, meId) || isGoing(event, meId) || event.invited == true
    }
    return EventSections(plans, discover)
}

enum class EventStatus { Going, Hosting, Invited }

fun eventStatus(event: MeetupEvent, meId: String?): EventStatus? = when {
    isHost(event, meId) -> EventStatus.Hosting
    isGoing(event, meId) -> EventStatus.Going
    event.invited == true -> EventStatus.Invited
    else -> null
}

/** Tri-state RSVP for the detail card: true going, false not going, null undecided. */
fun rsvpStatus(event: MeetupEvent, meId: String?, pending: Boolean? = null): Boolean? =
    pending ?: event.goingStatus(meId)

/** 0 = Going, 1 = Not going, -1 = neither (undecided). */
fun rsvpSelectedIndex(status: Boolean?): Int = when (status) {
    true -> 0
    false -> 1
    null -> -1
}

/** The RSVP to send when a connected-choice button is tapped; null means no change. */
fun rsvpRequestFor(status: Boolean?, index: Int): Boolean? {
    val want = when (index) {
        0 -> true
        1 -> false
        else -> return null
    }
    return if (want == status) null else want
}

/** Inviting keeps the host's own attendance even when /state only gives the attendee count. */
fun inviteGoing(event: MeetupEvent, meId: String?): Boolean =
    // A host is on the list from the start, so one who is missing from a real list has withdrawn.
    event.goingStatus(meId) ?: (isHost(event, meId) && event.attendees.isEmpty() && (event.going.count ?: 1) > 0)

/**
 * One create request per form: [clientId] is persisted by the screen so retries after a timeout
 * hit the same idempotency key, and only one request can be in flight at a time.
 */
class NewEventSubmitter(val clientId: String) {
    var inFlight: Boolean = false
        private set

    /** The create that succeeded was an earlier try whose reply got lost, and the form has changed since. */
    var olderVersion: Boolean = false
        private set
    private var failed: Pair<NewEventForm, Set<String>>? = null

    private fun hosted(repo: ApolloRepository): List<MeetupEvent> {
        val me = repo.me.value?.id
        return repo.state.value?.events.orEmpty().filter { isHost(it, me) }
    }

    suspend fun submit(
        repo: ApolloRepository,
        form: NewEventForm,
        photoBase64: String?,
    ): Result<String>? {
        if (inFlight) return null
        inFlight = true
        return try {
            failed?.let { (firstForm, knownIds) ->
                repo.refresh()
                val arrived = hosted(repo).firstOrNull { it.id !in knownIds && it.title == firstForm.title.trim() }
                if (arrived != null) {
                    olderVersion = firstForm != form
                    return Result.success(arrived.id)
                }
            }
            val knownIds = failed?.second ?: hosted(repo).mapTo(HashSet()) { it.id }
            val date = LocalDate.ofEpochDay(form.dateEpochDay)
            val epoch = epochSecondsFor(date, form.hour, form.minute)
            repo.createEvent(
                CreateEventOptions(
                    title = form.title.trim(),
                    location = form.location.trim(),
                    date = epoch,
                    visibility = form.visibility,
                    photo = photoBase64,
                    invitees = form.invitees.takeIf { it.isNotEmpty() },
                    clientID = clientId,
                ),
            ).onFailure { if (failed == null) failed = form to knownIds }
        } finally {
            inFlight = false
        }
    }
}

fun visibilityIcon(visibility: String?): Int = when (visibility) {
    "private" -> R.drawable.ic_lock
    "friends" -> R.drawable.ic_group
    else -> R.drawable.ic_public
}

fun visibilityLabel(visibility: String?): String = when (visibility) {
    "private" -> "Private"
    "friends" -> "Friends"
    else -> "Public"
}

/** First weekday for a locale: Sunday for US, Monday for UK/ISO. */
fun firstDayOfWeek(locale: Locale = Locale.getDefault()): DayOfWeek =
    WeekFields.of(locale).firstDayOfWeek

/** Weeks of the month, padded with nulls before day 1 and after the last day. */
fun monthWeeks(year: Int, month: Int, firstDay: DayOfWeek): List<List<LocalDate?>> {
    val first = LocalDate.of(year, month, 1)
    val length = YearMonth.of(year, month).lengthOfMonth()
    val leading = (first.dayOfWeek.value - firstDay.value + 7) % 7
    val cells = ArrayList<LocalDate?>(42)
    repeat(leading) { cells.add(null) }
    for (day in 1..length) cells.add(LocalDate.of(year, month, day))
    while (cells.size % 7 != 0) cells.add(null)
    return cells.chunked(7)
}

fun epochDayOf(date: LocalDate): Long = date.toEpochDay()

fun dateOfEpochDay(epochDay: Long): LocalDate = LocalDate.ofEpochDay(epochDay)

fun eventsOnDate(events: List<MeetupEvent>, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<MeetupEvent> =
    events.filter { Instant.ofEpochSecond(it.date.epochSeconds).atZone(zone).toLocalDate() == date }
        .sortedBy { it.date.epochSeconds }

private val COMPACT_DATE = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.UK)
private val SHORT_DAY = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.UK)
private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
private val MONTH_TITLE = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val DAY_LABEL = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

fun compactEventDate(time: ApolloTime, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochSecond(time.epochSeconds).atZone(zone).format(COMPACT_DATE)

fun eventTimeLabel(time: ApolloTime, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochSecond(time.epochSeconds).atZone(zone).format(TIME)

fun shortDayLabel(date: LocalDate): String = date.format(SHORT_DAY)

fun monthTitle(year: Int, month: Int): String = YearMonth.of(year, month).format(MONTH_TITLE)

fun calendarDayLabel(date: LocalDate, events: List<MeetupEvent>, meId: String?, selected: Boolean): String {
    val count = events.size
    val going = events.count { isGoing(it, meId) || isHost(it, meId) }
    val eventWord = if (count == 1) "event" else "events"
    return buildString {
        append(date.format(DAY_LABEL))
        append(", ")
        append("$count $eventWord")
        if (going > 0) append(", you're going to $going")
        if (selected) append(", selected")
    }
}

/** Addresses may arrive with line breaks; join lines with ", " so single-line labels don't stop early. */
fun eventLocationText(location: String?): String? {
    val lines = location
        ?.split(Regex("\\r\\n|\\r|\\n"))
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()
    return lines.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

/** Places with coordinates, or free-text venues, open in Maps; chat-like locations stay plain text. */
private val CHAT_LOCATION = Regex("(?i)voice chat|video chat|online|call|discord|zoom")

fun isPlaceLink(location: String?, latitude: Double?, longitude: Double?): Boolean {
    if (latitude != null && longitude != null) return true
    val text = location?.trim().orEmpty()
    if (text.isEmpty()) return false
    return !CHAT_LOCATION.containsMatchIn(text)
}

fun encodeGeoQuery(text: String): String =
    java.net.URLEncoder.encode(text, Charsets.UTF_8.name()).replace("+", "%20")

fun geoUri(location: String?, latitude: Double?, longitude: Double?): String? {
    if (!isPlaceLink(location, latitude, longitude)) return null
    return if (latitude != null && longitude != null) {
        "geo:$latitude,$longitude?q=$latitude,$longitude"
    } else {
        "geo:0,0?q=${encodeGeoQuery(location?.trim().orEmpty())}"
    }
}

val VISIBILITY_OPTIONS = listOf("private", "friends", "public")

fun visibilityHelper(visibility: String): String = when (visibility) {
    "private" -> "Only people you invite can see this."
    "public" -> "Anyone on Apollo can see this."
    else -> "Your friends can see this."
}

/** Bottom helper listing what is still missing before an event can be created. */
fun missingEventHelper(title: String, location: String): String? {
    val missingTitle = title.isBlank()
    val missingPlace = location.isBlank()
    return when {
        missingTitle && missingPlace -> "Add an event name and a place."
        missingTitle -> "Add an event name."
        missingPlace -> "Add a place."
        else -> null
    }
}

sealed interface NewEventCheck {
    data object Valid : NewEventCheck
    data class Invalid(
        val nameError: String? = null,
        val placeError: String? = null,
        val dateError: String? = null,
    ) : NewEventCheck
}

fun validateNewEvent(title: String, location: String, dateEpochSeconds: Long, nowSeconds: Long): NewEventCheck {
    if (title.isBlank() || location.isBlank()) {
        return NewEventCheck.Invalid(
            nameError = if (title.isBlank()) "Add an event name." else null,
            placeError = if (location.isBlank()) "Add a place." else null,
        )
    }
    if (dateEpochSeconds <= nowSeconds) return NewEventCheck.Invalid(dateError = "Pick a time in the future.")
    return NewEventCheck.Valid
}

/** Resolves attendee refs against friends/host; unknown ids get a "Guest" placeholder. */
data class Guest(val id: String?, val profile: dev.blahaj.apollo.client.UserProfile?, val isHost: Boolean)

fun resolveGuests(
    event: MeetupEvent,
    friends: List<dev.blahaj.apollo.client.UserProfile>,
    meId: String?,
    me: dev.blahaj.apollo.client.UserProfile?,
): List<Guest> {
    val hostId = event.host?.id
    val source: List<PersonRef> = if (event.attendees.isNotEmpty()) event.attendees else listOfNotNull(event.host)
    return source.map { ref ->
        val profile = when (ref.id) {
            meId -> me ?: ref.profile
            hostId -> event.host?.profile ?: ref.profile ?: friends.firstOrNull { it.id == ref.id }
            else -> ref.profile ?: friends.firstOrNull { it.id == ref.id }
        }
        Guest(ref.id, profile, isHost = ref.id == hostId)
    }
}
