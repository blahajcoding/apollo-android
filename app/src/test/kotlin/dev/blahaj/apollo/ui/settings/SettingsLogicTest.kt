package dev.blahaj.apollo.ui.settings

import dev.blahaj.apollo.ui.theme.ApolloAccent
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsLogicTest {
    @Test
    fun privacyValuesFallBackToUnknown() {
        assertEquals("Unknown", privacyValue(null))
        assertEquals("Unknown", privacyValue("  "))
        assertEquals("Friends", privacyValue("Friends"))
        assertEquals("Unknown", blastValue(null))
        assertEquals("Muted", blastValue(true))
        assertEquals("Not muted", blastValue(false))
    }

    @Test
    fun accentOrderAndLabelsMatchCustomize() {
        val accents = ApolloAccent.entries
        assertEquals(
            listOf(
                "Default",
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
