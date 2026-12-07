// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.compose

import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import social.aloha.core.database.OutboxDao
import social.aloha.core.database.OutboxEntity
import social.aloha.core.model.LogArea
import social.aloha.core.model.OutboxState
import timber.log.Timber

/** A post in the outbox, as the composer and the drafts list see it. */
public data class OutboxEntry(
    val id: String,
    val accountId: String,
    val state: OutboxState,
    val post: DraftPost,
    val updatedAt: Instant,
    /** What the server said when it refused the post. */
    val error: String?,
)

/**
 * The posts not yet on their server: drafts, and posts waiting to be sent. Kept in `outbox.db`, so
 * they outlive the app, a restart and an update, and stay on the device, out of every backup; what is
 * lost with the cache is never a post. The files they attach are the app's copies in [UPLOADS].
 */
@Singleton
public class Outbox @Inject constructor(private val dao: OutboxDao, private val clock: Clock) {
    private val changed = MutableSharedFlow<String>(extraBufferCapacity = CHANGES, onBufferOverflow = DROP_OLDEST)

    public fun observe(accountId: String): Flow<List<OutboxEntry>> =
        dao.observe(accountId).map { rows -> rows.mapNotNull(::outboxEntry) }

    public suspend fun get(id: String): OutboxEntry? = dao.get(id)?.let(::outboxEntry)

    /** The account whose drafts changed, each time one is saved, deleted or sent. */
    public val changes: SharedFlow<String> get() = changed

    /** Keeps [post] as draft [id] of [accountId]; one being sent is left alone. */
    public suspend fun saveDraft(id: String, accountId: String, post: DraftPost) {
        val now = clock.millis()
        val existing = dao.get(id)
        if (existing?.state == OutboxState.Sending.name) return
        dao.upsert(
            OutboxEntity(
                id,
                accountId,
                OutboxState.Draft.name,
                outboxJson.encodeToString(DraftPost.serializer(), post),
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            ),
        )
        changed.tryEmit(accountId)
    }

    /** Queues [post] as [id] of [accountId], to go out after what the account queued before it. */
    public suspend fun queue(id: String, accountId: String, post: DraftPost) {
        val now = clock.millis()
        val existing = dao.get(id)
        if (existing?.state == OutboxState.Sending.name) return
        val content = outboxJson.encodeToString(DraftPost.serializer(), post)
        // queued now, it goes behind what is already waiting, however long ago it was first drafted
        dao.upsert(OutboxEntity(id, accountId, OutboxState.Queued.name, content, createdAt = now, updatedAt = now))
    }

    /**
     * The next post [accountId] queued, marked as going out so no edit can race it; one left going out
     * by a sender that stopped half way is queued again first, its progress kept.
     */
    public suspend fun claim(accountId: String): OutboxEntry? {
        val now = clock.millis()
        dao.moveAll(accountId, OutboxState.Sending.name, OutboxState.Queued.name, now)
        return dao.claim(accountId, now)?.let(::outboxEntry)
    }

    /** Keeps how far sending [id] got, so sending again starts from there. */
    public suspend fun progress(id: String, post: DraftPost) {
        dao.setContent(id, outboxJson.encodeToString(DraftPost.serializer(), post), clock.millis())
    }

    /** Puts [id] back in the queue, or in [state] with what the server said. */
    public suspend fun settle(id: String, state: OutboxState = OutboxState.Queued, error: String? = null) {
        dao.setState(id, state.name, error, clock.millis())
    }

    /**
     * Stops [accountId]'s queue until it signs in again, everything waiting [paused]; or lets its
     * paused posts go out again.
     */
    public suspend fun setPaused(accountId: String, paused: Boolean) {
        val (from, to) = if (paused) {
            OutboxState.Queued to OutboxState.Paused
        } else {
            OutboxState.Paused to
                OutboxState.Queued
        }
        dao.moveAll(accountId, from.name, to.name, clock.millis())
    }

    /** Takes [id] back for editing; false while it is going out, when nothing may change it. */
    public suspend fun reopen(id: String): Boolean = dao.get(id) == null || dao.reopen(id, clock.millis()) > 0

    /**
     * Forgets [id], and with [files] the app's copies of what it attached; false while it is going
     * out, when nothing may change it.
     */
    public suspend fun delete(id: String, files: Boolean): Boolean {
        val entry = dao.get(id)?.let(::outboxEntry)
        val deleted = dao.deleteUnlessSending(id) > 0
        if (deleted && files) entry?.post?.files?.forEach { it.delete() }
        if (deleted && entry != null) changed.tryEmit(entry.accountId)
        return deleted
    }

    /**
     * The post [id] is out: it goes, with the files it attached. A [rest] that never went, the segments
     * after one a review rule holds, stays as draft [id] with the files it attaches. The files go only
     * once the row is written.
     */
    public suspend fun sent(id: String, rest: DraftPost? = null) {
        val kept = rest?.files.orEmpty().toSet()
        val row = dao.get(id)
        val files = row?.let(::outboxEntry)?.post?.files.orEmpty().filter { it !in kept }
        if (rest == null || row == null) {
            dao.delete(id)
        } else {
            val content = outboxJson.encodeToString(DraftPost.serializer(), rest)
            dao.upsert(
                row.copy(state = OutboxState.Draft.name, content = content, error = null, updatedAt = clock.millis()),
            )
        }
        files.forEach { it.delete() }
        row?.let { changed.tryEmit(it.accountId) }
    }

    /** Forgets everything [accountId] had not sent, with the files it attached: it signed out. */
    public suspend fun forget(accountId: String) {
        dao.forAccount(accountId).mapNotNull(::outboxEntry).forEach { entry ->
            entry.post.files.forEach { it.delete() }
        }
        dao.deleteAccount(accountId)
    }

    /**
     * Deletes the files in [uploads] that no post in the outbox attaches and that have not changed
     * for [idle]: what a composer copied and then let go of without a draft, a refused file, an
     * interrupted conversion. A composer open now keeps its files, which are newer than that.
     */
    public suspend fun sweep(uploads: File, idle: Duration = SWEEP_IDLE) {
        val kept = dao.contents().mapNotNull { content ->
            runCatching { outboxJson.decodeFromString(DraftPost.serializer(), content) }
                .onFailure(::unreadable).getOrNull()
        }.flatMapTo(HashSet()) { post -> post.files.map { it.absolutePath } }
        val cutoff = clock.millis() - idle.toMillis()
        uploads.listFiles().orEmpty()
            .filter { it.isFile && it.absolutePath !in kept && it.lastModified() < cutoff }
            .forEach { it.delete() }
    }

    public companion object {
        /** The directory in the app's files that holds the copies of what posts attach. */
        public const val UPLOADS: String = "uploads"

        private val SWEEP_IDLE: Duration = Duration.ofDays(1)
        private const val CHANGES = 16
    }
}

/** How the outbox writes a post. */
internal val outboxJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** [row] as the post it holds; null for one this build cannot read. */
internal fun outboxEntry(row: OutboxEntity): OutboxEntry? = runCatching {
    OutboxEntry(
        row.id,
        row.accountId,
        OutboxState.valueOf(row.state),
        outboxJson.decodeFromString(DraftPost.serializer(), row.content),
        Instant.ofEpochMilli(row.updatedAt),
        row.error,
    )
}.onFailure(::unreadable).getOrNull()

private fun unreadable(e: Throwable) {
    Timber.tag(LogArea.Compose.name).w("Outbox post unreadable: %s", e.javaClass.simpleName)
}
