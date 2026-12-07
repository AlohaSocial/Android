// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.composer

import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import social.aloha.core.data.compose.DraftMedia
import social.aloha.core.data.compose.DraftPoll
import social.aloha.core.data.compose.DraftPost
import social.aloha.core.data.compose.DraftSegment
import social.aloha.core.data.compose.Outbox
import social.aloha.core.data.compose.OutboxEntry
import social.aloha.core.data.compose.SyncedDrafts
import social.aloha.core.model.OutboxState
import social.aloha.core.model.ReplyPolicy
import social.aloha.core.sync.PostQueue
import social.aloha.core.sync.UploadState

/**
 * The post being written as a draft in the [Outbox]: kept a moment after each change, and when the
 * composer closes with something written, so leaving never loses it; forgotten once posted or
 * discarded. Writing on leaving runs in [scope], which outlives the composer. While the composer is open,
 * draft sync leaves the draft alone.
 */
internal class DraftKeeper(
    private val outbox: Outbox,
    private val synced: SyncedDrafts,
    private val postQueue: PostQueue,
    private val scope: CoroutineScope,
    /** The draft's id, given with the composer's key so that a restored composer finds it again. */
    draftId: String?,
    /** An edit is never a draft: it changes a post that is out, or nothing. */
    private val editing: Boolean = false,
) {
    val id: String = draftId ?: UUID.randomUUID().toString()
    private var finished = false

    /** Whether the outbox holds the draft, so that forgetting it has something to delete. */
    private var saved = false

    /** Queued, the post goes out later from its files, which stay for it; the outbox uploads them. */
    var queued = false
        private set

    /** What a review hold kept from going is the draft now, and its files stay for it. */
    private var kept = false

    init {
        synced.hold(id)
    }

    /**
     * Takes the draft back from the outbox for editing, as it was before, with why it was refused;
     * nothing when there is none, or it is another account's.
     */
    suspend fun open(accountId: String): Opened {
        val entry = outbox.get(id)?.takeIf { it.accountId == accountId } ?: return Opened.Writing(null)
        if (!outbox.reopen(id)) return Opened.Sending
        saved = true
        return Opened.Writing(entry.post, entry)
    }

    /** Hands [post], keyed and its games played, to the outbox, to go out with a network; not an edit. */
    suspend fun queue(accountId: String, post: DraftPost): Boolean {
        if (editing) return false
        finished = true
        queued = true
        postQueue.queue(id, accountId, post)
        return true
    }

    /** Keeps [post] as the draft of [accountId]; nothing written forgets it. */
    suspend fun save(accountId: String?, post: DraftPost?) {
        if (finished || editing || accountId == null) return
        if (post != null) {
            outbox.saveDraft(id, accountId, post)
            saved = true
        } else if (saved) {
            outbox.delete(id, files = false)
            saved = false
        }
    }

    /** The composer closes: [post] is kept, when there is one; whether its files must stay for it. */
    fun leave(accountId: String?, post: DraftPost?): Boolean {
        val handedOn = queued || kept
        val keeps = !handedOn && !finished && !editing
        if (!keeps || accountId == null || post == null) {
            synced.release(id)
            return handedOn
        }
        finished = true
        scope.launch {
            outbox.saveDraft(id, accountId, post)
            synced.release(id)
        }
        return true
    }

    /** The writer let the post go; its files go with the composer. */
    fun discard() = forget()

    /**
     * The post is out; the draft is no more, or holds [rest] of [accountId], the segments after one a
     * review rule holds, which never went.
     */
    fun posted(accountId: String? = null, rest: DraftPost? = null) {
        if (accountId == null || rest == null) return forget()
        finished = true
        kept = true
        scope.launch { outbox.saveDraft(id, accountId, rest) }
    }

    private fun forget() {
        finished = true
        if (saved) scope.launch { outbox.delete(id, files = false) }
    }
}

/**
 * The post as a draft, from this state and what was typed: [texts] of each segment, the [spoiler]
 * (sent only while shown), answering [replyToId], with [media] of each segment.
 */
internal fun ComposerUiState.draft(
    texts: List<String>,
    spoiler: String,
    replyToId: String?,
    media: List<List<Attachment>> = attachments,
) = DraftPost(
    segments = texts.mapIndexed { index, text ->
        DraftSegment(text, media.getOrElse(index) { emptyList() }.map(Attachment::toDraft))
    },
    replyToId = replyToId,
    spoiler = spoiler.trim().takeIf { spoilerShown && it.isNotEmpty() },
    visibility = visibility,
    language = language,
    quotePolicy = quotePolicy.wire,
    replyPolicy = replyPolicy.takeIf { replyPolicies && it != ReplyPolicy.Everyone }?.wire,
    quotedId = quote?.statusId,
    mediaSensitive = mediaSensitive,
    poll = poll?.let { DraftPoll(it.choices, it.seconds, it.multiple, it.hideTotals) },
    scheduledAt = scheduledAt,
    replaces = replaces,
    mediaAsPosted = mediaAsPosted,
    event = event,
    place = place,
    elsewhere = elsewhere,
)

/**
 * This state with the choices [draft] was left with, where they are still allowed, and why the server
 * refused it when its outbox [entry] did.
 */
internal fun ComposerUiState.restored(draft: DraftPost, entry: OutboxEntry?, editing: Boolean): ComposerUiState = copy(
    visibility = draft.visibility.takeIf { it in visibilities } ?: visibility,
    language = draft.language,
    spoilerShown = draft.spoiler != null,
    quotePolicy = QuotePolicy.entries.firstOrNull { it.wire == draft.quotePolicy } ?: QuotePolicy.Anyone,
    posted = draft.postedIds.size,
    failure = PostFailure.Refused(entry?.error).takeIf { entry?.state == OutboxState.Failed },
    editing = editing,
    replaces = draft.replaces,
    mediaAsPosted = draft.mediaAsPosted,
    place = draft.place,
    replyPolicy = ReplyPolicy.parse(draft.replyPolicy) ?: ReplyPolicy.Everyone,
    elsewhere = draft.elsewhere,
).withEvent(draft.event)

/**
 * Puts back the attachments [draft] kept, each in its post: uploaded already, or uploading again;
 * [attached] to the post being edited.
 */
internal fun Attachments.restore(draft: DraftPost, attached: Boolean) {
    sensitive.value = draft.mediaSensitive
    resize(draft.segments.size)
    draft.segments.forEachIndexed { index, segment ->
        segment.media.forEach { put(index, it.toAttachment().copy(attached = attached)) }
    }
}

internal fun DraftPoll.toUi() =
    PollUi(options.plus(List((2 - options.size).coerceAtLeast(0)) { "" }), seconds, multiple, hideTotals)

private fun Attachment.toDraft() = DraftMedia(
    fileName = fileName,
    mimeType = mimeType,
    path = file?.absolutePath,
    mediaId = mediaId,
    previewUrl = previewUrl,
    description = description,
    focusX = focus?.x,
    focusY = focus?.y,
)

/** The attachment a draft kept, uploaded already or waiting to be. */
internal fun DraftMedia.toAttachment(): Attachment {
    val focus = focus?.let { (x, y) -> Focus(x, y) }
    return Attachment(
        UUID.randomUUID().toString(),
        path?.let(::File),
        fileName,
        mimeType,
        upload = mediaId?.let { UploadState.Done(it, previewUrl) } ?: UploadState.Queued,
        description = description,
        // what the server has is not kept, so the description and focus are sent again before posting
        focus = focus,
    )
}
