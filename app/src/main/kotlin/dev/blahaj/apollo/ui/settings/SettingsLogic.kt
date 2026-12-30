package dev.blahaj.apollo.ui.settings

const val MARKETING_BODY = "This can't be changed on Android yet. Change it in the iPhone app."
const val FEEDBACK_BODY = "Beta feedback goes through TestFlight on iPhone."
const val DELETE_ACCOUNT_BODY = "This permanently deletes your Apollo account, messages, stories, and friends. This cannot be undone."
const val SIGN_OUT_BODY =
    "This signs you out on this phone and revokes your session on Apollo."

/** What an audience is called; [forMessages] because "nobody" can't mean "only me" there. */
fun audienceLabel(value: String?, forMessages: Boolean = false): String = when (value?.lowercase()) {
    "everyone" -> "Everyone"
    "friends" -> "Friends"
    "nobody" -> if (forMessages) "No one" else "Only me"
    else -> "Unknown"
}
