package dev.blahaj.apollo.ui.settings

const val MARKETING_BODY = "This can't be changed on Android yet. Change it in the iPhone app."
const val UNBLOCK_BODY = "Unblocking isn't available on Android yet. You can unblock someone in the iPhone app."
const val FEEDBACK_BODY = "Beta feedback goes through TestFlight on iPhone."
const val DELETE_ACCOUNT_BODY = "Delete your account in the iPhone app."
const val SIGN_OUT_BODY =
    "This removes the session from this phone. It stays active on the server until you sign out in the iPhone app."

/** What an audience is called; [forMessages] because "nobody" can't mean "only me" there. */
fun audienceLabel(value: String?, forMessages: Boolean = false): String = when (value?.lowercase()) {
    "everyone" -> "Everyone"
    "friends" -> "Friends"
    "nobody" -> if (forMessages) "No one" else "Only me"
    else -> "Unknown"
}
