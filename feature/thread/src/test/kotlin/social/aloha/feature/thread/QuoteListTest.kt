// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.thread

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.navigation.StatusListKind
import social.aloha.core.testing.StatusSamples

class QuoteListTest {
    private val quoting = ServerCapabilities.minimal("https://cloud.example/").copy(quotePosts = true)

    @Test
    fun `the quotes button carries the number the server gives, and goes when it says there are none`() {
        val post = StatusSamples.post()
        assertEquals(3, ThreadPresentation.lists(post.copy(quotesCount = 3), quoting)[StatusListKind.Quotes])
        assertEquals(true, StatusListKind.Quotes in ThreadPresentation.lists(post, quoting))
        assertFalse(StatusListKind.Quotes in ThreadPresentation.lists(post.copy(quotesCount = 0), quoting))
    }
}
