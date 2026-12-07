// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import java.time.DateTimeException
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import social.aloha.core.data.compose.OutboxEntry
import social.aloha.core.data.compose.SyncedDrafts
import social.aloha.core.model.OutboxState
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError
import social.aloha.core.network.ApiResult
import social.aloha.core.nextcloud.NextcloudFiles

/** Where synced drafts are kept: each draft file there by id, with its etag. */
internal interface DraftFolder {
    /** Every draft file there, by id, with its etag; an absent folder is an empty one, made on the way. */
    suspend fun list(): Map<UUID, String?>

    suspend fun read(id: UUID): String

    /** Writes [text] as draft [id]'s file; its new etag, when the server gives one. */
    suspend fun write(id: UUID, text: String): String?

    suspend fun remove(id: UUID)
}

/** The folder could not be reached as asked, for [error]. */
internal class DraftFolderFailure(val error: ApiError) : Exception(error.toString())

/** `Aloha Social/Drafts` in [account]'s Nextcloud Files. */
internal class NextcloudDraftFolder(private val files: NextcloudFiles, private val account: SignedInAccount) :
    DraftFolder {
    override suspend fun list(): Map<UUID, String?> = when (val listed = files.list(account, DraftFile.FOLDER)) {
        is ApiResult.Success -> listed.value.files.filter { !it.isFolder }.mapNotNull { file ->
            DraftFile.id(file.name)?.let { it to file.etag.ifEmpty { null } }
        }.toMap()

        is ApiResult.Failure -> if (listed.error == ApiError.NotFound) {
            files.makeFolders(account, DraftFile.FOLDER).value()
            emptyMap()
        } else {
            throw DraftFolderFailure(listed.error)
        }
    }

    override suspend fun read(id: UUID): String = files.read(account, DraftFile.path(id)).value()

    override suspend fun write(id: UUID, text: String): String? =
        files.write(account, DraftFile.path(id), text, JSON).value()

    override suspend fun remove(id: UUID) {
        files.delete(account, DraftFile.path(id)).value()
    }

    private fun <T> ApiResult<T>.value(): T = when (this) {
        is ApiResult.Success -> value
        is ApiResult.Failure -> throw DraftFolderFailure(error)
    }

    private companion object {
        const val JSON = "application/json"
    }
}

/**
 * One sync of one account's drafts: lists the folder, downloads what changed since the ledger, asks
 * [DraftMerge] what to do and does it. Only drafts take part; a post queued or going out is the device's
 * own business until it is a draft again, or gone.
 */
internal class DraftSynchronizer(private val folder: DraftFolder, private val drafts: SyncedDrafts) {
    /** The [ledger] to keep, advanced only for what was done, and how many [conflicts] and [failures]. */
    data class Outcome(val ledger: DraftLedger, val conflicts: Int, val failures: Int)

    /**
     * Brings [accountId]'s drafts and the folder into agreement, leaving the drafts [excluding] alone.
     * Throws [DraftFolderFailure] when the folder cannot be listed or a file read.
     */
    suspend fun sync(accountId: String, ledger: DraftLedger, excluding: Set<String>, now: Instant): Outcome {
        val (remote, unreadable) = remote(ledger)
        val here = drafts.all(accountId).mapNotNull { entry -> uuid(entry.id)?.let { it to entry } }.toMap()
        val skipped = unreadable + here.filterValues { it.state != OutboxState.Draft || it.id in excluding }.keys
        val local = here.map { (id, entry) -> SyncDraft(id, entry.updatedAt, DraftContent.of(entry.post, id)) }
        val run = Run(accountId, here, ledger)
        DraftMerge.plan(local, remote, ledger, now, skipped).forEach { run.step(it) }
        return Outcome(run.ledger.copy(lastSyncedAt = now), run.conflicts, run.failures)
    }

    /** The files there, those the ledger has not downloaded, and the ids of those that do not read. */
    private suspend fun remote(ledger: DraftLedger): Pair<Map<UUID, RemoteDraft>, Set<UUID>> {
        val unreadable = HashSet<UUID>()
        val remote = HashMap<UUID, RemoteDraft>()
        for ((id, etag) in folder.list()) {
            if (etag != null && ledger[id]?.etag == etag) {
                remote[id] = RemoteDraft(etag, null)
                continue
            }
            val file = readable(folder.read(id))
            if (file == null || file.format > DraftFile.FORMAT || file.id != id) {
                unreadable += id
            } else {
                remote[id] = RemoteDraft(etag, file.copy(draft = file.draft?.let { normalised(it, id) }))
            }
        }
        return remote to unreadable
    }

    /** The steps of one sync as they are done, and what they leave in the ledger. */
    private inner class Run(val accountId: String, val here: Map<UUID, OutboxEntry>, var ledger: DraftLedger) {
        var conflicts = 0
        var failures = 0

        /** Does [step]'s actions in order, up to the first that fails. */
        suspend fun step(step: DraftStep) {
            if (step.actions.any { it is DraftAction.SaveLocal && it.draft.id != step.id }) conflicts++
            for (action in step.actions) {
                val after = perform(action)
                if (after == null) {
                    failures++
                    return
                }
                ledger = after
            }
        }

        /** Does [action]; the ledger as it is after it, or null when it could not be done. */
        private suspend fun perform(action: DraftAction): DraftLedger? = try {
            when (action) {
                is DraftAction.SaveLocal -> save(action)

                is DraftAction.DeleteLocal -> delete(action)

                is DraftAction.Upload -> {
                    val etag = folder.write(action.file.id, action.file.encode())
                    ledger.with(action.file.id, LedgerEntry(action.file.stamp, action.file.isTombstone, etag))
                }

                is DraftAction.RemoveRemote -> {
                    folder.remove(action.id)
                    ledger.with(action.id, null)
                }

                is DraftAction.Remember -> ledger.with(action.id, action.entry)
            }
        } catch (_: DraftFolderFailure) {
            null
        }

        private suspend fun save(action: DraftAction.SaveLocal): DraftLedger? {
            val draft = action.draft
            val existing = here[draft.id]
            val post = DraftContent.post(draft.content, existing?.post)
            val rowId = existing?.id ?: draft.id.toString()
            val row = OutboxEntry(rowId, accountId, OutboxState.Draft, post, draft.updatedAt, null)
            val saved = drafts.replace(row, action.expected)
            return if (saved) ledger.with(draft.id, LedgerEntry(draft.updatedAt, false, action.etag)) else null
        }

        private suspend fun delete(action: DraftAction.DeleteLocal): DraftLedger? {
            val deleted = drafts.delete(here[action.id]?.id ?: action.id.toString(), action.expected)
            return if (deleted) ledger.with(action.id, LedgerEntry(action.tombstone.stamp, true, action.etag)) else null
        }
    }

    private companion object {
        /** A file that does not read is left as it is: a later build's, or a person's own edit. */
        fun readable(text: String): DraftFile? = try {
            DraftFile.decode(text)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: DateTimeException) {
            null
        }

        /** [content] as this app writes it, so that two versions saying the same compare equal. */
        fun normalised(content: JsonObject, id: UUID) = DraftContent.of(DraftContent.post(content, null), id)

        fun uuid(id: String): UUID? = runCatching { UUID.fromString(id) }.getOrNull()?.takeIf { it.toString() == id }
    }
}
