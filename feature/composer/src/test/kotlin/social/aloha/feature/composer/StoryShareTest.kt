// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import social.aloha.core.network.ApiError
import social.aloha.core.network.Refusal

class StoryShareTest {
    private val picture = Attachment("a", file = null, fileName = "beach.jpg", mimeType = "image/jpeg")
    private val document = Attachment("b", file = null, fileName = "notes.pdf", mimeType = "application/pdf")

    private fun fits(
        segments: List<String> = listOf("Sunset"),
        media: List<Attachment> = listOf(picture),
        alone: Boolean = true,
        card: Boolean = false,
    ) = StoryShare.fits(segments, media, alone, card)

    @Test
    fun `one picture with a short caption, or the words alone as a card, is a story`() {
        assertTrue(fits())
        assertTrue(fits(media = emptyList(), card = true))
    }

    @Test
    fun `a card story holds nothing but its words, and a picture story is no card`() {
        assertFalse(fits(card = true))
        assertFalse(fits(media = emptyList()))
    }

    @Test
    fun `a file, two pictures, a thread, a post not alone or a long caption is no story`() {
        assertFalse(fits(media = listOf(document)))
        assertFalse(fits(media = listOf(picture, picture)))
        assertFalse(fits(segments = listOf("One", "Two")))
        assertFalse(fits(alone = false))
        assertFalse(fits(segments = listOf("x".repeat(501))))
    }

    @Test
    fun `a reply, an edit or a post written again is not a story's to be`() {
        assertTrue(ComposerUiState().fresh)
        assertFalse(ComposerUiState(editing = true).fresh)
        assertFalse(ComposerUiState(replaces = "9").fresh)
    }

    @Test
    fun `a sticker starts in the middle, holds sixty characters and is never blank`() {
        val words = checkNotNull(StorySticker.of("  " + "x".repeat(70), emoji = false))
        assertEquals(StorySticker.TEXT_LIMIT, words.text.length)
        assertEquals(0.5f to 0.5f, words.x to words.y)
        assertNull(StorySticker.of(" ", emoji = false))
    }

    @Test
    fun `a sticker's limit never cuts an emoji in half`() {
        val words = "a".repeat(StorySticker.TEXT_LIMIT - 1) + "🔥"
        assertEquals("a".repeat(StorySticker.TEXT_LIMIT - 1), StorySticker.limited(words))
        assertEquals("a".repeat(StorySticker.TEXT_LIMIT - 1), StorySticker.of(words, emoji = false)?.text)
        assertEquals("🔥🔥", StorySticker.limited("🔥🔥"))
    }

    @Test
    fun `a sticker moves but stays on the picture`() {
        val sticker = checkNotNull(StorySticker.of("🔥", emoji = true))
        val moved = sticker.moved(0.25f, -0.25f)
        assertEquals(0.75f to 0.25f, moved.x to moved.y)
        val pushed = sticker.moved(2f, -2f)
        assertEquals((1 - 0.05f) to 0.05f, pushed.x to pushed.y)
    }

    @Test
    fun `stories at the server's limit say the limit, and any other refusal keeps the server's words`() {
        val full = ApiError.Unprocessable("already has 3 live shorts", Refusal("shorts-full", mapOf("limit" to "3")))
        assertEquals(PostFailure.StoriesFull(3), failureOf(full))
        assertEquals(PostFailure.Refused("too long"), failureOf(ApiError.Unprocessable("too long")))
        val noLimit = ApiError.Unprocessable("full", Refusal("shorts-full"))
        assertEquals(PostFailure.Refused("full"), failureOf(noLimit))
        val other = ApiError.Unprocessable("no", Refusal("something-new", mapOf("limit" to "3")))
        assertEquals(PostFailure.Refused("no"), failureOf(other))
    }
}
