package dev.blahaj.apollo.ui.search

import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.data.roomTitle
import dev.blahaj.apollo.ui.events.optimisticResult
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

enum class SearchMode { All, Unread, Groups }

/** Type-ahead debounce for "On Apollo" results: only the last query after 300 ms quiet. */
@OptIn(FlowPreview::class)
fun debouncedQueries(queries: Flow<String>, delayMs: Long = 300L): Flow<String> =
    queries.debounce(delayMs).distinctUntilChanged()

suspend fun acceptFriendWithRollback(
    repo: ApolloRepository,
    userId: String,
    onApply: () -> Unit = {},
    onRollback: () -> Unit,
): Result<Unit> = optimisticResult(onApply, onRollback) { repo.acceptFriend(userId) }

suspend fun declineFriendWithRollback(
    repo: ApolloRepository,
    userId: String,
    onApply: () -> Unit = {},
    onRollback: () -> Unit,
): Result<Unit> = optimisticResult(onApply, onRollback) { repo.declineFriend(userId) }

suspend fun addFriendWithRollback(
    repo: ApolloRepository,
    userId: String,
    onApply: () -> Unit = {},
    onRollback: () -> Unit,
): Result<Unit> = optimisticResult(onApply, onRollback) { repo.addFriend(userId) }

suspend fun cancelFriendWithRollback(
    repo: ApolloRepository,
    userId: String,
    onApply: () -> Unit = {},
    onRollback: () -> Unit,
): Result<Unit> = optimisticResult(onApply, onRollback) { repo.cancelFriend(userId) }

fun normalizedQuery(raw: String): String = raw.trim().lowercase().removePrefix("@")

fun queryMatchesProfile(profile: UserProfile, query: String): Boolean {
    val q = normalizedQuery(query)
    if (q.isEmpty()) return true
    return profile.name.lowercase().contains(q) || profile.username.lowercase().contains(q)
}

fun queryMatchesRoom(room: Room, me: UserProfile?, friends: List<UserProfile>, query: String): Boolean {
    val q = normalizedQuery(query)
    if (q.isEmpty()) return true
    if (roomTitle(room, me, friends).lowercase().contains(q)) return true
    return room.members.any { ref ->
        val profile = ref.profile ?: friends.firstOrNull { it.id == ref.id }
        profile != null && (profile.name.lowercase().contains(q) || profile.username.lowercase().contains(q))
    }
}

data class LocalMatches(
    val friends: List<UserProfile>,
    val rooms: List<Room>,
)

fun localMatches(state: AppState?, me: UserProfile?, query: String, mode: SearchMode): LocalMatches {
    if (state == null) return LocalMatches(emptyList(), emptyList())
    val friends = if (mode == SearchMode.All && query.isNotBlank()) {
        state.friends.filter { queryMatchesProfile(it, query) }
    } else {
        emptyList()
    }
    val rooms = when (mode) {
        SearchMode.All -> if (query.isBlank()) {
            emptyList()
        } else {
            state.rooms.filter { queryMatchesRoom(it, me, state.friends, query) }
        }
        SearchMode.Unread -> state.rooms.filter { it.unread && queryMatchesRoom(it, me, state.friends, query) }
        SearchMode.Groups -> state.rooms.filter { it.group != null && queryMatchesRoom(it, me, state.friends, query) }
    }
    return LocalMatches(friends, rooms)
}
