package dev.blahaj.apollo.ui.compose_story

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.blahaj.apollo.R
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.client.ResolvedAppleMusicSong
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import java.io.File
import org.junit.Test

class ComposeStoryScreenshotTest : ScreenshotTest() {
    private fun samplePhoto(name: String, top: Int, bottom: Int, accent: Int): Pair<String, ImageBitmap> {
        val dir = File(compose.activity.cacheDir, "shot_photos").apply { mkdirs() }
        val file = File(dir, name)
        val width = 540
        val height = 960
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.color = accent
        canvas.drawCircle(width * 0.72f, height * 0.28f, width * 0.22f, paint)
        paint.color = 0x66FFFFFF
        canvas.drawRoundRect(RectF(width * 0.1f, height * 0.56f, width * 0.55f, height * 0.78f), 36f, 36f, paint)
        file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
        return file.absolutePath to bitmap.asImageBitmap()
    }

    private fun editorDraft(photoPath: String): StoryDraft = StoryDraft(
        id = "draft-shot",
        clientId = "client-shot",
        backgroundImagePath = photoPath,
        isPublic = false,
        layers = listOf(
            StoryLayer(
                id = "text-1",
                kind = LAYER_TEXT,
                text = "Harbour walk today",
                x = 0.5,
                y = 0.72,
                scale = 1.0,
                rotation = 0.0,
                font = 0,
                ink = 0,
                align = 1,
            ),
        ),
    )

    @Test
    fun cameraPermission() = shot("camera_permission") {
        UiEnv(repo = demoRepo()) {
            CameraContent(
                permission = CameraPermissionState.NotGranted,
                flash = CameraFlash.Off,
                capturing = false,
                isDemo = true,
            )
        }
    }

    @Test
    fun textStory() = shot("text_story") {
        UiEnv(repo = demoRepo()) {
            StoryTextEditor(
                text = StoryTextState("Late light over the harbour"),
                friends = emptyList(),
                onClose = {},
                onDone = {},
                isDemo = true,
            )
        }
    }

    @Test
    fun textStoryMentions() = shot("text_story_mentions") {
        val repo = demoRepo()
        val friends = repo.state.value!!.friends.take(4)
        val text = "Met up with @"
        UiEnv(repo = repo) {
            StoryTextEditor(
                text = StoryTextState(text, align = 0),
                friends = friends,
                onClose = {},
                onDone = {},
                isDemo = true,
            )
        }
    }

    @Test
    fun editor() = shot("editor") {
        val (path, bitmap) = samplePhoto("editor_bg.jpg", 0xFF1D4E6B.toInt(), 0xFFE29A5C.toInt(), 0xFFF4D06F.toInt())
        val draft = editorDraft(path)
        UiEnv(repo = demoRepo()) {
            PhotoEditorContent(
                state = EditorState(
                    draft = draft,
                    isDemo = true,
                    previewBitmaps = mapOf(backgroundBitmapKey(path, 0, false) to bitmap),
                ),
            )
        }
    }

    @Test
    fun editorTyping() = shot("editor_typing") {
        val (path, bitmap) = samplePhoto("typing", 0xFF1D4E6B.toInt(), 0xFF0E2433.toInt(), 0xFFF4D06F.toInt())
        val draft = editorDraft(path)
        UiEnv(repo = demoRepo()) {
            PhotoEditorContent(
                state = EditorState(
                    draft = draft,
                    previewBitmaps = mapOf(backgroundBitmapKey(path, 0, false) to bitmap),
                    typing = true,
                    typingLayerId = draft.layers.firstOrNull { it.kind == LAYER_TEXT }?.id,
                ),
            )
            StoryTextEditor(
                text = StoryTextState("Sunset club", font = 1, align = 0, ink = 4),
                friends = emptyList(),
                onClose = {},
                onDone = {},
                onPhoto = true,
            )
        }
    }

    @Test
    fun editorOverflow() = shot("editor_overflow") {
        val (path, bitmap) = samplePhoto("editor_bg.jpg", 0xFF1D4E6B.toInt(), 0xFFE29A5C.toInt(), 0xFFF4D06F.toInt())
        val draft = editorDraft(path)
        UiEnv(repo = demoRepo()) {
            Box(modifier = Modifier.fillMaxSize()) {
                PhotoEditorContent(
                    state = EditorState(
                        draft = draft,
                        isDemo = true,
                        previewBitmaps = mapOf(backgroundBitmapKey(path, 0, false) to bitmap),
                    ),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 68.dp),
                ) {
                    EditorOverflowMenu(
                        layers = draft.layers,
                        hasPoll = false,
                        compact = false,
                        initialExpanded = null,
                    )
                }
            }
        }
    }

    @Test
    fun editorLayers() = shot("editor_layers") {
        val (path, bitmap) = samplePhoto("editor_bg.jpg", 0xFF1D4E6B.toInt(), 0xFFE29A5C.toInt(), 0xFFF4D06F.toInt())
        val draft = editorDraft(path).copy(
            layers = listOf(
                StoryLayer("text-1", LAYER_TEXT, text = "Harbour walk today", x = 0.5, y = 0.72),
                StoryLayer("text-2", LAYER_TEXT, text = "Golden hour", x = 0.5, y = 0.24),
            ),
        )
        UiEnv(repo = demoRepo()) {
            Box(modifier = Modifier.fillMaxSize()) {
                PhotoEditorContent(
                    state = EditorState(
                        draft = draft,
                        isDemo = true,
                        previewBitmaps = mapOf(backgroundBitmapKey(path, 0, false) to bitmap),
                    ),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 68.dp),
                ) {
                    EditorOverflowMenu(
                        layers = draft.layers,
                        hasPoll = false,
                        compact = false,
                        initialExpanded = EditorMenuSection.Layers,
                    )
                }
            }
        }
    }

    @Test
    fun pollSheet() = shot("poll_sheet") {
        val (path, bitmap) = samplePhoto("poll_bg.jpg", 0xFF1D4E6B.toInt(), 0xFFE29A5C.toInt(), 0xFFF4D06F.toInt())
        val draft = editorDraft(path).copy(
            poll = DraftPoll(question = "After the walk?", options = listOf("Coffee", "Pastries", "Both"), x = 0.5, y = 0.36),
        )
        UiEnv(repo = demoRepo()) {
            val scheme = MaterialTheme.colorScheme
            Box(modifier = Modifier.fillMaxSize()) {
                PhotoEditorContent(
                    state = EditorState(
                        draft = draft,
                        isDemo = true,
                        previewBitmaps = mapOf(backgroundBitmapKey(path, 0, false) to bitmap),
                    ),
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = scheme.surfaceContainer,
                ) {
                    Column(modifier = Modifier.padding(bottom = 24.dp)) {
                        Box(modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 16.dp)) {
                            IconButton(onClick = {}, modifier = Modifier.align(Alignment.CenterStart)) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = "Close",
                                    tint = scheme.onSurface,
                                )
                            }
                            Text(
                                text = "Poll",
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                modifier = Modifier.align(Alignment.Center),
                            )
                            Button(
                                onClick = {},
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                modifier = Modifier.align(Alignment.CenterEnd).height(40.dp),
                            ) { Text("Done") }
                        }
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            PollSheetContent(
                                question = "After the walk?",
                                options = listOf("Coffee", "Pastries", "Both"),
                                onQuestionChange = {},
                                onOptionsChange = {},
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun screenshotLayout() = shot("screenshot_layout") {
        val (_, bitmap) = samplePhoto("layout_bg.jpg", 0xFF24476B.toInt(), 0xFFE6A15C.toInt(), 0xFFF7D36F.toInt())
        UiEnv(repo = demoRepo()) {
            val scheme = MaterialTheme.colorScheme
            Surface(modifier = Modifier.fillMaxSize(), color = scheme.surfaceContainer) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = {}) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = scheme.onSurface,
                            )
                        }
                        Text(
                            text = "Screenshot layout",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        TextButton(onClick = {}) { Text("Apply") }
                    }
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        ScreenshotLayoutSheetContent(
                            layout = DraftLayout(background = 0, caption = "Harbour walk today", option = 0),
                            backgroundBitmap = bitmap,
                            onLayoutChange = {},
                        )
                    }
                }
            }
        }
    }

    @Test
    fun musicSheet() = shot("music_sheet") {
        val songs = listOf(
            ResolvedAppleMusicSong(
                songLink = "apple:us:9001",
                country = "us",
                trackId = "9001",
                appleMusicUrl = "https://music.apple.com/us/song/9001",
                trackName = "Harbour Lights",
                artistName = "Cedar & Salt",
            ),
            ResolvedAppleMusicSong(
                songLink = "apple:us:9002",
                country = "us",
                trackId = "9002",
                appleMusicUrl = "https://music.apple.com/us/song/9002",
                trackName = "Slow Sunday",
                artistName = "Mara Vell",
            ),
            ResolvedAppleMusicSong(
                songLink = "apple:us:9003",
                country = "us",
                trackId = "9003",
                appleMusicUrl = "https://music.apple.com/us/song/9003",
                trackName = "Paper Boats",
                artistName = "Theo North",
            ),
        )
        UiEnv(repo = demoRepo()) {
            val scheme = MaterialTheme.colorScheme
            Surface(modifier = Modifier.fillMaxSize(), color = scheme.surfaceContainer) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = {}) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = scheme.onSurface,
                            )
                        }
                        Text(
                            text = "Music",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        Button(
                            onClick = {},
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier.height(40.dp),
                        ) { Text("Done") }
                    }
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        MusicSheetContent(
                            selectedSong = null,
                            onSongChange = {},
                            initialTab = 0,
                            initialQuery = "harbour",
                            externalResults = songs,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun postFailed() = shot("post_failed") {
        val (path, bitmap) = samplePhoto("failed_bg.jpg", 0xFF1D4E6B.toInt(), 0xFFE29A5C.toInt(), 0xFFF4D06F.toInt())
        val draft = editorDraft(path)
        UiEnv(repo = demoRepo()) {
            PhotoEditorContent(
                state = EditorState(
                    draft = draft,
                    postError = "Couldn't reach Apollo. Check your connection and try again.",
                    canUndo = true,
                    isDemo = true,
                    previewBitmaps = mapOf(backgroundBitmapKey(path, 0, false) to bitmap),
                ),
            )
        }
    }
}
