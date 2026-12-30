package dev.blahaj.apollo.ui.compose_story

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryDraftStoreTest {
    @Test
    fun draftRestoresAcrossStoreInstancesAndDeletesOwnedMediaOnly() {
        val root = Files.createTempDirectory("apollo-drafts-test").toFile()
        val store = StoryDraftStore(File(root, "stories"))
        val media = store.newMediaFile("jpg")
        media.writeBytes(byteArrayOf(1, 2, 3, 4))
        val outside = File(root, "outside.jpg").apply { writeBytes(byteArrayOf(9, 9)) }
        val draft = StoryDraft(
            id = "draft-1",
            clientId = "client-9",
            backgroundImagePath = media.absolutePath,
            backgroundExifRotation = 90,
            backgroundMirrored = true,
            backgroundZoom = 1.4,
            backgroundFit = BACKGROUND_FIT,
            backgroundOffsetX = 0.1,
            backgroundOffsetY = -0.2,
            layers = listOf(
                StoryLayer("text-1", LAYER_TEXT, text = "Sunday", x = 0.4, y = 0.6, scale = 1.2, rotation = 15.0, ink = 2),
                StoryLayer("photo-1", LAYER_PHOTO, imagePath = outside.absolutePath, x = 0.7, y = 0.3),
            ),
            poll = DraftPoll(question = "Tea?", options = listOf("Yes", "No"), x = 0.5, y = 0.4, rotation = -6.0, aspect = 0.8),
            song = DraftSong(songLink = "apple:us:123", country = "us", trackId = "123", title = "Song", artist = "Artist", appleMusicUrl = "https://music.apple.com/us/song/123"),
            isPublic = true,
            layout = DraftLayout(background = 2, caption = "Caption", option = 3),
        )
        store.save(draft)
        assertTrue(File(File(root, "stories/drafts"), "draft-1.json").isFile)
        val json = File(File(root, "stories/drafts"), "draft-1.json").readText()
        assertTrue(json.contains(media.absolutePath))
        assertFalse(json.contains("bitmap", ignoreCase = true))

        val restored = StoryDraftStore(File(root, "stories")).load("draft-1")
        assertNotNull(restored)
        assertEquals(draft, restored)
        assertNull(StoryDraftStore(File(root, "stories")).load("missing"))

        val copySource = byteArrayOf(5, 6, 7)
        val copied = store.copyToMedia(copySource.inputStream(), "png")
        assertEquals("png", copied.extension)
        assertTrue(copied.readBytes().contentEquals(copySource))

        store.delete(draft)
        assertNull(store.load("draft-1"))
        assertFalse(media.exists())
        assertTrue(outside.exists())
        outside.delete()
        root.deleteRecursively()
    }

    @Test
    fun draftsOlderThanSevenDaysArePrunedOnStoreStart() {
        val root = Files.createTempDirectory("apollo-drafts-prune").toFile()
        val directory = File(root, "stories")
        val store = StoryDraftStore(directory)
        val media = store.newMediaFile("jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val old = StoryDraft(id = "old-draft", backgroundImagePath = media.absolutePath)
        store.save(old)
        val oldFile = File(File(directory, "drafts"), "old-draft.json")
        oldFile.setLastModified(System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000)
        val fresh = StoryDraft(id = "fresh-draft")
        store.save(fresh)

        val restarted = StoryDraftStore(directory)
        assertNull(restarted.load("old-draft"))
        assertFalse(media.exists())
        assertNotNull(restarted.load("fresh-draft"))
        root.deleteRecursively()
    }
}
