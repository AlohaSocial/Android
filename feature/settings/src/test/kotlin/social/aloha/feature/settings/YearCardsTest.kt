// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import social.aloha.core.model.AnnualHashtag
import social.aloha.core.model.AnnualReport

class YearCardsTest {
    @Test
    fun `a quiet year has its first and last cards and its numbers, nothing it does not hold`() {
        val quiet = AnnualReport(year = 2026)
        assertEquals(listOf(YearCard.Opening, YearCard.Numbers, YearCard.Closing), yearCards(quiet, emptyList()))
    }

    @Test
    fun `hashtags come at most five to a card, and top posts get a card of their own`() {
        val tags = (1..7).map { AnnualHashtag("tag$it", it) }
        val report = AnnualReport(year = 2026).let { it.copy(data = it.data.copy(topHashtags = tags)) }
        val post = TopPost(TopKind.Boosts, "1", "Hello")
        val cards = yearCards(report, listOf(post))
        assertEquals(YearCard.Hashtags(tags.take(5)), cards[2])
        assertEquals(YearCard.TopPosts(listOf(post)), cards[3])
    }
}
