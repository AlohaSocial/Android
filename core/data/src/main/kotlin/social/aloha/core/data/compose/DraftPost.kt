// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.compose

import java.io.File
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.Serializable
import social.aloha.core.model.AttachmentKind
import social.aloha.core.model.InstantSerializer
import social.aloha.core.model.MediaAttachment
import social.aloha.core.model.Status
import social.aloha.core.model.StatusEvent
import social.aloha.core.model.StatusPlace
import social.aloha.core.model.Visibility
import social.aloha.core.network.endpoints.MediaAttribute
import social.aloha.core.network.endpoints.StatusPost

/**
 * A post, or a thread of them, as the writer left it: kept as a draft, or waiting to be sent. Once
 * it is being sent each segment carries the text that goes out (its games played) and its own
 * idempotency key, so sending again after a failure makes no second post; [postedIds] are the
 * segments already out, which sending again starts after.
 */
@Serializable
public data class DraftPost(
    val segments: List<DraftSegment> = listOf(DraftSegment()),
    val replyToId: String? = null,
    /** The content warning, when shown; it goes with every segment. */
    val spoiler: String? = null,
    val visibility: Visibility = Visibility.Public,
    val language: String? = null,
    /** Who may quote the opening post, as the server names it; null for anyone. */
    val quotePolicy: String? = null,
    /** Who may reply to the opening post, as the server names it; null for anyone. */
    val replyPolicy: String? = null,
    /** The post the opening post quotes. */
    val quotedId: String? = null,
    val mediaSensitive: Boolean = false,
    val poll: DraftPoll? = null,
    @Serializable(with = InstantSerializer::class) val scheduledAt: Instant? = null,
    val postedIds: List<String> = emptyList(),
    /** The writer's own post this one writes again, deleted only once this one is out. */
    val replaces: String? = null,
    /**
     * The media the post carried as it was, by id and in order, which an edit that keeps them leaves alone,
     * as it does those [damagedByEdit].
     */
    val mediaAsPosted: List<String>? = null,
    /** What makes the opening post an event; it goes with a new post, an edit keeps the one it has. */
    val event: StatusEvent? = null,
    /** The place the opening post is tagged with; one without an id is made by the server from its name. */
    val place: StatusPlace? = null,
    /**
     * What another device's copy of the draft holds that this app does not show, as the JSON object it
     * came in, written back with the draft so that editing it here loses none of it.
     */
    val elsewhere: String? = null,
) {
    /**
     * Segment [index] as the server takes it, answering [inReplyToId]; the poll, event and time go with
     * the first. An edit carries the media's descriptions with it, as attached media cannot be changed alone,
     * unless the media were [damagedByEdit]: then it sends nothing of them.
     */
    public fun statusPost(index: Int, inReplyToId: String?, editing: Boolean = false): StatusPost {
        val segment = segments[index]
        val damaged = editing && mediaAsPosted.damagedByEdit()
        val mediaIds = segment.media.mapNotNull(DraftMedia::mediaId)
        val poll = poll.takeIf { index == 0 }
        val place = place.takeIf { index == 0 }
        return StatusPost(
            text = segment.sent ?: segment.text,
            visibility = visibility,
            spoilerText = spoiler,
            // a content warning hides the text, so the post is sensitive; media may be on their own
            sensitive = spoiler != null || (mediaSensitive && mediaIds.isNotEmpty()),
            language = language,
            inReplyToId = inReplyToId,
            mediaIds = mediaIds,
            pollOptions = poll?.options.orEmpty(),
            pollExpiresInSeconds = poll?.seconds,
            pollMultiple = poll?.multiple == true,
            pollHideTotals = poll?.hideTotals == true,
            scheduledAt = scheduledAt.takeIf { index == 0 },
            idempotencyKey = requireNotNull(segment.key) { "a segment is keyed before it is sent" },
            quotePolicy = quotePolicy.takeIf { index == 0 },
            replyPolicy = replyPolicy.takeIf { index == 0 },
            quotedId = quotedId.takeIf { index == 0 },
            mediaAttributes = if (editing && !damaged) segment.media.mapNotNull(DraftMedia::attribute) else emptyList(),
            keepsMedia = damaged || (editing && mediaIds == mediaAsPosted),
            event = event.takeIf { index == 0 },
            placeId = place?.id?.ifEmpty { null },
            placeName = place?.name?.takeIf { place.id.isEmpty() },
        )
    }

    /** The app's own copies of the files attached, which go when the post does. */
    public val files: List<File> get() = segments.flatMap { it.media }.mapNotNull { it.path?.let(::File) }
}

/** One post of the thread. */
@Serializable
public data class DraftSegment(
    val text: String = "",
    val media: List<DraftMedia> = emptyList(),
    /** The text that goes out, its games played; set once sending begins. */
    val sent: String? = null,
    val key: String? = null,
)

/**
 * A picture, video or file: the app's copy at [path], uploaded as [mediaId] when it has been; one
 * the server made itself, a GIF or a Nextcloud file, has only the id and the server's preview.
 */
@Serializable
public data class DraftMedia(
    val fileName: String,
    val mimeType: String,
    val path: String? = null,
    val mediaId: String? = null,
    val previewUrl: String? = null,
    val description: String = "",
    val focusX: Float? = null,
    val focusY: Float? = null,
) {
    /** The focal point, `x,y` in −1…1, when one was set. */
    val focus: Pair<Float, Float>?
        get() {
            val x = focusX
            val y = focusY
            return if (x != null && y != null) x to y else null
        }
}

@Serializable
public data class DraftPoll(
    val options: List<String>,
    val seconds: Long,
    val multiple: Boolean = false,
    val hideTotals: Boolean = false,
)

private fun DraftMedia.attribute(): MediaAttribute? = mediaId?.let { id ->
    MediaAttribute(id, description, focus?.let { (x, y) -> x.toDouble() to y.toDouble() })
}

/**
 * [status] as a post to write again: its [text] and [spoiler] as its author wrote them (the source,
 * not the rendered content), its media by the ids the server keeps, and its poll lasting as long as
 * it did, within what the server allows by then.
 */
public fun draftOf(status: Status, text: String, spoiler: String): DraftPost = DraftPost(
    segments = listOf(
        DraftSegment(
            text,
            status.mediaAttachments.map { media ->
                DraftMedia(
                    fileName = media.url?.substringAfterLast('/')?.substringBefore('?') ?: media.id,
                    mimeType = mimeTypeOf(media),
                    mediaId = media.id,
                    previewUrl = media.previewUrl ?: media.url,
                    description = media.description.orEmpty(),
                )
            },
        ),
    ),
    replyToId = status.inReplyToId,
    mediaAsPosted = status.mediaAttachments.map { it.id },
    spoiler = spoiler.takeIf { it.isNotBlank() },
    visibility = status.visibility,
    language = status.language,
    mediaSensitive = status.sensitive && status.mediaAttachments.isNotEmpty() && spoiler.isBlank(),
    poll = status.poll?.let { poll ->
        val lasted = poll.expiresAt?.let { Duration.between(status.createdAt, it).seconds }
        DraftPoll(poll.options.map { it.title }, lasted ?: DAY_SECONDS, poll.multiple)
    },
)

/**
 * Whether media a post carries, by id, lost their ids to an edit: Aloha Social 0.26.279 to 0.26.298
 * stored an edited post's media with an empty id, which 0.26.299 no longer does but leaves as it is. An
 * edit naming such media is refused, so the post's media stay as they are.
 */
public fun List<String>?.damagedByEdit(): Boolean = orEmpty().any(String::isBlank)

/** What kind of file the server made [media] from, as far as its type tells. */
public fun mimeTypeOf(media: MediaAttachment): String = when (media.type) {
    AttachmentKind.Image -> "image/jpeg"
    AttachmentKind.Gifv, AttachmentKind.Video -> "video/mp4"
    AttachmentKind.Audio -> "audio/mpeg"
    else -> "application/octet-stream"
}

private const val DAY_SECONDS = 86_400L
