// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.html.RichTextCache
import social.aloha.core.model.Poll
import social.aloha.core.model.PollOption
import social.aloha.core.testing.StatusSamples

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PostImagePainterTest {
    private val mapper = StatusRowMapper(RichTextCache(), RichTextColors(Color.Blue, Color.Gray, Color.LightGray))

    private fun paint(row: StatusRowUi) = PostImagePainter(
        ApplicationProvider.getApplicationContext(),
        row,
        PostImageContent.of(row),
        avatar = null,
        picture = null,
    ).paint()

    @Test
    fun `a post is drawn 1080 pixels wide, a poll making it taller`() {
        val poll = Poll("p", voted = true, votesCount = 3, options = listOf(PollOption("Yes", 2), PollOption("No", 1)))
        val plain = paint(mapper.map(StatusSamples.post("<p>Sunset</p>"), null))
        val polled = paint(mapper.map(StatusSamples.post("<p>Sunset</p>").copy(poll = poll), null))
        assertEquals(PostImagePainter.WIDTH, plain.width)
        assertTrue(polled.height > plain.height)
    }
}
