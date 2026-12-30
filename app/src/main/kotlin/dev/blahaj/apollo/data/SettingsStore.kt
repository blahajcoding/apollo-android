package dev.blahaj.apollo.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val Context.apolloDataStore: DataStore<Preferences> by preferencesDataStore(name = "apollo_settings")

data class ChatMarks(val pinned: Set<String> = emptySet(), val unread: Set<String> = emptySet())

class SettingsStore(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
    private val dataStore = context.applicationContext.apolloDataStore

    private val prefs: Flow<AppSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { values -> values.toSettings() }

    val settings: StateFlow<AppSettings> = prefs.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    val appearance: StateFlow<Appearance> = prefs.map { it.appearance }.stateIn(scope, SharingStarted.Eagerly, Appearance.System)
    val accent: StateFlow<String> = prefs.map { it.accent }.stateIn(scope, SharingStarted.Eagerly, DEFAULT_ACCENT)
    val showScores: StateFlow<Boolean> = prefs.map { it.showScores }.stateIn(scope, SharingStarted.Eagerly, true)
    val storyFilter: StateFlow<StoryFilter> = prefs.map { it.storyFilter }.stateIn(scope, SharingStarted.Eagerly, StoryFilter.All)
    val storySort: StateFlow<StorySort> = prefs.map { it.storySort }.stateIn(scope, SharingStarted.Eagerly, StorySort.Recent)

    suspend fun setAppearance(value: Appearance) {
        dataStore.edit { it[Keys.APPEARANCE] = value.name }
    }

    suspend fun setAccent(value: String) {
        dataStore.edit { it[Keys.ACCENT] = value }
    }

    suspend fun setShowScores(value: Boolean) {
        dataStore.edit { it[Keys.SHOW_SCORES] = value }
    }

    suspend fun setStoryFilter(value: StoryFilter) {
        dataStore.edit { it[Keys.STORY_FILTER] = value.name }
    }

    suspend fun setStorySort(value: StorySort) {
        dataStore.edit { it[Keys.STORY_SORT] = value.name }
    }

    /** Chats pinned to the top or marked as unread. Apollo has no call for either, so they live on this phone. */
    val chatMarks: StateFlow<ChatMarks> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { ChatMarks(it[Keys.PINNED_CHATS].orEmpty(), it[Keys.UNREAD_CHATS].orEmpty()) }
        .stateIn(scope, SharingStarted.Eagerly, ChatMarks())

    suspend fun setChatPinned(roomId: String, pinned: Boolean) = setMark(Keys.PINNED_CHATS, roomId, pinned)

    suspend fun setChatUnread(roomId: String, unread: Boolean) = setMark(Keys.UNREAD_CHATS, roomId, unread)

    private suspend fun setMark(key: Preferences.Key<Set<String>>, roomId: String, on: Boolean) {
        dataStore.edit {
            val now = it[key].orEmpty()
            if ((roomId in now) != on) it[key] = if (on) now + roomId else now - roomId
        }
    }

    suspend fun clearChatMarks() {
        dataStore.edit {
            it.remove(Keys.PINNED_CHATS)
            it.remove(Keys.UNREAD_CHATS)
        }
    }

    private fun Preferences.toSettings(): AppSettings = AppSettings(
        appearance = this[Keys.APPEARANCE]?.let { runCatching { Appearance.valueOf(it) }.getOrNull() } ?: Appearance.System,
        accent = this[Keys.ACCENT] ?: DEFAULT_ACCENT,
        showScores = this[Keys.SHOW_SCORES] ?: true,
        storyFilter = this[Keys.STORY_FILTER]?.let { runCatching { StoryFilter.valueOf(it) }.getOrNull() } ?: StoryFilter.All,
        storySort = this[Keys.STORY_SORT]?.let { runCatching { StorySort.valueOf(it) }.getOrNull() } ?: StorySort.Recent,
    )

    private object Keys {
        val APPEARANCE = stringPreferencesKey("appearance")
        val ACCENT = stringPreferencesKey("accent")
        val SHOW_SCORES = booleanPreferencesKey("show_scores")
        val STORY_FILTER = stringPreferencesKey("story_filter")
        val STORY_SORT = stringPreferencesKey("story_sort")
        val PINNED_CHATS = stringSetPreferencesKey("pinned_chats")
        val UNREAD_CHATS = stringSetPreferencesKey("unread_chats")
    }
}
