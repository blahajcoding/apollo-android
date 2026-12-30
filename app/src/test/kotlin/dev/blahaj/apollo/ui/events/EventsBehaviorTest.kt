package dev.blahaj.apollo.ui.events

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloJson
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.CreateEventOptions
import dev.blahaj.apollo.client.MeetupEvent
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.settings.W5Providers
import dev.blahaj.apollo.ui.settings.rememberW5Snackbar
import dev.blahaj.apollo.ui.settings.w5Repo
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventsBehaviorTest : ScreenshotTest() {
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
    fun goingUserOnStateStyleEventCanWithdraw() {
        val event = stateStyleEvent(going = 3, attendees = listOf("u-host", "u-me"))
        val calls = mutableListOf<Boolean>()
        compose.setContent {
            W5Providers(w5Repo()) {
                EventDetailContent(
                    state = EventDetailUiState(
                        event = event,
                        me = UserProfile("u-me", "Me", "me"),
                    ),
                    onRsvp = { calls += it },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Going").performClick()
        compose.onNodeWithText("Change your RSVP?").assertExists()
        assertEquals("asks before withdrawing", emptyList<Boolean>(), calls)
        compose.onNodeWithText("Not now").performClick()
        compose.onNodeWithText("Change your RSVP?").assertDoesNotExist()
        assertEquals(emptyList<Boolean>(), calls)
        compose.onNodeWithText("Going").performClick()
        compose.onNodeWithText("Cancel RSVP").performClick()
        compose.waitForIdle()
        assertEquals(listOf(false), calls)
    }

    @Test
    fun onlyTheHostIsOfferedEditAndCancel() {
        val event = stateStyleEvent(host = "u-host")
        compose.setContent {
            W5Providers(w5Repo()) {
                EventDetailContent(
                    state = EventDetailUiState(
                        event = event,
                        me = UserProfile("u-me", "Me", "me"),
                    ),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Share").assertExists()
        compose.onNodeWithText("Edit").assertDoesNotExist()
        compose.onNodeWithText("Cancel event").assertDoesNotExist()
    }

    @Test
    fun hostIsOfferedEditAndCancel() {
        val event = stateStyleEvent(host = "u-host")
        var edited = false
        compose.setContent {
            W5Providers(w5Repo()) {
                EventDetailContent(
                    state = EventDetailUiState(
                        event = event,
                        me = UserProfile("u-host", "Host", "host"),
                    ),
                    onEdit = { edited = true },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Cancel event").assertExists()
        compose.onNodeWithText("Edit").performClick()
        compose.waitForIdle()
        assertTrue(edited)
    }

    @Test
    fun undecidedUserCanSayTheyreGoing() {
        val event = stateStyleEvent(going = 2, attendees = listOf("u-host"))
        val calls = mutableListOf<Boolean>()
        compose.setContent {
            W5Providers(w5Repo()) {
                EventDetailContent(
                    state = EventDetailUiState(
                        event = event,
                        me = UserProfile("u-me", "Me", "me"),
                    ),
                    onRsvp = { calls += it },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Change RSVP").assertDoesNotExist()
        compose.onNodeWithText("I'm going").performClick()
        compose.waitForIdle()
        assertEquals(listOf(true), calls)
    }

    private data class RsvpCall(val eventId: String, val going: Boolean, val invitees: List<String>?)

    private class StaticStateRepo(
        private val base: DemoApolloRepository,
        customState: AppState,
        customMe: UserProfile,
    ) : ApolloRepository by base {
        override val state: StateFlow<AppState?> = MutableStateFlow(customState)
        override val me: StateFlow<UserProfile?> = MutableStateFlow(customMe)
        val rsvpCalls = mutableListOf<RsvpCall>()

        override suspend fun rsvpEvent(
            eventId: String,
            going: Boolean,
            revision: Long?,
            invitees: List<String>?,
        ): Result<Unit> {
            rsvpCalls += RsvpCall(eventId, going, invitees)
            return Result.success(Unit)
        }
    }

    @Test
    fun hostInvitingFriendKeepsHostAttendance() {
        val base = w5Repo()
        val me = UserProfile("u-host", "Host", "host")
        val friend = UserProfile("u-friend", "Mina Okafor", "minao")
        val hostEvent = stateStyleEvent(id = "event-state", going = 2, host = "u-host", attendees = listOf("u-host"))
        val state = base.state.value!!.copy(events = listOf(hostEvent), friends = listOf(friend))
        val repo = StaticStateRepo(base, state, me)
        compose.setContent {
            W5Providers(repo) { EventDetailScreen("event-state") }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Invite people").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Mina Okafor").performClick()
        compose.onNodeWithText("Invite").performClick()
        compose.waitUntil(5000) { repo.rsvpCalls.isNotEmpty() }
        val call = repo.rsvpCalls.single()
        assertEquals("event-state", call.eventId)
        assertEquals(true, call.going)
        assertEquals(listOf("u-friend"), call.invitees)
    }

    @Test
    fun newEventSystemBackAsksBeforeDiscard() {
        val friends = w5Repo().state.value!!.friends
        val initial = NewEventForm(
            dateEpochDay = LocalDate.of(2027, 1, 20).toEpochDay(),
            hour = 19,
        )
        val dirty = initial.copy(title = "Picnic")
        compose.setContent {
            W5Providers(w5Repo()) {
                NewEventContent(
                    state = NewEventUiState(friends = friends),
                    form = dirty,
                    onFormChange = {},
                    initialForm = initial,
                )
            }
        }
        compose.waitForIdle()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Discard event?").assertExists()
    }

    private class FailRsvpRepo(base: ApolloRepository) : ApolloRepository by base {
        var count = 0

        override suspend fun rsvpEvent(
            eventId: String,
            going: Boolean,
            revision: Long?,
            invitees: List<String>?,
        ): Result<Unit> {
            count++
            return Result.failure(IllegalStateException("Fail $count"))
        }
    }

    @Test
    fun rsvpRetryShowsSecondFailure() {
        val repo = FailRsvpRepo(w5Repo())
        compose.setContent {
            val snack = rememberW5Snackbar()
            W5Providers(repo, snackbar = snack.snackbar) {
                EventDetailScreen("event-1")
            }
            // Keep hostState reachable for assertions through this holder.
            SnackbarHolder.host = snack.hostState
            SnackbarHolder.snackbar = snack.snackbar
        }
        compose.waitForIdle()
        compose.onNodeWithText("Going").performClick()
        compose.onNodeWithText("Cancel RSVP").performClick()
        compose.waitUntil(5000) { SnackbarHolder.host?.currentSnackbarData?.visuals?.message == "Fail 1" }
        assertEquals("Retry", SnackbarHolder.host?.currentSnackbarData?.visuals?.actionLabel)
        compose.runOnIdle { SnackbarHolder.host?.currentSnackbarData?.performAction() }
        compose.waitUntil(5000) { SnackbarHolder.host?.currentSnackbarData?.visuals?.message == "Fail 2" }
        assertTrue(repo.count >= 2)
    }

    private class CreateRetryRepo(base: ApolloRepository) : ApolloRepository by base {
        val calls = mutableListOf<CreateEventOptions>()

        override suspend fun createEvent(o: CreateEventOptions): Result<String> {
            calls += o
            return if (calls.size == 1) Result.failure(IllegalStateException("Timeout")) else Result.success("event-new")
        }
    }

    @Test
    fun newEventRetryReusesClientIdAndSubmitsLatestForm() {
        val repo = CreateRetryRepo(w5Repo())
        compose.setContent {
            val snack = rememberW5Snackbar()
            W5Providers(repo, snackbar = snack.snackbar) {
                NewEventScreen()
            }
            SnackbarHolder.host = snack.hostState
            SnackbarHolder.snackbar = snack.snackbar
        }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("Picnic")
        compose.onNodeWithText("Choose a place").performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasSetTextAction()).get(1).performTextInput("Park")
        compose.onNodeWithText("Use 'Park'").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Create event").performClick()
        compose.waitUntil(5000) { repo.calls.size == 1 }
        compose.waitUntil(5000) { SnackbarHolder.host?.currentSnackbarData?.visuals?.message == "Timeout" }
        compose.onNode(hasSetTextAction()).performTextReplacement("Picnic 2")
        compose.runOnIdle { SnackbarHolder.host?.currentSnackbarData?.performAction() }
        compose.waitUntil(5000) { repo.calls.size == 2 }
        assertTrue(repo.calls[0].clientID != null)
        assertEquals(repo.calls[0].clientID, repo.calls[1].clientID)
        assertEquals("Picnic 2", repo.calls[1].title)
        assertEquals("Park", repo.calls[1].location)
    }

    @Test
    fun eventCardLocationReplacesLineBreaksWithCommas() {
        val event = ApolloJson.decodeFromString(
            MeetupEvent.serializer(),
            """{"id":"e-lines","title":"Picnic","location":"12 Kingsland Rd\nHackney, London","date":1800003600,"going":1,"visibility":"public"}""",
        )
        compose.setContent {
            W5Providers(w5Repo()) {
                EventCard(event = event, meId = null)
            }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("12 Kingsland Rd, Hackney, London", substring = true).assertExists()
    }
}

/** One hostState reference shared with assertions after setContent. */
internal object SnackbarHolder {
    var host: androidx.compose.material3.SnackbarHostState? = null
    var snackbar: dev.blahaj.apollo.ui.AppSnackbar? = null
}
