package dev.blahaj.apollo.ui.stories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ApolloTime
import dev.blahaj.apollo.client.Story
import dev.blahaj.apollo.client.StoryPoll
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.DemoApolloRepository
import dev.blahaj.apollo.ui.home.FIXED_NOW
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import org.junit.Test

class StoryViewerScreenshotTest : ScreenshotTest() {
    private fun author(repo: DemoApolloRepository, id: String): UserProfile {
        val state = repo.state.value!!
        return repo.me.value?.takeIf { it.id == id }
            ?: state.friends.firstOrNull { it.id == id }
            ?: state.incoming.firstOrNull { it.id == id }
            ?: UserProfile(id, "Someone", "someone")
    }

    private fun baseState(
        repo: DemoApolloRepository,
        stories: List<Story>,
        authorId: String,
        storyId: String,
        progress: Float = 0.35f,
        media: StoryMediaUi = StoryMediaUi.Background,
        poll: PollUi? = null,
        song: SongChipUi? = null,
        isOwn: Boolean = false,
        poster: Any? = null,
        video: Boolean = false,
    ): StoryViewerState {
        val queue = StoryQueue.build(stories, authorId, storyId)!!
        val author = author(repo, authorId)
        return StoryViewerState(
            queue = queue,
            author = author,
            meId = repo.me.value?.id,
            isOwn = isOwn,
            canMessage = true,
            progress = progress,
            media = media,
            poster = poster,
            song = song,
            poll = poll,
            isDemo = true,
            chromeVisible = true,
            video = video,
            effectivePublic = queue.currentStory?.public ?: true,
            nowSeconds = FIXED_NOW,
        )
    }

    private fun pollUi(story: Story): PollUi {
        val poll = story.poll!!
        return PollUi(
            question = poll.question.orEmpty(),
            options = poll.options,
            x = poll.x ?: 0.5,
            y = poll.y ?: 0.5,
            scale = poll.scale ?: 1.0,
            rotation = poll.rotation ?: 0.0,
            closed = poll.closed ?: false,
            choice = poll.choice,
            counts = poll.counts,
        )
    }

    @Test
    fun storyText() = shot("story_text") {
        val repo = demoRepo()
        val stories = repo.state.value!!.stories
        val story = stories.first { it.id == "story-mina-1" }
        UiEnv(repo = repo) {
            StoryViewerContent(
                state = baseState(repo, stories, "user-mina", story.id, progress = 0.38f),
            )
        }
    }

    @Test
    fun storyPollUnvoted() = shot("story_poll_unvoted") {
        val repo = demoRepo()
        val stories = repo.state.value!!.stories
        val story = stories.first { it.id == "story-suki-poll" }
        UiEnv(repo = repo) {
            StoryViewerContent(
                state = baseState(
                    repo = repo,
                    stories = stories,
                    authorId = "user-suki",
                    storyId = story.id,
                    progress = 0.42f,
                    poll = pollUi(story),
                ),
            )
        }
    }

    @Test
    fun storyPollVoted() = shot("story_poll_voted") {
        val repo = demoRepo()
        val stories = repo.state.value!!.stories
        val story = stories.first { it.id == "story-suki-poll" }
        val poll = pollUi(story).copy(choice = 0, counts = listOf(4, 2, 1))
        UiEnv(repo = repo) {
            StoryViewerContent(
                state = baseState(
                    repo = repo,
                    stories = stories,
                    authorId = "user-suki",
                    storyId = story.id,
                    progress = 0.68f,
                    poll = poll,
                ),
            )
        }
    }

    @Test
    fun storyOwnMenu() = shot("story_own_menu") {
        val repo = demoRepo()
        val stories = repo.state.value!!.stories
        val story = stories.first { it.id == "story-me-1" }
        UiEnv(repo = repo) {
            Box(modifier = Modifier.fillMaxSize()) {
                StoryViewerContent(
                    state = baseState(
                        repo = repo,
                        stories = stories,
                        authorId = "user-me",
                        storyId = story.id,
                        progress = 0.5f,
                        isOwn = true,
                    ),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 72.dp, end = 12.dp),
                ) {
                    OwnStoryMenu(
                        pinned = true,
                        isPublic = true,
                        hasCollaborators = false,
                        onViewers = {},
                        onTogglePin = {},
                        onToggleAudience = {},
                        onShare = {},
                        onCollaborators = {},
                        onDelete = {},
                    )
                }
            }
        }
    }

    @Test
    fun storyViewers() = shot("story_viewers") {
        val repo = demoRepo()
        val stories = repo.state.value!!.stories
        val story = stories.first { it.id == "story-me-1" }
        val state = repo.state.value!!
        val viewers = listOf(
            state.friends.first { it.username == "minao" } to FIXED_NOW - 16 * 60,
            state.friends.first { it.username == "theol" } to FIXED_NOW - 21 * 60,
            state.friends.first { it.username == "sukitan" } to FIXED_NOW - 2 * 60,
        )
        UiEnv(repo = repo) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                StoryViewerContent(
                    state = baseState(
                        repo = repo,
                        stories = stories,
                        authorId = "user-me",
                        storyId = story.id,
                        progress = 0.5f,
                        isOwn = true,
                    ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f)),
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(min = 360.dp),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (story.id.isNotEmpty()) {
                            Box(modifier = Modifier.height(8.dp))
                        }
                        ViewersSheetContent(
                            state = ViewersUi.Loaded(viewers),
                            nowSeconds = FIXED_NOW,
                            onClose = {},
                            onRetry = {},
                        )
                    }
                }
            }
        }
    }

    @Test
    fun storyMusicChip() = shot("story_music_chip") {
        val repo = demoRepo()
        val stories = repo.state.value!!.stories
        val story = stories.first { it.id == "story-ines-song" }
        UiEnv(repo = repo) {
            StoryViewerContent(
                state = baseState(
                    repo = repo,
                    stories = stories,
                    authorId = "user-ines",
                    storyId = story.id,
                    progress = 0.3f,
                    song = SongChipUi(
                        title = "Sea Glass",
                        artist = "Mira Vale",
                        url = "https://music.apple.com/us/song/1468058171",
                    ),
                ),
            )
        }
    }

    @Test
    fun storyWidePhotoClipsTheFittedImage() = shot("story_wide_photo") {
        val repo = demoRepo()
        val width = 450
        val height = 1000
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.rgb(0, 160, 190)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = android.graphics.Color.rgb(255, 210, 80)
        canvas.drawCircle(width / 2f, height * 0.4f, width * 0.42f, paint)
        paint.color = android.graphics.Color.rgb(235, 95, 90)
        canvas.drawRect(0f, 0f, width.toFloat(), height * 0.18f, paint)
        canvas.drawRect(0f, height * 0.82f, width.toFloat(), height.toFloat(), paint)
        val story = Story(
            id = "story-wide-photo",
            author = "user-mina",
            image = "demo-photo",
            score = 4,
            vote = 0,
            public = true,
            created = ApolloTime(FIXED_NOW - 3600),
            viewed = false,
            viewCount = 9,
        )
        val stories = listOf(story) + repo.state.value!!.stories
        UiEnv(repo = repo) {
            StoryViewerContent(
                state = baseState(
                    repo = repo,
                    stories = stories,
                    authorId = "user-mina",
                    storyId = story.id,
                    progress = 0.3f,
                    media = StoryMediaUi.Photo(bitmap, ready = true),
                ),
            )
        }
    }

    @Test
    fun storyMediaError() = shot("story_media_error") {
        val repo = demoRepo()
        val photoStory = Story(
            id = "story-photo-error",
            author = "user-mina",
            image = "demo-photo",
            score = 5,
            vote = 0,
            public = true,
            created = ApolloTime(FIXED_NOW - 3600),
            viewed = false,
            viewCount = 12,
        )
        val stories = listOf(photoStory) + repo.state.value!!.stories
        UiEnv(repo = repo) {
            StoryViewerContent(
                state = baseState(
                    repo = repo,
                    stories = stories,
                    authorId = "user-mina",
                    storyId = photoStory.id,
                    progress = 0.2f,
                    media = StoryMediaUi.Error,
                    poster = null,
                ),
            )
        }
    }
}
