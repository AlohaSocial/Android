// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import social.aloha.core.html.RichTextCache
import social.aloha.core.model.AttachmentKind
import social.aloha.core.model.MediaAttachment
import social.aloha.core.model.Poll
import social.aloha.core.testing.StatusSamples

class PostImageContentTest {
    private val mapper = StatusRowMapper(RichTextCache(), RichTextColors(Color.Blue, Color.Gray, Color.LightGray))
    private val picture = MediaAttachment("m", AttachmentKind.Image, url = "https://example.social/m.png")
    private val poll = Poll("p")
    private val post = StatusSamples.post("<p>Sunset</p>").copy(mediaAttachments = listOf(picture), poll = poll)

    private fun content(status: social.aloha.core.model.Status) = PostImageContent.of(mapper.map(status, null))

    @Test
    fun `a post shows its words, picture and poll`() {
        val shown = content(post)
        assertEquals("Sunset", shown.text)
        assertEquals(picture.url, shown.pictureUrl)
        assertEquals(poll, shown.poll)
        assertNull(shown.notice)
    }

    @Test
    fun `a content warning keeps back the words, the picture and the poll`() {
        val shown = content(post.copy(spoilerText = "Eye strain"))
        assertEquals("Eye strain", shown.spoiler)
        assertEquals("", shown.text)
        assertNull(shown.pictureUrl)
        assertNull(shown.poll)
        assertEquals(R.string.post_image_warned, shown.notice)
    }

    @Test
    fun `a sensitive picture stays out while the words show`() {
        val shown = content(post.copy(sensitive = true))
        assertEquals("Sunset", shown.text)
        assertNull(shown.pictureUrl)
        assertEquals(R.string.post_image_sensitive, shown.notice)
    }
}
