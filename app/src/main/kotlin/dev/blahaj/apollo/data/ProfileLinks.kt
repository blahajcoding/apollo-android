package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.UserProfile

private const val SHARE_BASE = "https://friends-mobile-api.asherdipps.chatgpt.site/p/"
private val ProfileLink = Regex("^friends://profile/([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})/?(?:[?#].*)?$", RegexOption.IGNORE_CASE)

/** The whole message for sharing someone's profile, the same as the iPhone app sends. */
fun profileShareText(profile: UserProfile): String = "$SHARE_BASE${profile.id} ${profile.name} (@${profile.username})"

/** The user id in a `friends://profile/<id>` link, or null for anything else. */
fun profileLinkUserId(link: String?): String? = link?.trim()?.let { ProfileLink.find(it) }?.groupValues?.get(1)?.lowercase()
