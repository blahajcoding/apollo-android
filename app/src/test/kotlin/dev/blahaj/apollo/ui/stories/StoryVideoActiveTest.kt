package dev.blahaj.apollo.ui.stories

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.AppState
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.data.ApolloRepository
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryVideoActiveTest : ScreenshotTest() {
    private class CreatedLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry

        init {
            registry.currentState = Lifecycle.State.CREATED
        }
    }

    private class VideoRepo(private val base: dev.blahaj.apollo.data.DemoApolloRepository) : ApolloRepository by base {
        val video = Story(
            id = "story-video-1",
            author = "user-mina",
            video = true,
            public = true,
            created = ApolloTime(1_767_261_600L - 3600),
            score = 1,
            viewCount = 2,
        )

        override val state: StateFlow<AppState?> = MutableStateFlow(
            base.state.value!!.copy(stories = listOf(video)),
        )

        override fun storyModel(story: Story): Any? = "https://cdn.example.test/poster.jpg"

        override fun storyVideoUrl(storyId: String): String = "https://api.example.test/stories/$storyId/video"
    }

    @Test
    fun backgroundedVideoDoesNotStartWhenReadyAndUsesRepoVideoUrl() {
        val repo = VideoRepo(demoRepo())
        val owner = CreatedLifecycleOwner()
        var captured: StoryVideoUi? = null
        compose.setContent {
            UiEnv(repo = repo) {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    StoryViewerScreenInternal(
                        authorId = "user-mina",
                        storyId = repo.video.id,
                        source = "test",
                    ) { ui ->
                        captured = ui
                        LaunchedEffect(ui.url) { ui.onReady() }
                    }
                }
            }
        }
        compose.waitForIdle()
        val ui = captured
        assertNotNull(ui)
        assertEquals("https://api.example.test/stories/story-video-1/video", ui!!.url)
        assertFalse(ui.active)
        assertTrue(ui.paused)
    }
}
