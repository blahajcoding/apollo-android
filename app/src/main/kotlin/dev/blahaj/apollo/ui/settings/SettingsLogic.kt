package dev.blahaj.apollo.ui.settings

const val PRIVACY_READ_ONLY_BODY = "Privacy settings can't be changed on Android yet. Change them in the iPhone app."
const val UNBLOCK_BODY = "Unblocking isn't available on Android yet. You can unblock someone in the iPhone app."
const val FEEDBACK_BODY = "Beta feedback goes through TestFlight on iPhone."
const val DELETE_ACCOUNT_BODY = "Delete your account in the iPhone app."
const val SIGN_OUT_BODY =
    "This removes the session from this phone. It stays active on the server until you sign out in the iPhone app."

fun privacyValue(value: String?): String = value?.takeIf { it.isNotBlank() } ?: "Unknown"

fun blastValue(muted: Boolean?): String = when (muted) {
    null -> "Unknown"
    true -> "Muted"
    false -> "Not muted"
}
