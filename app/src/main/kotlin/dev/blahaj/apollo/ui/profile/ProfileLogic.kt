package dev.blahaj.apollo.ui.profile

import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.UserMention
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.events.serverText
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

const val USERNAME_HELPER = "Use 3-24 letters, numbers, underscores or single interior periods."
const val BIRTHDAY_HELPER = "Your birthday stays private. Your age updates automatically. Privacy settings decide who sees your age."
const val BIO_HELPER = "Anyone who can see your profile can read this."

val USERNAME_REGEX = Regex("^(?=.{3,24}$)[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*$")

fun isValidUsername(value: String): Boolean = USERNAME_REGEX.matches(value)

fun usernameError(value: String): String? = if (isValidUsername(value)) null else USERNAME_HELPER

fun parseBirthday(value: String?): LocalDate? = runCatching { value?.let { LocalDate.parse(it) } }.getOrNull()

private val BIRTHDAY_FORMAT = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK)

fun formatBirthday(date: LocalDate): String = date.format(BIRTHDAY_FORMAT)

fun birthdayError(value: String?, today: LocalDate = LocalDate.now()): String? {
    val date = parseBirthday(value) ?: return "Pick your birthday."
    return if (date.isAfter(today)) "Pick a birthday in the past." else null
}

enum class FriendRelation { Self, Friend, Incoming, Outgoing, None }

fun friendRelation(userId: String, meId: String?, state: AppState?): FriendRelation = when {
    meId != null && userId == meId -> FriendRelation.Self
    state == null -> FriendRelation.None
    state.friends.any { it.id == userId } -> FriendRelation.Friend
    state.incoming.any { it.id == userId } -> FriendRelation.Incoming
    state.outgoing.any { it.id == userId } -> FriendRelation.Outgoing
    else -> FriendRelation.None
}

data class EditProfileSnapshot(
    val name: String,
    val username: String,
    val birthday: String?,
    val bio: String,
)

data class EditProfileForm(
    val name: String,
    val username: String,
    val birthday: String?,
    val bio: String,
    val avatarPath: String? = null,
) {
    fun nameError(): String? = if (name.isBlank()) "Add a display name." else null

    fun validate(today: LocalDate = LocalDate.now()): String? =
        nameError() ?: usernameError(username) ?: birthdayError(birthday, today)
}

fun profileChanged(snapshot: EditProfileSnapshot, form: EditProfileForm): Boolean =
    form.name.trim() != snapshot.name ||
        form.username != snapshot.username ||
        form.birthday != snapshot.birthday ||
        form.avatarPath != null

fun bioChanged(snapshot: EditProfileSnapshot, form: EditProfileForm): Boolean = form.bio != snapshot.bio

sealed interface SaveOutcome {
    data object Success : SaveOutcome
    data class Partial(val profileSaved: Boolean, val message: String) : SaveOutcome
    data class Failed(val message: String) : SaveOutcome
}

/**
 * Save order: setProfile (if changed), then setBio (if changed). Both are attempted so a partial
 * result can say which half failed.
 */
suspend fun saveProfileChanges(
    repo: ApolloRepository,
    snapshot: EditProfileSnapshot,
    form: EditProfileForm,
): SaveOutcome {
    val profileNeeded = profileChanged(snapshot, form)
    val bioNeeded = bioChanged(snapshot, form)
    if (!profileNeeded && !bioNeeded) return SaveOutcome.Success

    var profileResult: Result<UserProfile>? = null
    var bioResult: Result<List<UserMention>>? = null
    if (profileNeeded) {
        val avatarBytes = form.avatarPath?.let { path -> PhotoCache.readBytes(File(path)) }
        if (form.avatarPath != null && (avatarBytes == null || avatarBytes.isEmpty())) {
            return SaveOutcome.Failed("Your new photo is no longer available. Choose it again.")
        }
        profileResult = repo.setProfile(
            name = form.name.trim().takeIf { it != snapshot.name },
            username = form.username.takeIf { it != snapshot.username },
            birthday = form.birthday?.takeIf { it != snapshot.birthday },
            avatarJpeg = avatarBytes,
        )
    }
    if (bioNeeded) {
        bioResult = repo.setBio(form.bio)
    }
    val profileOk = profileResult?.isSuccess ?: true
    val bioOk = bioResult?.isSuccess ?: true
    return when {
        profileOk && bioOk -> SaveOutcome.Success
        profileOk && !bioOk -> SaveOutcome.Partial(
            profileSaved = true,
            message = "Your profile was saved, but your bio didn't update. ${bioResult?.exceptionOrNull()?.serverText().orEmpty()}",
        )
        !profileOk && bioOk -> SaveOutcome.Partial(
            profileSaved = false,
            message = "Your bio was saved, but your profile didn't update. ${profileResult?.exceptionOrNull()?.serverText().orEmpty()}",
        )
        else -> SaveOutcome.Failed(
            "Couldn't save your profile. ${profileResult?.exceptionOrNull()?.serverText().orEmpty()}",
        )
    }
}
