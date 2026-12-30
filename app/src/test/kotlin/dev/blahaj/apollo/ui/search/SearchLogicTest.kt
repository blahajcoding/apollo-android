package dev.blahaj.apollo.ui.search

import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.events.serverText
import dev.blahaj.apollo.ui.settings.w5Repo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchLogicTest {
    @Test
    fun discoverDebounceWaitsForQuiet() = runTest {
        val queries = MutableSharedFlow<String>(extraBufferCapacity = 4)
        val emitted = mutableListOf<String>()
        val job = launch { debouncedQueries(queries, 300L).collect { emitted += it } }
        runCurrent()

        queries.emit("t")
        advanceTimeBy(100)
        queries.emit("te")
        advanceTimeBy(299)
        runCurrent()
        assertTrue(emitted.isEmpty())

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("te"), emitted)

        queries.emit("te")
        advanceTimeBy(400)
        runCurrent()
        assertEquals(listOf("te"), emitted)

        queries.emit("@mi")
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf("te", "@mi"), emitted)
        job.cancel()
    }

    @Test
    fun acceptAndDeclineRollBackOnFailure() = runTest {
        val base = w5Repo()
        val failing = object : ApolloRepository by base {
            override suspend fun acceptFriend(userId: String): Result<Unit> =
                Result.failure(IllegalStateException("Request unavailable."))

            override suspend fun declineFriend(userId: String): Result<Unit> =
                Result.failure(IllegalStateException("Request unavailable."))
        }

        val acceptCalls = mutableListOf<String>()
        val acceptResult = acceptFriendWithRollback(
            repo = failing,
            userId = "user-zara",
            onApply = { acceptCalls += "apply" },
            onRollback = { acceptCalls += "rollback" },
        )
        assertTrue(acceptResult.isFailure)
        assertEquals(listOf("apply", "rollback"), acceptCalls)
        assertEquals("Request unavailable.", acceptResult.exceptionOrNull()!!.serverText())

        val declineCalls = mutableListOf<String>()
        val declineResult = declineFriendWithRollback(
            repo = failing,
            userId = "user-zara",
            onApply = { declineCalls += "apply" },
            onRollback = { declineCalls += "rollback" },
        )
        assertTrue(declineResult.isFailure)
        assertEquals(listOf("apply", "rollback"), declineCalls)

        val repo = w5Repo()
        val okCalls = mutableListOf<String>()
        acceptFriendWithRollback(
            repo = repo,
            userId = "user-zara",
            onApply = { okCalls += "apply" },
            onRollback = { okCalls += "rollback" },
        )
        assertEquals(listOf("apply"), okCalls)
        assertTrue(repo.state.value!!.friends.any { it.id == "user-zara" })
        assertTrue(repo.state.value!!.incoming.none { it.id == "user-zara" })
    }

    @Test
    fun localMatchesFindFriendsAndRooms() {
        val repo = w5Repo()
        val state = repo.state.value!!
        val me = repo.me.value

        val all = localMatches(state, me, "mina", SearchMode.All)
        assertEquals(listOf("user-mina"), all.friends.map { it.id })
        assertTrue(all.rooms.any { it.id == "room-mina" })
        assertTrue(all.rooms.any { it.id == "room-group-weekend" })

        val unread = localMatches(state, me, "", SearchMode.Unread)
        assertTrue(unread.rooms.isNotEmpty())
        assertTrue(unread.rooms.all { it.unread })
        assertTrue(unread.friends.isEmpty())

        val groups = localMatches(state, me, "", SearchMode.Groups)
        assertEquals(listOf("room-group-weekend"), groups.rooms.map { it.id })

        assertTrue(queryMatchesProfile(me!!, "@averyq"))
        assertTrue(queryMatchesProfile(me, "quinn"))
    }
}
