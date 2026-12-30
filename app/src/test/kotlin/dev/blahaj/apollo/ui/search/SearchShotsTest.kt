package dev.blahaj.apollo.ui.search

import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.DiscoverPerson
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.settings.W5Providers
import dev.blahaj.apollo.ui.settings.w5Repo
import kotlinx.coroutines.runBlocking
import org.junit.Test

class SearchShotsTest : ScreenshotTest() {
    @Test
    fun search() = shot("search") {
        val repo = w5Repo()
        val state = repo.state.value!!
        val suggestions = runBlocking { repo.discoverUsers().getOrThrow().people }
        W5Providers(repo) {
            SearchContent(
                state = SearchUiState(
                    me = repo.me.value,
                    state = state,
                    suggestions = suggestions,
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun searchGroupsEmpty() = shot("search_groups_empty") {
        val repo = w5Repo()
        val state = repo.state.value!!
        W5Providers(repo) {
            SearchContent(
                state = SearchUiState(
                    me = repo.me.value,
                    state = state.copy(rooms = emptyList()),
                    mode = SearchMode.Groups,
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun searchResults() = shot("search_results") {
        val repo = w5Repo()
        val state = repo.state.value!!
        W5Providers(repo) {
            SearchContent(
                state = SearchUiState(
                    me = repo.me.value,
                    state = state,
                    query = "mina",
                    discover = listOf(
                        DiscoverPerson(UserProfile("user-tariq", "Tariq Hassan", "tariqh"), 9),
                    ),
                    isDemo = true,
                ),
            )
        }
    }

    @Test
    fun findFriends() = shot("find_friends") {
        val repo = w5Repo()
        val state = repo.state.value!!
        val response = runBlocking { repo.discoverUsers().getOrThrow() }
        W5Providers(repo) {
            FindFriendsContent(
                state = FindFriendsUiState(
                    me = repo.me.value,
                    state = state,
                    suggestions = response.people,
                    next = response.next,
                    isDemo = true,
                ),
            )
        }
    }
}
