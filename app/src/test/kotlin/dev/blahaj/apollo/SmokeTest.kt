package dev.blahaj.apollo

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import org.junit.Test

class SmokeTest : ScreenshotTest() {
    @Test
    fun rendersExpressiveTheme() = shot("smoke") {
        MaterialExpressiveTheme { Surface { Text("apollo") } }
    }
}
