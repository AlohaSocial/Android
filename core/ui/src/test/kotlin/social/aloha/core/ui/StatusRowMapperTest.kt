// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import androidx.compose.ui.graphics.Color
import java.time.Duration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import social.aloha.core.html.RichTextCache
import social.aloha.core.model.Card
import social.aloha.core.model.CustomEmoji
import social.aloha.core.model.QuotedStatus
import social.aloha.core.model.StatusArticle
import social.aloha.core.model.Visibility
import social.aloha.core.testing.StatusSamples
import social.aloha.core.testing.StatusSamples.NOW
import social.aloha.core.ui.StatusRowUi.ContextLine

class StatusRowMapperTest {
    private val mapper = StatusRowMapper(RichTextCache(), RichTextColors(Color.Blue, Color.Gray, Color.LightGray))

    @Test
    fun `a boost is drawn as what it boosts, with who boosted it above`() {
        val row = mapper.map(StatusSamples.boost, viewerAccountId = null)
        assertEquals("20", row.rowId)
        assertEquals("10", row.statusId)
        val boost = StatusSamples.boost
        assertEquals(ContextLine.BoostedBy("Bob", boost.account.avatar, boost.createdAt), row.context)
        assertEquals("Alice Example", row.author.plainName)
    }

    @Test
    fun `a boosted reply says both on one line`() {
        val boostedReply = StatusSamples.boost.copy(reblog = StatusSamples.reply)
        val context = mapper.map(boostedReply, null).context as ContextLine.BoostedBy
        assertEquals(ContextLine.ReplyingTo("@bob@other.social"), context.reply)
    }

    @Test
    fun `a reply names who it replies to, and a reply to oneself is a continued thread`() {
        assertEquals(ContextLine.ReplyingTo("@bob@other.social"), mapper.map(StatusSamples.reply, null).context)
        assertEquals(ContextLine.ContinuedThread, mapper.map(StatusSamples.selfReply, null).context)
        val unnamed = StatusSamples.reply.copy(mentions = emptyList())
        assertEquals(ContextLine.Replying, mapper.map(unnamed, null).context)
    }

    @Test
    fun `a post of a lone emoji is drawn large, a boost of one too, and a sentence is not`() {
        val party = StatusSamples.post("<p>🎉</p>")
        assertTrue(mapper.map(party, null).largeEmoji)
        assertTrue(mapper.map(StatusSamples.boost.copy(reblog = party), null).largeEmoji)
        assertFalse(mapper.map(StatusSamples.post(), null).largeEmoji)
    }

    @Test
    fun `a long-form post heads its row with the title, without the copy at the top of its text`() {
        val article = StatusSamples.post("<h2>On tides</h2><p>Body</p>").copy(article = StatusArticle("On tides"))
        val row = mapper.map(StatusSamples.boost.copy(reblog = article), null)
        assertEquals("On tides", row.articleTitle)
        assertEquals("Body", row.plainText)
        assertEquals("Body", row.body.text)
        val plain = mapper.map(StatusSamples.post("<h2>On tides</h2><p>Body</p>"), null)
        assertNull(plain.articleTitle)
        assertTrue(plain.plainText.startsWith("On tides"))
    }

    @Test
    fun `a quoted long-form post keeps its whole text in the excerpt`() {
        val article = StatusSamples.post("<h2>On tides</h2><p>Body</p>").copy(article = StatusArticle("On tides"))
        val row = mapper.map(StatusSamples.post().copy(quote = QuotedStatus("accepted", article)), null)
        assertTrue(checkNotNull(row.quote).excerpt.text.startsWith("On tides"))
    }

    @Test
    fun `a thread asks for no context line at all`() {
        assertNull(mapper.map(StatusSamples.boost, null, showContext = false).context)
    }

    @Test
    fun `a pinned post says so, but a boost says who boosted first`() {
        assertEquals(ContextLine.Pinned, mapper.map(StatusSamples.post().copy(pinned = true), null).context)
        val pinnedBoost = StatusSamples.boost.copy(reblog = StatusSamples.post().copy(pinned = true))
        assertTrue(mapper.map(pinnedBoost, null).context is ContextLine.BoostedBy)
    }

    @Test
    fun `a link card is left out next to media, which already shows what the post is about`() {
        val card = Card(url = "https://news.example/")
        assertEquals(card, mapper.map(StatusSamples.post().copy(card = card), null).card)
        assertNull(mapper.map(StatusSamples.sensitive.copy(card = card), null).card)
        assertNull(mapper.map(StatusSamples.post().copy(card = Card(url = null)), null).card)
    }

    @Test
    fun `the reader's own posts are told apart by the server account id`() {
        assertTrue(mapper.map(StatusSamples.post(), viewerAccountId = "1").isOwn)
        assertFalse(mapper.map(StatusSamples.post(), viewerAccountId = "2").isOwn)
        assertFalse(mapper.map(StatusSamples.boost, viewerAccountId = "2").isOwn)
    }

    @Test
    fun `a withdrawn quote says so instead of showing the post`() {
        val withdrawn = StatusSamples.post().copy(quote = QuotedStatus("revoked"))
        assertTrue(mapper.map(withdrawn, null).quoteWithdrawn)
        assertNull(mapper.map(withdrawn, null).quote)
        assertEquals("30", mapper.map(StatusSamples.quoting, null).quote?.statusId)
    }

    @Test
    fun `a display name keeps its custom emoji as a slot`() {
        val named = StatusSamples.post().copy(
            account = StatusSamples.alice.copy(
                displayName = "Alice :wave:",
                emojis = listOf(CustomEmoji("wave", "https://x/wave.png")),
            ),
        )
        val row = mapper.map(named, null)
        assertEquals("Alice :wave:", row.author.name.text)
        assertEquals(emojiSlot("wave"), row.author.name.getStringAnnotations(0, row.author.name.length).single().item)
    }

    @Test
    fun `a content warning is rendered apart from the body`() {
        val row = mapper.map(StatusSamples.spoiler, null)
        assertEquals("Spoilers for the finale", row.spoiler?.text)
        assertNull(mapper.map(StatusSamples.post(), null).spoiler)
    }
}

class PostAgeTest {
    @Test
    fun `a post dated ahead of the phone, or under a minute old, is now`() {
        assertEquals(PostAge.Now, PostAge.of(NOW.plusSeconds(600), NOW))
        assertEquals(PostAge.Now, PostAge.of(NOW.minusSeconds(59), NOW))
    }

    @Test
    fun `older posts count minutes, hours and days, and a week on show their date`() {
        assertEquals(PostAge.Ago(5, PostAge.Unit.Minutes), PostAge.of(NOW.minusSeconds(300), NOW))
        assertEquals(PostAge.Ago(2, PostAge.Unit.Hours), PostAge.of(NOW.minus(Duration.ofMinutes(150)), NOW))
        assertEquals(PostAge.Ago(6, PostAge.Unit.Days), PostAge.of(NOW.minus(Duration.ofDays(6)), NOW))
        assertEquals(PostAge.On(NOW.minus(Duration.ofDays(8))), PostAge.of(NOW.minus(Duration.ofDays(8)), NOW))
    }
}

class StatusChoicesTest {
    @Test
    fun `a single-choice poll holds one answer, a multiple-choice one toggles`() {
        assertEquals(listOf(2), toggled(listOf(0), 2, multiple = false))
        assertEquals(listOf(0, 2), toggled(listOf(2), 0, multiple = true))
        assertEquals(listOf(2), toggled(listOf(0, 2), 0, multiple = true))
    }

    @Test
    fun `the author's own menu has edit and delete, anyone else's has report`() {
        val mapper = StatusRowMapper(RichTextCache(), RichTextColors(Color.Blue, Color.Gray, Color.LightGray))
        val own = menuItems(mapper.map(StatusSamples.post(), viewerAccountId = "1")).map { it.first }
        val theirs = menuItems(mapper.map(StatusSamples.post(), viewerAccountId = "2")).map { it.first }
        assertTrue(StatusMenuItem.Delete in own && StatusMenuItem.Report !in own)
        assertTrue(StatusMenuItem.Report in theirs && StatusMenuItem.Delete !in theirs)
        // a collection takes only the author's own posts, and only ones with pictures
        assertTrue(StatusMenuItem.AddToCollection !in own)
        val gallery = menuItems(mapper.map(StatusSamples.gallery, viewerAccountId = "1")).map { it.first }
        val theirGallery = menuItems(mapper.map(StatusSamples.gallery, viewerAccountId = "2")).map { it.first }
        assertTrue(StatusMenuItem.AddToCollection in gallery && StatusMenuItem.AddToCollection !in theirGallery)
    }

    @Test
    fun `only the quoted author may detach a quote, and only the author picks who may quote`() {
        val mapper = StatusRowMapper(RichTextCache(), RichTextColors(Color.Blue, Color.Gray, Color.LightGray))
        val quotedAuthor = menuItems(mapper.map(StatusSamples.quoting, viewerAccountId = "2")).map { it.first }
        val bystander = menuItems(mapper.map(StatusSamples.quoting, viewerAccountId = "3")).map { it.first }
        val own = menuItems(mapper.map(StatusSamples.quoting, viewerAccountId = "1")).map { it.first }
        assertTrue(StatusMenuItem.DetachQuote in quotedAuthor && StatusMenuItem.DetachQuote !in bystander)
        assertTrue(StatusMenuItem.QuotePolicy in own && StatusMenuItem.QuotePolicy !in quotedAuthor)
    }

    @Test
    fun `only a public or unlisted post is shared as an image`() {
        val mapper = StatusRowMapper(RichTextCache(), RichTextColors(Color.Blue, Color.Gray, Color.LightGray))
        fun items(visibility: Visibility) =
            menuItems(mapper.map(StatusSamples.post().copy(visibility = visibility), viewerAccountId = "2"))
                .map { it.first }
        assertTrue(StatusMenuItem.ShareImage in items(Visibility.Public))
        assertTrue(StatusMenuItem.ShareImage in items(Visibility.Unlisted))
        assertTrue(StatusMenuItem.ShareImage !in items(Visibility.Private))
        assertTrue(StatusMenuItem.ShareImage !in items(Visibility.Direct))
    }
}
