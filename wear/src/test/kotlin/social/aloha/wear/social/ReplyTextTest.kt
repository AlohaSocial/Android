// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.wear.social

import org.junit.Assert.assertEquals
import org.junit.Test
import social.aloha.core.model.Visibility

class ReplyTextTest {
    private val post = WatchPost(
        id = "1",
        author = "Kai",
        authorHandle = "kai@aloha.example",
        boostedBy = null,
        text = "Hi",
        warning = "",
        visibility = Visibility.Direct,
        favourited = false,
        boosted = false,
        bookmarked = false,
        mentions = listOf("me", "lani@other.example", "kai@aloha.example"),
    )

    @Test
    fun `a reply mentions the author and everyone mentioned, each once, but not the reader`() {
        assertEquals("@kai@aloha.example @lani@other.example Yes", replyText(post, "Yes", self = "me"))
    }

    @Test
    fun `the reader's own post is answered without mentioning themselves`() {
        val own = post.copy(authorHandle = "me", mentions = listOf("lani@other.example"))
        assertEquals("@lani@other.example Yes", replyText(own, "Yes", self = "me"))
    }
}
