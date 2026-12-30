package dev.blahaj.apollo.ui.settings

import dev.blahaj.apollo.ui.theme.ApolloAccent
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsLogicTest {
    @Test
    fun audienceNames() {
        assertEquals("Unknown", audienceLabel(null))
        assertEquals("Unknown", audienceLabel("  "))
        assertEquals("Friends", audienceLabel("friends"))
        assertEquals("Only me", audienceLabel("nobody"))
        assertEquals("No one", audienceLabel("nobody", forMessages = true))
    }

    @Test
    fun accentOrderAndLabelsMatchCustomize() {
        val accents = ApolloAccent.entries
        assertEquals(
            listOf(
                "Apollo",
                "Emergency Orange",
                "Solar Yellow",
                "Cherry Red",
                "Hot Pink",
                "Iris Purple",
                "Ocean Blue",
                "Pine Green",
                "Mono",
            ),
            accents.filter { it != ApolloAccent.Dynamic }.map { it.label },
        )
        assertEquals("Wallpaper", ApolloAccent.Dynamic.label)
        assertEquals("Mono", ApolloAccent.Mono.label)
    }
}
