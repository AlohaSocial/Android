// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import social.aloha.core.data.compose.DraftPoll
import social.aloha.core.data.compose.DraftPost
import social.aloha.core.data.compose.DraftSegment
import social.aloha.core.model.Visibility

class PollCountdownTest {
    private val poll = DraftPoll(listOf("Yes", "No"), seconds = 3600)
    private val post = DraftPost(
        segments = listOf(DraftSegment(text = "Lunch?", sent = "Lunch? 🎲"), DraftSegment("More")),
        poll = poll,
        postedIds = listOf("10", "11"),
    )

    @Test
    fun `a sent poll closes its length after now, on the opening post`() {
        assertEquals(PollClosing("10", 1_000L + 3_600_000L, "Lunch? 🎲"), pollClosing(post, now = 1_000L))
    }

    @Test
    fun `a poll under a content warning shows the warning`() {
        assertEquals("Food", pollClosing(post.copy(spoiler = "Food"), now = 0)?.question)
    }

    @Test
    fun `a poll for followers or the people mentioned keeps its question off the lock screen`() {
        assertFalse(checkNotNull(pollClosing(post, 0)).private)
        assertFalse(checkNotNull(pollClosing(post.copy(visibility = Visibility.Unlisted), 0)).private)
        assertTrue(checkNotNull(pollClosing(post.copy(visibility = Visibility.Private), 0)).private)
        assertTrue(checkNotNull(pollClosing(post.copy(visibility = Visibility.Direct), 0)).private)
    }

    @Test
    fun `no countdown without a poll, for a scheduled post, or before the post is out`() {
        assertNull(pollClosing(post.copy(poll = null), 0))
        assertNull(pollClosing(post.copy(scheduledAt = Instant.EPOCH), 0))
        assertNull(pollClosing(post.copy(postedIds = emptyList()), 0))
    }
}
