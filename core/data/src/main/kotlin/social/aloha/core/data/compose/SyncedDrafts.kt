// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.compose

import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import social.aloha.core.database.OutboxDao
import social.aloha.core.database.OutboxEntity
import social.aloha.core.database.SyncedDraftDao
import social.aloha.core.model.OutboxState

/**
 * The outbox as draft sync sees it: the drafts of an account, written and deleted as another device
 * left them, each only while the draft here is still as sync found it; and the drafts open in a composer,
 * which sync leaves alone, since the composer writes what it shows on closing.
 */
@Singleton
public class SyncedDrafts @Inject constructor(private val dao: OutboxDao, private val synced: SyncedDraftDao) {
    private val holds = ConcurrentHashMap.newKeySet<String>()

    /** Everything [accountId] has not sent, in whatever state. */
    public suspend fun all(accountId: String): List<OutboxEntry> = dao.forAccount(accountId).mapNotNull(::outboxEntry)

    /** The drafts open in a composer now, by id. */
    public val held: Set<String> get() = holds.toSet()

    /** Draft [id] is open in a composer; sync leaves it alone until it is [release]d. */
    public fun hold(id: String) {
        holds += id
    }

    public fun release(id: String) {
        holds -= id
    }

    /**
     * Writes [draft] as another device last changed it, at its time, if the draft here is still a draft
     * last changed at [expected], or absent for a null one; whether it was.
     */
    public suspend fun replace(draft: OutboxEntry, expected: Instant?): Boolean {
        val content = outboxJson.encodeToString(DraftPost.serializer(), draft.post)
        val time = draft.updatedAt.toEpochMilli()
        val row = OutboxEntity(draft.id, draft.accountId, OutboxState.Draft.name, content, time, time)
        return synced.replaceIfUnchanged(draft.id, row, expected?.toEpochMilli())
    }

    /** Deletes draft [id] and its files, deleted on another device, if it was last changed at [expected]. */
    public suspend fun delete(id: String, expected: Instant): Boolean {
        val post = dao.get(id)?.let(::outboxEntry)?.post
        val deleted = synced.replaceIfUnchanged(id, null, expected.toEpochMilli())
        if (deleted) post?.files?.forEach { it.delete() }
        return deleted
    }
}
