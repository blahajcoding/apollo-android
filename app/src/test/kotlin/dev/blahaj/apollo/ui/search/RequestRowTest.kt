package dev.blahaj.apollo.ui.search

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.ui.settings.W5Providers
import dev.blahaj.apollo.ui.settings.w5Repo
import org.junit.Assert.assertTrue
import org.junit.Test

/** Minor 8: actions stay beside a two-line name and move below only past two lines, top-aligning the row. */
class RequestRowTest : ScreenshotTest() {
    private fun show(person: UserProfile) {
        compose.setContent {
            W5Providers(w5Repo()) {
                RequestRow(person = person, onAccept = {}, onDecline = {})
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun twoLineNameKeepsActionsBeside() {
        val person = UserProfile("u-two", "Maximiliana Alexandrina Kowalski", "maximiliana")
        show(person)
        val acceptTop = compose.onNodeWithText("Accept").getUnclippedBoundsInRoot().top
        val handleTop = compose.onNodeWithText("@${person.username}").getUnclippedBoundsInRoot().top
        assertTrue("actions dropped below for a two-line name (accept $acceptTop, handle $handleTop)", acceptTop < handleTop)
    }

    @Test
    fun veryLongNameDropsActionsBelowAndTopAlignsAvatar() {
        val person = UserProfile(
            "u-long",
            "Maximiliana Alexandrina Kowalski-Jones de la Cruz Montgomery the Third",
            "maximiliana",
        )
        show(person)
        val acceptTop = compose.onNodeWithText("Accept").getUnclippedBoundsInRoot().top
        val handleTop = compose.onNodeWithText("@${person.username}").getUnclippedBoundsInRoot().top
        assertTrue("actions should drop below past two lines (accept $acceptTop, handle $handleTop)", acceptTop > handleTop)
        val avatarTop = compose.onNodeWithContentDescription(person.name).getUnclippedBoundsInRoot().top
        val nameTop = compose.onNodeWithText(person.name).getUnclippedBoundsInRoot().top
        assertTrue("avatar should be top-aligned (avatar $avatarTop, name $nameTop)", kotlin.math.abs((avatarTop - nameTop).value) <= 1f)
    }
}
