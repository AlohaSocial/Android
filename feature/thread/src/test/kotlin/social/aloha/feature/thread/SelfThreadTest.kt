// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.thread

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import social.aloha.core.html.RichTextCache
import social.aloha.core.testing.StatusSamples
import social.aloha.core.ui.RichTextColors
import social.aloha.core.ui.StatusRowMapper

class SelfThreadTest {
    private val mapper = StatusRowMapper(RichTextCache(), RichTextColors(Color.Blue, Color.Gray, Color.LightGray))

    private fun post(
        id: String,
        author: String,
        depth: Int,
        focused: Boolean = false,
        words: Int = 0,
    ): ThreadItem.Post {
        val text = List(words) { "word" }.joinToString(" ")
        val sample = if (words > 0) StatusSamples.post("<p>$text</p>") else StatusSamples.post()
        val status = sample.copy(id = id, account = sample.account.copy(id = author))
        return ThreadItem.Post(mapper.map(status, null), focused, depth)
    }

    @Test
    fun `the author's own posts above, the focused one and their replies to themselves below make the article`() {
        val items = listOf(
            post("0", "b", 0),
            post("1", "a", 0),
            post("2", "a", 0, focused = true),
            post("r", "b", 1),
            post("rr", "a", 2),
            post("3", "a", 1),
            post("4", "a", 2),
            post("x", "b", 1),
            post("5", "a", 2),
        )
        assertEquals(listOf("1", "2", "3", "4"), selfThread(items).map { it.statusId })
    }

    @Test
    fun `a lone post is no article`() {
        assertEquals(1, selfThread(listOf(post("1", "a", 0, focused = true), post("r", "b", 1))).size)
    }

    @Test
    fun `a long post alone reads as an article, a short one does not`() {
        assertNull(articleOf(listOf(post("1", "a", 0, focused = true, words = 299))))
        val long = checkNotNull(articleOf(listOf(post("1", "a", 0, focused = true, words = 300))))
        assertEquals(300, wordsIn(long))
    }

    @Test
    fun `reading time rounds up, and is at least a minute`() {
        assertEquals(1, readingMinutes(0))
        assertEquals(1, readingMinutes(230))
        assertEquals(2, readingMinutes(231))
    }
}
