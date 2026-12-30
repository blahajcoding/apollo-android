package dev.blahaj.apollo.ui.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route : NavKey {
    @Serializable
    data object Main : Route

    @Serializable
    data class Chat(val roomId: String, val seq: Long? = null) : Route

    @Serializable
    data class GroupDetails(val roomId: String) : Route

    @Serializable
    data class EditGroup(val roomId: String) : Route

    @Serializable
    data object Notifications : Route

    @Serializable
    data class EventDetail(val eventId: String) : Route

    @Serializable
    data class Calendar(val epochDay: Long? = null) : Route

    @Serializable
    data class NewEvent(val epochDay: Long? = null, val invitee: String? = null) : Route

    @Serializable
    data class Profile(val userId: String) : Route

    @Serializable
    data object EditProfile : Route

    @Serializable
    data object FindFriends : Route

    @Serializable
    data object Settings : Route

    @Serializable
    data object Customize : Route

    @Serializable
    data object ProfilePrivacy : Route

    @Serializable
    data object About : Route

    @Serializable
    data class StoryViewer(val authorId: String, val storyId: String? = null, val source: String = "home") : Route

    @Serializable
    data object Camera : Route

    @Serializable
    data object TextStory : Route

    @Serializable
    data class PhotoEditor(val draftId: String) : Route

    @Serializable
    data class ChatVideo(val seq: Long) : Route
}

enum class Tab { Chats, Events, Search, You }
