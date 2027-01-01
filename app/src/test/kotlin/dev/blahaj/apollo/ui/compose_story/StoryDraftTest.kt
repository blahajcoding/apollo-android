package dev.blahaj.apollo.ui.compose_story

import dev.blahaj.apollo.client.StoryPoll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryDraftTest {
    @Test
    fun layerTransformMapsToSameFractionsOnPreviewAndBake() {
        val previewW = 360f
        val previewH = 640f
        val bakeW = 1080f
        val bakeH = 1920f
        val layer = StoryLayer(
            id = "l1",
            kind = LAYER_TEXT,
            text = "Hello",
            x = 0.25,
            y = 0.75,
            scale = 1.5,
            rotation = -30.0,
            font = 0,
        )
        val previewCenter = layerCenterPx(layer.x, layer.y, previewW, previewH)
        val bakeCenter = layerCenterPx(layer.x, layer.y, bakeW, bakeH)
        assertEquals(previewCenter.x * 3f, bakeCenter.x, 0.01f)
        assertEquals(previewCenter.y * 3f, bakeCenter.y, 0.01f)

        val previewOrigin = layerTranslationPx(layer.x, layer.y, 100f, 50f, previewW, previewH)
        val bakeOrigin = layerTranslationPx(layer.x, layer.y, 300f, 150f, bakeW, bakeH)
        assertEquals(previewOrigin.x * 3f, bakeOrigin.x, 0.01f)
        assertEquals(previewOrigin.y * 3f, bakeOrigin.y, 0.01f)
        assertEquals(-30.0, layer.rotation, 0.0)
        assertEquals(layerTextSizePx(previewW, layer.scale, layer.font) * 3f, layerTextSizePx(bakeW, layer.scale, layer.font), 0.01f)

        val moved = fractionFromDrag(0.5, 0.5, 36f, -64f, previewW, previewH)
        assertEquals(0.6f, moved.x, 0.001f)
        assertEquals(0.4f, moved.y, 0.001f)
        val draggedInBake = fractionFromDrag(0.5, 0.5, 108f, -192f, bakeW, bakeH)
        assertEquals(moved.x, draggedInBake.x, 0.001f)
        assertEquals(moved.y, draggedInBake.y, 0.001f)

        assertEquals(0.5 to true, snapToCenter(0.51))
        assertEquals(0.7 to false, snapToCenter(0.7))
        assertEquals(223.2f, 360f * POLL_WIDTH_FRACTION, 0.01f)
        assertEquals(669.6f, 1080f * POLL_WIDTH_FRACTION, 0.01f)
    }

    @Test
    fun bakePlanSkipsPollAndTextOnlyRuleHolds() {
        val poll = DraftPoll(question = "Coffee?", options = listOf("Yes", "No"))
        val draft = StoryDraft(
            id = "d1",
            backgroundImagePath = "photo.jpg",
            layers = listOf(
                StoryLayer(id = "t", kind = LAYER_TEXT, text = "One", x = 0.3, y = 0.4),
                StoryLayer(id = "p", kind = LAYER_PHOTO, imagePath = "layer.jpg", x = 0.6, y = 0.7, rotation = 12.0),
            ),
            poll = poll,
        )
        val plan = bakePlan(draft)
        assertTrue(plan.background is BakeBackground.Image)
        assertEquals(2, plan.items.size)
        val text = plan.items[0] as BakeItem.TextItem
        assertEquals("One", text.text)
        assertEquals(0.3, text.x, 0.0)
        assertEquals(BACKDROP_NONE, text.backdrop)
        val photo = plan.items[1] as BakeItem.PhotoItem
        assertEquals("layer.jpg", photo.path)
        assertEquals(12.0, photo.rotation, 0.0)

        val pollOnly = StoryDraft(id = "d2", poll = poll)
        val pollPlan = bakePlan(pollOnly)
        assertTrue(pollPlan.background is BakeBackground.Plain)
        assertTrue(pollPlan.items.isEmpty())
        assertFalse(pollPlan.items.any { it is BakeItem.TextItem && it.text.contains("Coffee") })

        val layoutDraft = StoryDraft(id = "d3", backgroundImagePath = "photo.jpg", layout = DraftLayout(1, "Caption", 3))
        val layoutPlan = bakePlan(layoutDraft)
        assertTrue(layoutPlan.background is BakeBackground.Screenshot)
        assertEquals(3, (layoutPlan.background as BakeBackground.Screenshot).layout.option)

        val plainText = StoryDraftFactory.textDraft("d4", "c4", "Hello", font = 0, align = 1, ink = 0)
        assertTrue(shouldSendTextOnly(plainText))
        assertFalse(shouldSendTextOnly(StoryDraftFactory.textDraft("d5", "c5", "Hello", font = 1, align = 1, ink = 0)))
        assertFalse(shouldSendTextOnly(StoryDraftFactory.textDraft("d6", "c6", "Hello", font = 0, align = 0, ink = 0)))
        assertFalse(shouldSendTextOnly(StoryDraftFactory.textDraft("d7", "c7", "Hello", font = 0, align = 1, ink = 2)))
        assertFalse(shouldSendTextOnly(plainText.copy(backgroundImagePath = "photo.jpg")))
        assertFalse(shouldSendTextOnly(plainText.copy(layers = plainText.layers + StoryLayer("t2", LAYER_TEXT, text = "Two"))))
        assertEquals("Hello\nTwo", overlayText(plainText.copy(layers = plainText.layers + StoryLayer("t2", LAYER_TEXT, text = "Two"))))
        assertNull(overlayText(StoryDraft(id = "empty")))
    }
}
