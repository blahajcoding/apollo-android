package dev.blahaj.apollo.ui.events

import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.settings.W5Providers
import dev.blahaj.apollo.ui.settings.w5Repo
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Test

class EventsShotsTest : ScreenshotTest() {
    private fun eventsState(repo: DemoApolloRepository): EventsUiState {
        val state = repo.state.value!!
        return EventsUiState(
            events = state.events,
            meId = repo.me.value!!.id,
            isDemo = true,
        )
    }

    private fun detailState(repo: DemoApolloRepository, id: String): EventDetailUiState {
        val state = repo.state.value!!
        return EventDetailUiState(
            event = state.events.first { it.id == id },
            me = repo.me.value,
            friends = state.friends,
            isDemo = true,
        )
    }

    @Test
    fun events() = shot("events") {
        val repo = w5Repo()
        W5Providers(repo) {
            EventsContent(state = eventsState(repo), onEvent = {}, onCalendar = {}, onNewEvent = {})
        }
    }

    @Test
    fun eventsEmpty() = shot("events_empty") {
        val repo = w5Repo()
        W5Providers(repo) {
            EventsContent(state = EventsUiState(meId = "user-me", isDemo = true))
        }
    }

    @Test
    fun eventsFont13() = shot("events_font_1_3") {
        val repo = w5Repo()
        W5Providers(repo, fontScale = 1.3f) {
            EventsContent(state = eventsState(repo))
        }
    }

    @Test
    fun eventDetail() = shot("event_detail") {
        val repo = w5Repo()
        W5Providers(repo) {
            EventDetailContent(state = detailState(repo, "event-1"))
        }
    }

    @Test
    fun eventDetailHost() = shot("event_detail_host") {
        val repo = w5Repo()
        W5Providers(repo) {
            EventDetailContent(state = detailState(repo, "event-6"))
        }
    }

    @Test
    fun calendar() = shot("calendar") {
        val repo = w5Repo()
        val state = repo.state.value!!
        val today = LocalDate.of(2027, 1, 15)
        W5Providers(repo) {
            CalendarContent(
                state = CalendarUiState(events = state.events, meId = "user-me", isDemo = true),
                selectedEpochDay = today.toEpochDay(),
                monthKey = today.year * 12 + (today.monthValue - 1),
                today = today,
                locale = Locale.UK,
                zone = ZoneId.of("UTC"),
            )
        }
    }

    @Test
    fun newEvent() = shot("new_event") {
        val repo = w5Repo()
        val friends = repo.state.value!!.friends
        val form = NewEventForm(
            dateEpochDay = LocalDate.of(2027, 1, 20).toEpochDay(),
            hour = 19,
            minute = 30,
        )
        W5Providers(repo) {
            NewEventContent(
                state = NewEventUiState(friends = friends, isDemo = true),
                form = form,
                onFormChange = {},
                initialForm = form,
            )
        }
    }

    @Test
    fun newEventFilled() = shot("new_event_filled") {
        val repo = w5Repo()
        val friends = repo.state.value!!.friends
        val form = NewEventForm(
            title = "Rooftop picnic",
            location = "Southbank rooftop garden",
            dateEpochDay = LocalDate.of(2027, 1, 20).toEpochDay(),
            hour = 19,
            minute = 30,
            visibility = "public",
            invitees = listOf("user-mina", "user-theo", "user-suki"),
        )
        W5Providers(repo) {
            NewEventContent(
                state = NewEventUiState(friends = friends, isDemo = true),
                form = form,
                onFormChange = {},
                initialForm = form,
            )
        }
    }
}
