package dev.blahaj.apollo.ui.search

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.LocalRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.DiscoverPerson
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.theme.ApolloTheme
import org.junit.Test

class FindFriendsSearchTest : ScreenshotTest() {
    @Test
    fun friendRequestsNotPinnedDuringActiveSearchAndRestoredWhenCleared() {
        val pendingRequester = UserProfile(id = "u-req", name = "Casey Pending", username = "casey")
        val otherPerson = UserProfile(id = "u-other", name = "Riley Match", username = "riley")
        var query by mutableStateOf("")
        var suggestions by mutableStateOf(listOf(DiscoverPerson(otherPerson, mutualCount = 2)))
        val appState = AppState(
            incoming = listOf(pendingRequester),
        )

        val repo = DemoApolloRepository(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        compose.setContent {
            ApolloTheme {
                CompositionLocalProvider(LocalRepo provides repo) {
                FindFriendsContent(
                    state = FindFriendsUiState(
                        state = appState,
                        query = query,
                        suggestions = suggestions,
                    ),
                    onQuery = { query = it },
                )
                }
            }
        }
        compose.waitForIdle()

        // Empty query -> Friend requests section IS shown
        compose.onNodeWithText("Friend requests").assertIsDisplayed()
        compose.onNodeWithText("Casey Pending").assertIsDisplayed()

        // Active search for "Riley" -> Friend requests is NOT pinned above results
        query = "Riley"
        suggestions = listOf(DiscoverPerson(otherPerson, mutualCount = 2))
        compose.waitForIdle()
        compose.onNodeWithText("Friend requests").assertDoesNotExist()
        compose.onNodeWithText("Results").assertIsDisplayed()
        compose.onNodeWithText("Riley Match").assertIsDisplayed()

        // Active search matching the pending requester -> shown in Results, NOT pinned under Friend requests
        query = "Casey"
        suggestions = listOf(DiscoverPerson(otherPerson, mutualCount = 2))
        compose.waitForIdle()
        compose.onNodeWithText("Friend requests").assertDoesNotExist()
        compose.onNodeWithText("Casey Pending").assertIsDisplayed()

        // Clear search -> Friend requests section is restored
        query = ""
        compose.waitForIdle()
        compose.onNodeWithText("Friend requests").assertIsDisplayed()
        compose.onNodeWithText("Casey Pending").assertIsDisplayed()
    }
}
