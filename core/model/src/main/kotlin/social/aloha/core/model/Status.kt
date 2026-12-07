// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * A post.
 *
 * @property content restricted HTML, parsed off the main thread and cached by content hash.
 * @property createdAt [Instant.EPOCH] when the server did not say.
 * @property visibility [Visibility.Unknown] when the server sent nothing or a value this app does not
 *   know, which is treated as the most restrictive, never as public.
 * @property poll present-or-null on Aloha Social; other servers omit it.
 * @property reactions emoji reactions where the server supports them. Aloha Social before 0.26.221
 *   sends an empty list here and serves the real reactions only from `/statuses/{id}/reactions`.
 * @property quoteApprovalPolicy who may quote this post (`public`, `followers`, `nobody`), where the
 *   server says.
 * @property quoteApproval what quoting this post comes to for the reader (`automatic`, `manual`, `denied`,
 *   `unknown`), where the server answers for them, as Mastodon's `quote_approval.current_user`.
 * @property quotesCount how many posts quote this one; null when the server does not say.
 * @property hiddenByAuthor whether the author of the conversation's first post hid this reply, on Aloha Social
 *   in a conversation; null anywhere else.
 * @property canHide whether the reader may hide this reply, being that author; null outside a conversation.
 * @property aiGenerated whether the post says it was made with AI, by a hashtag or its pictures' metadata, on
 *   Aloha Social; null elsewhere.
 * @property replyApproval where a reply of the reader's stands with a server that approves replies; null for
 *   an ordinary post.
 * @property allowed what the author's server lets the reader do with a post from elsewhere; null where it
 *   says nothing.
 * @property replyPolicy who may reply, Aloha Social's `reply_policy` (see [ReplyPolicy]), on the reader's own
 *   posts there; null elsewhere.
 * @property archived off the profile, not deleted; null when the server does not say.
 * @property video the PeerTube-shaped facts Aloha Social carries on a video post.
 * @property videoCard the facts Aloha Social carries on every video post, `video_card`.
 * @property event when and where, on a post for an event; Aloha Social sends it on those alone.
 * @property article the heading of a long-form post (an ActivityStreams `Article` or `Page`), where Aloha Social
 *   sends one; it also stands at the top of [content] for clients that do not read this field.
 * @property watchProgress where the reader got to in the video, as the server sent it with this read;
 *   never cached, since it is stale as soon as the reader plays on.
 */
@Serializable
public data class Status(
    val id: String,
    val account: Account,
    val uri: String = "",
    val url: String? = null,
    @Serializable(with = InstantSerializer::class) val createdAt: Instant = Instant.EPOCH,
    @Serializable(with = InstantSerializer::class) val editedAt: Instant? = null,
    val content: String = "",
    val spoilerText: String = "",
    val visibility: Visibility = Visibility.Public,
    val sensitive: Boolean = false,
    val language: String? = null,
    val repliesCount: Int = 0,
    val reblogsCount: Int = 0,
    val favouritesCount: Int = 0,
    val favourited: Boolean = false,
    val reblogged: Boolean = false,
    val bookmarked: Boolean = false,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val inReplyToId: String? = null,
    val inReplyToAccountId: String? = null,
    val reblog: Status? = null,
    val mediaAttachments: List<MediaAttachment> = emptyList(),
    val mentions: List<Mention> = emptyList(),
    val tags: List<StatusTag> = emptyList(),
    val emojis: List<CustomEmoji> = emptyList(),
    val poll: Poll? = null,
    val card: Card? = null,
    val application: ApplicationSummary? = null,
    val text: String? = null,
    val filtered: List<FilterResult>? = null,
    val reactions: List<Reaction>? = null,
    val quoteId: String? = null,
    val quote: QuotedStatus? = null,
    val quoteApprovalPolicy: String? = null,
    val quoteApproval: String? = null,
    val dislikesCount: Int = 0,
    val disliked: Boolean = false,
    val quotesCount: Int? = null,
    val replyPolicy: String? = null,
    val hiddenByAuthor: Boolean? = null,
    val canHide: Boolean? = null,
    val aiGenerated: Boolean? = null,
    val replyApproval: ReplyApproval? = null,
    val allowed: AllowedInteractions? = null,
    val archived: Boolean? = null,
    /** How often the post was seen; only on the author's own copy, where the server counts. */
    val viewCount: Int? = null,
    /** Its deliveries wait for its video to be converted; only on the author's own copy. */
    val deliveryHeld: Boolean = false,
    val place: StatusPlace? = null,
    /** The people its author named in its pictures, Pixelfed's `tagged_people`. */
    val taggedPeople: List<TaggedPerson> = emptyList(),
    val video: VideoDetails? = null,
    val videoCard: VideoCardInfo? = null,
    val event: StatusEvent? = null,
    val article: StatusArticle? = null,
    @Transient val watchProgress: WatchProgress? = null,
    /** Whether the post was made on the reader's server; null where the server did not say. */
    val local: Boolean? = null,
) {
    /** The status whose content is drawn: for a boost that is the boosted post. */
    val displayed: Status get() = reblog ?: this

    val isBoost: Boolean get() = reblog != null

    /** The account that boosted, when this row is a boost. */
    val booster: Account? get() = if (isBoost) account else null

    val hasContentWarning: Boolean get() = spoilerText.isNotBlank()

    val isEdited: Boolean get() = editedAt != null

    /** The quoted post, when the server embedded it. */
    val quotedStatus: Status? get() = quote?.quotedStatus

    val hasMedia: Boolean get() = mediaAttachments.isNotEmpty()

    /** True when at least one attachment has no alt text; the composer warns before posting. */
    val hasUndescribedMedia: Boolean get() = mediaAttachments.any { !it.hasAltText }

    /** Whether the viewer wrote the drawn post. */
    public fun isOwn(viewerAccountId: String): Boolean = displayed.account.id == viewerAccountId

    /** A reply is never less restrictive than what it answers. */
    public fun replyVisibility(default: Visibility): Visibility =
        Visibility.mostRestrictive(default, displayed.visibility)

    /** Everyone a reply addresses, the author first, without the replier, without duplicates. */
    public fun replyMentions(excludingViewerAcct: String?): List<String> {
        val target = displayed
        return (listOf(target.account.acct) + target.mentions.map { it.acct })
            .filter { it.isNotEmpty() && it != excludingViewerAcct }
            .distinct()
    }
}

@Serializable
public data class Mention(val id: String, val username: String, val acct: String, val url: String? = null)

@Serializable
public data class StatusTag(val name: String, val url: String? = null)

@Serializable
public data class Reaction(
    val name: String,
    val count: Int,
    val me: Boolean = false,
    val url: String? = null,
    val staticUrl: String? = null,
)

@Serializable
public data class FilterResult(
    val filter: Filter,
    val keywordMatches: List<String>? = null,
    val statusMatches: List<String>? = null,
)

@Serializable
public data class ApplicationSummary(val name: String, val website: String? = null)

/**
 * A quoted post as the server embeds it.
 *
 * @property state `accepted`, `pending`, `revoked`, …, or null where the server sends the status bare.
 */
@Serializable
public data class QuotedStatus(val state: String? = null, val quotedStatus: Status? = null)

/**
 * An event a post is about, such as one from Mobilizon or Gancio.
 *
 * @property startsAt null where the server could read no start, which leaves nothing to put in a calendar.
 * @property endsAt null where none was given, or none after the start.
 * @property location the venue's name or address; empty where none was given.
 * @property status what the organiser says of it, where they said something the server knows; a cancelled
 *   event stays a post, shown as cancelled.
 * @property participationUrl the organiser's own page to take part on, where they take sign-ups there: a
 *   link only, nothing is sent to the event's server.
 */
@Serializable
public data class StatusEvent(
    val name: String = "",
    @Serializable(with = InstantSerializer::class) val startsAt: Instant? = null,
    @Serializable(with = InstantSerializer::class) val endsAt: Instant? = null,
    val location: String = "",
    val status: Status? = null,
    val participationUrl: String? = null,
) {
    @Serializable
    public enum class Status { Confirmed, Tentative, Cancelled }
}

/**
 * The heading of a long-form post.
 *
 * @property title plain text, at most 500 characters, never blank.
 * @property type `Article` or `Page`, the ActivityStreams type the post arrived as.
 */
@Serializable
public data class StatusArticle(val title: String, val type: String = "Article")

/** A place a post was tagged with. */
@Serializable
public data class StatusPlace(
    val id: String,
    val name: String = "",
    val country: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    /** "Name, Country", or just the name. */
    val label: String get() = if (country.isNullOrEmpty()) name else "$name, $country"
}
