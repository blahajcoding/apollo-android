package dev.blahaj.apollo.ui.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.components.AppToolbar
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.BarAction
import dev.blahaj.apollo.ui.components.Choice
import dev.blahaj.apollo.ui.components.ConnectedChoice
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.GroupAvatar
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.components.MediaIconButton
import dev.blahaj.apollo.ui.components.NameWithBadge
import dev.blahaj.apollo.ui.components.NoteBubble
import dev.blahaj.apollo.ui.components.RingState
import dev.blahaj.apollo.ui.components.SearchField
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.components.StoryRingTile
import dev.blahaj.apollo.ui.foundation.FakeData.friends
import dev.blahaj.apollo.ui.foundation.FakeData.me
import dev.blahaj.apollo.ui.foundation.FakeData.mina
import dev.blahaj.apollo.ui.foundation.FakeData.rafi
import dev.blahaj.apollo.ui.foundation.FakeData.suki
import dev.blahaj.apollo.ui.foundation.FakeData.theo
import dev.blahaj.apollo.ui.nav.Tab
import dev.blahaj.apollo.ui.theme.ApolloAccent
import dev.blahaj.apollo.ui.theme.ApolloTheme
import dev.blahaj.apollo.ui.theme.LocalExtendedColors
import org.junit.Test

class FoundationGalleryTest : ScreenshotTest() {
    private val repo = FakeApolloRepository()

    @Test
    fun galleryDark() {
        shot("w3-gallery-dark") {
            ApolloTheme(accent = ApolloAccent.Mono, dark = true) {
                CompositionLocalProvider(LocalRepo provides repo) { Gallery() }
            }
        }
        compose.onNodeWithText("Avatars & badges").assertExists()
    }

    @Test
    fun galleryLight() {
        shot("w3-gallery-light") {
            ApolloTheme(accent = ApolloAccent.Mono, dark = false) {
                CompositionLocalProvider(LocalRepo provides repo) { Gallery() }
            }
        }
        compose.onNodeWithText("Avatars & badges").assertExists()
    }

    @Test
    fun galleryAccent() {
        shot("w3-gallery-accent") {
            ApolloTheme(accent = ApolloAccent.EmergencyOrange, dark = true) {
                CompositionLocalProvider(LocalRepo provides repo) { Gallery() }
            }
        }
        compose.onNodeWithText("Connected choice").assertExists()
    }

    @Test
    fun appToolbar() {
        shot("w3-app-toolbar") {
            ApolloTheme(accent = ApolloAccent.Mono, dark = true) {
                CompositionLocalProvider(LocalRepo provides repo) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface),
                    ) {
                        AppToolbar(
                            selected = Tab.Chats,
                            me = me,
                            chatsUnread = 3,
                            requests = 2,
                            onTab = {},
                            onCreate = {},
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Chats, 3 unread", useUnmergedTree = true).assertExists()
    }

    @Test
    fun storyTiles() {
        shot("w3-story-tiles") {
            ApolloTheme(accent = ApolloAccent.Mono, dark = true) {
                CompositionLocalProvider(LocalRepo provides repo) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 8.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StoryRingTile(
                                label = "You",
                                imageUserId = me.id,
                                state = RingState.Seen,
                                note = "+ Note",
                                isMe = true,
                                onClick = {},
                                onAdd = {},
                            )
                            StoryRingTile(
                                label = "Mina",
                                imageUserId = mina.id,
                                state = RingState.Unseen,
                                note = "Tea at five?",
                                isMe = false,
                                onClick = {},
                            )
                            StoryRingTile(
                                label = "Theo",
                                imageUserId = theo.id,
                                state = RingState.Seen,
                                note = null,
                                isMe = false,
                                onClick = {},
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StoryRingTile(
                                label = "Suki",
                                imageUserId = suki.id,
                                state = RingState.None,
                                note = "Blue mug",
                                isMe = false,
                                onClick = {},
                            )
                            StoryRingTile(
                                label = "Rafi",
                                imageUserId = rafi.id,
                                state = RingState.Posting,
                                note = null,
                                isMe = false,
                                onClick = {},
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Mina").assertExists()
        compose.onNodeWithText("Suki").assertExists()
    }

    @Test
    fun signIn() {
        shot("w3-sign-in") {
            ApolloTheme(accent = ApolloAccent.Mono, dark = true) {
                dev.blahaj.apollo.ui.auth.SignInContent(state = dev.blahaj.apollo.ui.auth.SignInUiState())
            }
        }
        compose.onNodeWithText("Continue with Google").assertIsDisplayed()
        compose.onNodeWithText("Use a token").assertIsDisplayed()
        compose.onNodeWithText("Try the demo").assertIsDisplayed()
    }

    @Test
    fun tokenSheetError() {
        shot("w3-token-sheet-error") {
            ApolloTheme(accent = ApolloAccent.Mono, dark = true) {
                dev.blahaj.apollo.ui.auth.SignInContent(
                    state = dev.blahaj.apollo.ui.auth.SignInUiState(
                        tokenOpen = true,
                        token = "invented_example_token_value",
                        error = dev.blahaj.apollo.ui.auth.TOKEN_BAD,
                    ),
                )
            }
        }
        compose.onNodeWithText("Token or link").assertExists()
        compose.onNodeWithText(dev.blahaj.apollo.ui.auth.TOKEN_BAD).assertExists()
    }

    @Test
    fun onboarding() {
        shot("w3-onboarding") {
            ApolloTheme(accent = ApolloAccent.Mono, dark = true) {
                dev.blahaj.apollo.ui.auth.OnboardingContent(
                    state = dev.blahaj.apollo.ui.auth.OnboardingUiState(
                        name = "Avery Quinn",
                        username = "averyq",
                        birthday = "1999-04-12",
                        birthdayLabel = "12 April 1999",
                    ),
                )
            }
        }
        compose.onNodeWithText("Set up your profile").assertIsDisplayed()
        compose.onNodeWithText("Create profile").assertIsDisplayed()
    }

    @Test
    fun signInLargeFont() {
        shot("w3-sign-in-font-1.3") {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                ApolloTheme(accent = ApolloAccent.Mono, dark = true) {
                    dev.blahaj.apollo.ui.auth.SignInContent(state = dev.blahaj.apollo.ui.auth.SignInUiState())
                }
            }
        }
        compose.onNodeWithText("Continue with Google").assertIsDisplayed()
    }
}

@Composable
private fun Gallery() {
    val scheme = MaterialTheme.colorScheme
    val extended = LocalExtendedColors.current
    Surface(modifier = Modifier.fillMaxSize(), color = scheme.surface) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        SectionHeader("Avatars & badges")
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(userId = me.id, name = me.name, size = 28.dp)
            Avatar(userId = mina.id, name = mina.name, size = 40.dp, online = true)
            Avatar(userId = theo.id, name = theo.name, size = 56.dp, ringColor = extended.storyUnseen)
            GroupAvatar(people = friends, size = 56.dp)
            NameWithBadge(
                name = "Mina Okafor",
                style = MaterialTheme.typography.titleMedium,
                verified = true,
                modifier = Modifier.weight(1f),
            )
        }
        SectionHeader("Segments")
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SegItem(
                index = 0,
                count = 2,
                title = "Mina Okafor",
                supporting = "Tea at five?",
                leading = { SegIcon(R.drawable.ic_person) },
                trailing = { Text("8h", style = MaterialTheme.typography.labelMedium) },
                onClick = {},
            )
            SegItem(
                index = 1,
                count = 2,
                title = "Theo Lindqvist",
                supporting = "Typing...",
                leading = { SegIcon(R.drawable.ic_group) },
                trailing = { Text("2d", style = MaterialTheme.typography.labelMedium) },
            )
        }
        SectionHeader("Connected choice")
        ConnectedChoice(
            options = listOf(
                Choice("Private", R.drawable.ic_lock),
                Choice("Friends", R.drawable.ic_group),
                Choice("Public", R.drawable.ic_public),
            ),
            selected = 1,
            onSelect = {},
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DemoChip()
            BarAction(R.drawable.ic_calendar_month, "Calendar", {})
            MediaIconButton(R.drawable.ic_close, "Close", {})
            NoteBubble("Tea at five?")
        }
        Spacer(Modifier.height(12.dp))
        LabeledField(
            label = "Display name",
            value = "Avery Quinn",
            onValueChange = {},
            placeholder = "Your name",
            helper = "Shown on your profile.",
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(12.dp))
        SearchField(
            value = "",
            onValueChange = {},
            placeholder = "Name, @handle or group",
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(16.dp))
    }
    }
}
