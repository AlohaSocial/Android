// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import social.aloha.core.model.AttachmentKind
import social.aloha.core.model.MediaAttachment
import social.aloha.core.testing.StatusSamples

class PhotoFrameTest {
    private val picture = MediaAttachment("m", AttachmentKind.Image, url = "https://example.social/m.png")
    private val video = MediaAttachment("v", AttachmentKind.Video, url = "https://example.social/v.mp4")

    @Test
    fun `the frame shows the newest picture neither behind a warning nor sensitive, a boost's too`() {
        val text = StatusSamples.post().copy(id = "1")
        val warned = StatusSamples.post().copy(id = "2", spoilerText = "cw", mediaAttachments = listOf(picture))
        val sensitive = StatusSamples.post().copy(id = "3", sensitive = true, mediaAttachments = listOf(picture))
        val filmed = StatusSamples.post().copy(id = "4", mediaAttachments = listOf(video))
        val shown = StatusSamples.post().copy(id = "5", mediaAttachments = listOf(video, picture))
        val boost = StatusSamples.boost.copy(id = "6", reblog = shown)
        val found = framedPicture(listOf(text, warned, sensitive, filmed, boost))
        assertEquals("5", found?.first?.id)
        assertEquals(picture, found?.second)
        assertNull(framedPicture(listOf(text, warned, sensitive, filmed)))
    }
}
