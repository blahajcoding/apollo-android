package dev.blahaj.apollo.data

import dev.blahaj.apollo.client.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileLinksTest {
    private val nib = "0b9f3c1e-2222-4222-8333-444455556666"

    @Test
    fun shareTextIsTheLinkNameAndHandle() {
        assertEquals(
            "https://friends-mobile-api.asherdipps.chatgpt.site/p/$nib nib (@nib)",
            profileShareText(UserProfile(nib, "nib", "nib")),
        )
    }

    @Test
    fun profileLinksGiveTheUserId() {
        assertEquals(nib, profileLinkUserId("friends://profile/$nib"))
        assertEquals(nib, profileLinkUserId("FRIENDS://profile/${nib.uppercase()}/"))
        assertEquals(nib, profileLinkUserId("friends://profile/$nib?from=share"))
    }

    @Test
    fun otherLinksAreIgnored() {
        listOf(
            null,
            "",
            "friends://profile/",
            "friends://profile/nib",
            "friends://profile/$nib/../me",
            "friends://event/$nib",
            "https://example.com/friends://profile/$nib",
        ).forEach { assertNull("$it", profileLinkUserId(it)) }
    }
}
