// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import java.time.Instant
import social.aloha.core.html.RichTextCache
import social.aloha.core.html.StatusHtmlParser
import social.aloha.core.model.Account
import social.aloha.core.model.AllowedInteractions
import social.aloha.core.model.Card
import social.aloha.core.model.CustomEmoji
import social.aloha.core.model.MediaAttachment
import social.aloha.core.model.Poll
import social.aloha.core.model.Reaction
import social.aloha.core.model.ReplyApproval
import social.aloha.core.model.Status
import social.aloha.core.model.StatusEvent
import social.aloha.core.model.StatusPlace
import social.aloha.core.model.VideoCardInfo
import social.aloha.core.model.VideoDetails
import social.aloha.core.model.Visibility

/**
 * Everything a status row draws, built off the main thread by [StatusRowMapper] so a row never parses
 * or renders text while scrolling. [statusId] is the post shown, a boost's target; [rowId] is the entry
 * in the timeline, the boost itself.
 */
@Immutable
public data class StatusRowUi(
    val rowId: String,
    val statusId: String,
    val url: String?,
    val context: ContextLine?,
    val author: AuthorUi,
    val createdAt: Instant,
    val edited: Boolean,
    val visibility: Visibility,
    val spoiler: AnnotatedString?,
    val body: AnnotatedString,
    val plainText: String,
    val emojis: List<CustomEmoji>,
    val media: List<MediaAttachment>,
    val sensitive: Boolean,
    val poll: Poll?,
    val card: Card?,
    val quote: QuoteUi?,
    val quoteWithdrawn: Boolean,
    val place: StatusPlace?,
    val archived: Boolean,
    /** The names of the people tagged in its pictures. */
    val tagged: List<String> = emptyList(),
    val reactions: List<Reaction>,
    val counts: Counts,
    val state: State,
    val filterWarning: List<String>?,
    val isOwn: Boolean,
    val language: String?,
    /** What the server knows about the post's video beyond the file: its title, length, views. */
    val video: VideoDetails? = null,
    /** What the server tells of every video post: its poster, views and publishing date. */
    val videoCard: VideoCardInfo? = null,
    /** When and where, on a post for an event. */
    val event: StatusEvent? = null,
    /** The heading of a long-form post, drawn above [body], which then leaves out the server's copy of it. */
    val articleTitle: String? = null,
    /** What a quote of this post comes to: one, a request, nothing, or a link where quotes are unknown. */
    val quoteAccess: QuoteAccess = QuoteAccess.Link,
    /** The words a filter matched, painted once the reader shows the filtered post anyway. */
    val filterMatches: List<String> = emptyList(),
    /** What the server marks the post with: hidden by its conversation's author, made with AI. */
    val marks: Marks = Marks(),
    /** The body is nothing but one to three emoji, drawn at [LARGE_EMOJI_SCALE] times the text size. */
    val largeEmoji: Boolean = false,
) {
    @Immutable
    public data class AuthorUi(
        val id: String,
        val name: AnnotatedString,
        val plainName: String,
        val handle: String,
        val avatarUrl: String?,
        val bot: Boolean,
    )

    @Immutable
    public data class QuoteUi(
        val statusId: String,
        val author: AuthorUi,
        val createdAt: Instant,
        val spoiler: String?,
        val excerpt: AnnotatedString,
        val firstMedia: MediaAttachment?,
        /** Whether the quoted post is the reader's own, which they may detach from the quoting one. */
        val ofReader: Boolean = false,
    )

    /**
     * Whether a reply is [hidden] by the author of its conversation, who alone [mayHide] it or show it again,
     * and whether the post says it was made with AI, [aiGenerated].
     */
    public data class Marks(
        val hidden: Boolean = false,
        val mayHide: Boolean = false,
        val aiGenerated: Boolean = false,
        /** Where the reader's reply stands with a server that approves replies. */
        val approval: ReplyApproval? = null,
        /** What the author's server lets the reader do; taking back what was done is never refused. */
        val allowed: AllowedInteractions = AllowedInteractions(),
        /** The reader's own post waits for its video before it goes out. */
        val held: Boolean = false,
        /** How often the reader's own post was seen, where the server counts. */
        val views: Int? = null,
    ) {
        /** Whether any of these shows as a label under the post. */
        val labelled: Boolean get() = aiGenerated || approval != null || held || views != null
    }

    public data class Counts(val replies: Int, val boosts: Int, val favourites: Int, val dislikes: Int)

    public data class State(
        val boosted: Boolean,
        val favourited: Boolean,
        val bookmarked: Boolean,
        val pinned: Boolean,
        val muted: Boolean,
    )

    /** The one line above a post that says why it is here; never two. */
    @Immutable
    public sealed interface ContextLine {
        /** A boost: who boosted, when, and the reply line of the boosted post where it is a reply. */
        public data class BoostedBy(
            val name: String,
            val avatarUrl: String? = null,
            val at: Instant? = null,
            val reply: ContextLine? = null,
        ) : ContextLine

        public data object Pinned : ContextLine

        /** A reply to oneself: a thread continued. Mastodon omits the self-mention, so it is not "replying to". */
        public data object ContinuedThread : ContextLine

        public data class ReplyingTo(val handle: String) : ContextLine

        /** A reply to someone the post does not name. */
        public data object Replying : ContextLine
    }
}

/** Whether the author's server lets the reader reply. */
public val StatusRowUi.mayReply: Boolean get() = marks.allowed.reply

/** Whether the reader may boost, or take a boost back, which is never refused. */
public val StatusRowUi.mayBoost: Boolean get() = marks.allowed.boost || state.boosted

/** Whether the reader may favourite, or take a favourite back, which is never refused. */
public val StatusRowUi.mayFavourite: Boolean get() = marks.allowed.like || state.favourited

/**
 * Builds [StatusRowUi] from a status. Pure apart from the parse cache, so a timeline maps a page on a
 * background dispatcher and hands the list finished rows.
 *
 * @param viewerAccountId the reading account's id on its server, to tell its own posts.
 */
public class StatusRowMapper(private val cache: RichTextCache, private val colors: RichTextColors) {
    public fun map(
        status: Status,
        viewerAccountId: String?,
        filterWarning: List<String>? = null,
        showContext: Boolean = true,
        filterMatches: List<String> = emptyList(),
    ): StatusRowUi = status.displayed.let { shown ->
        StatusRowUi(
            rowId = status.id,
            statusId = shown.id,
            url = shown.url ?: shown.uri.takeIf { it.isNotEmpty() },
            context = if (showContext) contextOf(status) else null,
            author = author(shown.account),
            createdAt = shown.createdAt,
            edited = shown.isEdited,
            visibility = shown.visibility,
            spoiler = cache.spoiler(status).takeUnless { it.isEmpty }?.toAnnotatedString(colors),
            body = cache.articleBody(status).toAnnotatedString(colors),
            plainText = cache.articleBody(status).plainText,
            largeEmoji = cache.articleBody(status).isFewEmoji(),
            emojis = shown.emojis + shown.account.emojis,
            media = shown.mediaAttachments,
            sensitive = shown.sensitive,
            poll = shown.poll,
            // a card is the preview of a link; next to media it would repeat what the post already shows
            card = shown.card?.takeIf { it.url != null && shown.mediaAttachments.isEmpty() },
            quote = shown.quote?.quotedStatus?.let { quote(it, viewerAccountId) },
            quoteWithdrawn = shown.quote?.state in WITHDRAWN,
            place = shown.place,
            tagged = shown.taggedPeople.map { it.displayName?.takeIf(String::isNotBlank) ?: it.acct },
            archived = shown.archived == true,
            reactions = shown.reactions.orEmpty(),
            counts = countsOf(shown),
            state = StatusRowUi.State(shown.reblogged, shown.favourited, shown.bookmarked, shown.pinned, shown.muted),
            filterWarning = filterWarning,
            isOwn = viewerAccountId != null && shown.account.id == viewerAccountId,
            language = shown.language,
            video = shown.video,
            videoCard = shown.videoCard,
            event = shown.event,
            articleTitle = shown.article?.title,
            filterMatches = filterMatches,
            marks = marksOf(shown),
            quoteAccess = quoteAccess(shown, viewerAccountId != null && shown.account.id == viewerAccountId),
        )
    }

    private fun contextOf(status: Status): StatusRowUi.ContextLine? {
        val shown = status.displayed
        return when {
            status.booster != null -> StatusRowUi.ContextLine.BoostedBy(
                status.account.bestDisplayName,
                status.account.smallAvatar,
                status.createdAt,
                replyOf(shown),
            )

            shown.pinned -> StatusRowUi.ContextLine.Pinned

            else -> replyOf(shown)
        }
    }

    private fun replyOf(shown: Status): StatusRowUi.ContextLine? {
        val replyTo = shown.inReplyToAccountId ?: return null
        if (replyTo == shown.account.id) return StatusRowUi.ContextLine.ContinuedThread
        val mention = shown.mentions.firstOrNull { it.id == replyTo }
        return mention?.let { StatusRowUi.ContextLine.ReplyingTo("@${it.acct}") } ?: StatusRowUi.ContextLine.Replying
    }

    /** An account as a row draws it: its name with custom emoji, handle and avatar. */
    public fun author(account: Account): StatusRowUi.AuthorUi = StatusRowUi.AuthorUi(
        id = account.id,
        name = StatusHtmlParser.parseText(account.bestDisplayName, account.emojis).toAnnotatedString(colors),
        plainName = account.bestDisplayName,
        handle = account.qualifiedHandle,
        avatarUrl = account.smallAvatar,
        bot = account.bot,
    )

    private fun quote(status: Status, viewerAccountId: String?) = StatusRowUi.QuoteUi(
        statusId = status.id,
        author = author(status.account),
        createdAt = status.createdAt,
        spoiler = status.spoilerText.takeIf { status.hasContentWarning },
        excerpt = cache.richText(status).toAnnotatedString(colors),
        firstMedia = status.mediaAttachments.firstOrNull(),
        ofReader = viewerAccountId != null && status.account.id == viewerAccountId,
    )

    private companion object {
        val WITHDRAWN = setOf("revoked", "rejected")
    }
}

/** What quoting a post comes to for the reader. */
public enum class QuoteAccess {
    /** The quote is made at once. */
    Quote,

    /** The author approves each quote, so it goes as a request. */
    Request,

    /** The author allows no quote, or none from the reader. */
    Denied,

    /** The server says nothing of quotes: a link to the post stands in. */
    Link,
}

/**
 * What quoting [shown] comes to: the server's answer for the reader where it gives one, else the post's
 * policy; a direct post is never quoted, and the reader may always quote their own.
 */
internal fun quoteAccess(shown: Status, own: Boolean): QuoteAccess = when {
    shown.visibility == Visibility.Direct -> QuoteAccess.Denied
    own -> QuoteAccess.Quote
    shown.quoteApproval == "automatic" -> QuoteAccess.Quote
    shown.quoteApproval == "manual" -> QuoteAccess.Request
    shown.quoteApproval == "denied" || shown.quoteApprovalPolicy == "nobody" -> QuoteAccess.Denied
    shown.quoteApproval != null || shown.quoteApprovalPolicy != null -> QuoteAccess.Quote
    else -> QuoteAccess.Link
}

private fun marksOf(shown: Status) = StatusRowUi.Marks(
    hidden = shown.hiddenByAuthor == true,
    mayHide = shown.canHide == true,
    aiGenerated = shown.aiGenerated == true,
    approval = shown.replyApproval?.takeIf { it != ReplyApproval.Approved },
    allowed = shown.allowed ?: AllowedInteractions(),
    held = shown.deliveryHeld,
    views = shown.viewCount,
)

private fun countsOf(shown: Status) =
    StatusRowUi.Counts(shown.repliesCount, shown.reblogsCount, shown.favouritesCount, shown.dislikesCount)
