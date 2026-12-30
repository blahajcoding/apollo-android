package dev.blahaj.apollo.client

import java.net.URI

const val GROUP_LINK_HELP = "Paste the full Apollo group link, including the part after #."
const val GROUP_NAME_MAX = 50

private val Uuid = Regex("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}", RegexOption.IGNORE_CASE)

/** The invitation code in a group link (`https://…#<code>` or `friends://group/<code>`) or a bare code; null for anything else. */
fun groupInviteCode(input: String?): String? {
    val text = input?.trim().orEmpty()
    if (Uuid.matches(text)) return text.lowercase()
    val uri = runCatching { URI(text) }.getOrNull() ?: return null
    if (uri.rawUserInfo != null || uri.rawQuery != null) return null
    val code = when (uri.scheme?.lowercase()) {
        "https" -> uri.fragment
        "friends" -> uri.path?.removePrefix("/")?.takeIf { uri.host.equals("group", ignoreCase = true) && uri.rawFragment == null }
        else -> null
    }
    return code?.takeIf { Uuid.matches(it) }?.lowercase()
}
