package dev.blahaj.apollo.ui.events

import dev.blahaj.apollo.client.ApolloJson
import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.goingStatus
import dev.blahaj.apollo.ui.settings.W5_NOW
import dev.blahaj.apollo.ui.settings.w5Repo
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventsLogicTest {
    @Test
    fun calendarGridStartsOnLocaleFirstWeekday() {
        assertEquals(DayOfWeek.SUNDAY, firstDayOfWeek(Locale.US))
        assertEquals(DayOfWeek.MONDAY, firstDayOfWeek(Locale.UK))
        assertEquals(DayOfWeek.FRIDAY, LocalDate.of(2027, 1, 1).dayOfWeek)

        val sundayFirst = monthWeeks(2027, 1, DayOfWeek.SUNDAY)
        assertTrue(sundayFirst.all { it.size == 7 })
        assertNull(sundayFirst[0][0])
        assertNull(sundayFirst[0][4])
        assertEquals(LocalDate.of(2027, 1, 1), sundayFirst[0][5])
        assertEquals(LocalDate.of(2027, 1, 31), sundayFirst.flatMap { it }.last { it != null })

        val mondayFirst = monthWeeks(2027, 1, DayOfWeek.MONDAY)
        assertTrue(mondayFirst.all { it.size == 7 })
        assertEquals(4, mondayFirst[0].indexOf(LocalDate.of(2027, 1, 1)))
        assertNull(mondayFirst[0][0])
    }

    @Test
    fun datePickerUtcMillisConvertsWithoutZoneShift() {
        val losAngeles = ZoneId.of("America/Los_Angeles")
        val date = LocalDate.of(2002, 12, 4)
        val millis = datePickerUtcMillis(date)
        assertEquals(Instant.parse("2002-12-04T00:00:00Z").toEpochMilli(), millis)
        assertEquals(date, localDateFromPickerUtcMillis(millis))
        // Same instant is still Dec 3 in a negative-offset zone: proves the UTC round trip matters.
        assertEquals(LocalDate.of(2002, 12, 3), Instant.ofEpochMilli(millis).atZone(losAngeles).toLocalDate())
        assertEquals(
            Instant.parse("2002-12-05T03:00:00Z").epochSecond,
            epochSecondsFor(date, 19, 0, losAngeles),
        )
    }

    @Test
    fun nextFullHourRoundsUp() {
        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2027-01-15T08:12:30Z").epochSecond
        val next = nextFullHour(now, zone)
        assertEquals("2027-01-15T09:00", next.toString())
    }

    @Test
    fun newEventValidation() {
        val now = W5_NOW
        val future = now + 3600
        val past = now - 60

        val empty = validateNewEvent("", "", future, now)
        assertTrue(empty is NewEventCheck.Invalid)
        empty as NewEventCheck.Invalid
        assertNotNull(empty.nameError)
        assertNotNull(empty.placeError)
        assertNull(empty.dateError)
        assertEquals("Add an event name and a place.", missingEventHelper("", ""))

        val noPlace = validateNewEvent("Pottery", " ", future, now) as NewEventCheck.Invalid
        assertNull(noPlace.nameError)
        assertEquals("Add a place.", noPlace.placeError)
        assertEquals("Add a place.", missingEventHelper("Pottery", ""))

        val noName = validateNewEvent(" ", "Hall", future, now) as NewEventCheck.Invalid
        assertEquals("Add an event name.", noName.nameError)
        assertEquals("Add an event name.", missingEventHelper("", "Hall"))

        val pastDate = validateNewEvent("Pottery", "Hall", past, now) as NewEventCheck.Invalid
        assertEquals("Pick a time in the future.", pastDate.dateError)
        assertNull(pastDate.nameError)

        assertEquals(NewEventCheck.Valid, validateNewEvent("Pottery", "Hall", future, now))
        assertNull(missingEventHelper("Pottery", "Hall"))
    }

    @Test
    fun splitEventsAndStatus() {
        val repo = w5Repo()
        val events = repo.state.value!!.events
        val meId = repo.me.value!!.id
        val sections = splitEvents(events, meId)
        assertTrue(sections.plans.any { it.id == "event-1" }) // going
        assertTrue(sections.plans.any { it.id == "event-6" }) // hosting
        assertTrue(sections.plans.any { it.id == "event-2" }) // invited
        assertEquals(EventStatus.Hosting, eventStatus(events.first { it.id == "event-6" }, meId))
        assertEquals(EventStatus.Going, eventStatus(events.first { it.id == "event-1" }, meId))
        assertEquals(EventStatus.Invited, eventStatus(events.first { it.id == "event-2" }, meId))
        assertTrue(sections.plans.map { it.id }.toSet().intersect(sections.discover.map { it.id }.toSet()).isEmpty())
    }

    @Test
    fun calendarDayLabelAnnouncesCounts() {
        val repo = w5Repo()
        val events = repo.state.value!!.events
        val day = Instant.ofEpochSecond(W5_NOW + 8 * 3600).atZone(ZoneId.of("UTC")).toLocalDate()
        val label = calendarDayLabel(day, eventsOnDate(events, day, ZoneId.of("UTC")), "user-me", selected = true)
        assertTrue(label.startsWith("Friday 15 January"))
        assertTrue(label.contains("1 event"))
        assertTrue(label.contains("you're going to 1"))
        assertTrue(label.endsWith(", selected"))
    }

    @Test
    fun geoLinksOnlyForPlaces() {
        assertNotNull(geoUri("Southbank", 51.5, -0.1))
        assertNotNull(geoUri("Corner library", null, null))
        assertNull(geoUri("voice chat", null, null))
        assertFalse(isPlaceLink("voice chat", null, null))
        assertTrue(isPlaceLink("voice chat", 51.5, -0.1))
    }

    @Test
    fun rsvpRollsBackOnFailure() = runTest {
        val repo = w5Repo()
        val calls = mutableListOf<String>()
        val result = rsvpWithRollback(
            repo = repo,
            eventId = "event-1",
            going = false,
            revision = 1,
            onApply = { calls += "apply" },
            onRollback = { calls += "rollback" },
        )
        assertTrue(result.isSuccess)
        assertEquals(listOf("apply"), calls)

        val failing = object : ApolloRepository by repo {
            override suspend fun rsvpEvent(
                eventId: String,
                going: Boolean,
                revision: Long?,
                invitees: List<String>?,
            ): Result<Unit> = Result.failure(IllegalStateException("Event changed. Refresh and try again."))
        }
        val failedCalls = mutableListOf<String>()
        val failed = rsvpWithRollback(
            repo = failing,
            eventId = "event-1",
            going = false,
            revision = 1,
            onApply = { failedCalls += "apply" },
            onRollback = { failedCalls += "rollback" },
        )
        assertTrue(failed.isFailure)
        assertEquals(listOf("apply", "rollback"), failedCalls)
    }

    private fun stateStyleEvent(
        id: String = "event-state",
        going: Int = 3,
        host: String = "u-host",
        attendees: List<String> = listOf("u-host", "u-me"),
    ): MeetupEvent {
        val attendeeJson = attendees.joinToString(",") { "\"$it\"" }
        val json = """{"id":"$id","title":"Picnic","location":"Park","date":1800003600,"going":$going,"host":"$host","attendees":[$attendeeJson],"visibility":"public"}"""
        return ApolloJson.decodeFromString(MeetupEvent.serializer(), json)
    }

    @Test
    fun stateStyleEventsDeriveGoingFromAttendees() {
        val goingEvent = stateStyleEvent(going = 3, attendees = listOf("u-host", "u-me"))
        assertNull(goingEvent.going.me)
        assertEquals(true, goingEvent.goingStatus("u-me"))
        assertTrue(isGoing(goingEvent, "u-me"))
        assertEquals(EventStatus.Going, eventStatus(goingEvent, "u-me"))
        assertEquals(0, rsvpSelectedIndex(rsvpStatus(goingEvent, "u-me")))
        assertEquals(false, rsvpRequestFor(rsvpStatus(goingEvent, "u-me"), 1))
        assertNull(rsvpRequestFor(rsvpStatus(goingEvent, "u-me"), 0))

        // Host inviting a friend keeps their own attendance even when going.me is null.
        val hostEvent = stateStyleEvent(going = 3, host = "u-host", attendees = listOf("u-host", "u-me"))
        assertEquals(true, inviteGoing(hostEvent, "u-host"))
        val hostNotListed = stateStyleEvent(going = 1, host = "u-host", attendees = emptyList())
        assertNull(rsvpStatus(hostNotListed, "u-host"))
        assertEquals(true, inviteGoing(hostNotListed, "u-host"))

        // Undecided user: neither button selected; either choice sends a value.
        val undecided = stateStyleEvent(going = 2, attendees = listOf("u-host"))
        assertNull(rsvpStatus(undecided, "u-me"))
        assertEquals(-1, rsvpSelectedIndex(rsvpStatus(undecided, "u-me")))
        assertEquals(true, rsvpRequestFor(rsvpStatus(undecided, "u-me"), 0))
        assertEquals(false, rsvpRequestFor(rsvpStatus(undecided, "u-me"), 1))
    }

    private class EventCreateRecorder(
        base: ApolloRepository,
        val calls: MutableList<CreateEventOptions> = mutableListOf(),
        val respond: suspend (Int) -> Result<String> = { Result.success("event-new") },
    ) : ApolloRepository by base {
        override suspend fun createEvent(o: CreateEventOptions): Result<String> {
            calls += o
            return respond(calls.size - 1)
        }
    }

    @Test
    fun newEventSubmitterReusesClientIdAndReadsLatestForm() = runTest {
        val repo = EventCreateRecorder(
            w5Repo(),
            respond = { index ->
                if (index == 0) Result.failure(IllegalStateException("timeout"))
                else Result.success("event-new")
            },
        )
        val submitter = NewEventSubmitter("client-1")
        val firstForm = NewEventForm(
            title = "Picnic",
            location = "Park",
            dateEpochDay = LocalDate.of(2027, 1, 20).toEpochDay(),
            hour = 19,
            minute = 0,
        )
        val first = submitter.submit(repo, firstForm, null)
        assertTrue(first!!.isFailure)
        val retryForm = firstForm.copy(
            title = "Picnic 2",
            dateEpochDay = LocalDate.of(2027, 1, 21).toEpochDay(),
            hour = 20,
            minute = 30,
        )
        val second = submitter.submit(repo, retryForm, "photo-base64")
        assertTrue(second!!.isSuccess)
        assertEquals(2, repo.calls.size)
        assertNotNull(repo.calls[0].clientID)
        assertEquals(repo.calls[0].clientID, repo.calls[1].clientID)
        assertEquals("client-1", repo.calls[0].clientID)
        assertEquals("Picnic", repo.calls[0].title)
        assertEquals("Picnic 2", repo.calls[1].title)
        assertEquals(
            epochSecondsFor(LocalDate.of(2027, 1, 21), 20, 30),
            repo.calls[1].date,
        )
        assertEquals("photo-base64", repo.calls[1].photo)
        assertNotEquals(NewEventSubmitter("client-2").clientId, submitter.clientId)
    }

    @Test
    fun newEventSubmitterBlocksOverlappingSubmit() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repo = EventCreateRecorder(
            w5Repo(),
            respond = { gate.await(); Result.success("event-new") },
        )
        val submitter = NewEventSubmitter("client-1")
        val form = NewEventForm(
            title = "Picnic",
            location = "Park",
            dateEpochDay = LocalDate.of(2027, 1, 20).toEpochDay(),
            hour = 19,
        )
        val first = async { submitter.submit(repo, form, null) }
        runCurrent()
        assertEquals(1, repo.calls.size)
        assertTrue(submitter.inFlight)
        assertNull(submitter.submit(repo, form.copy(title = "Second"), null))
        assertEquals(1, repo.calls.size)
        gate.complete(Unit)
        assertTrue(first.await()!!.isSuccess)
        assertFalse(submitter.inFlight)
        assertEquals(1, repo.calls.size)
    }

    @Test
    fun aLostReplyDoesNotCreateASecondEvent() = runTest {
        val base = w5Repo()
        val repo = object : ApolloRepository by base {
            var creates = 0
            override suspend fun createEvent(o: CreateEventOptions): Result<String> {
                creates += 1
                base.createEvent(o).getOrThrow()
                return Result.failure(java.io.IOException("timeout"))
            }
        }
        val submitter = NewEventSubmitter("client-1")
        val form = NewEventForm(title = "Kite day", location = "Hill", dateEpochDay = LocalDate.of(2027, 1, 20).toEpochDay(), hour = 19)
        assertTrue(submitter.submit(repo, form, null)!!.isFailure)
        val id = submitter.submit(repo, form.copy(hour = 20), null)!!.getOrThrow()
        assertEquals(1, repo.creates)
        assertEquals("Kite day", repo.state.value!!.events.single { it.id == id }.title)
        assertTrue("the new hour is not in it, so the person must be told", submitter.olderVersion)
    }

    @Test
    fun aHostWhoWithdrewStaysWithdrawnWhenInviting() {
        assertFalse(inviteGoing(stateStyleEvent(going = 1, host = "u-host", attendees = listOf("u-me")), "u-host"))
    }

    @Test
    fun eventLocationJoinsAddressLinesWithCommas() {
        assertEquals(
            "12 Kingsland Rd, Hackney, London",
            eventLocationText("12 Kingsland Rd\nHackney\r\nLondon"),
        )
        assertEquals("Theo's flat", eventLocationText("  Theo's flat  "))
        assertNull(eventLocationText("  \n\n "))
        assertNull(eventLocationText(null))
    }
}
