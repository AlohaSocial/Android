// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import social.aloha.core.model.InstantSerializer

/** A draft as sync compares it: its [id], when it was last changed, and its [content] as the file holds it. */
internal data class SyncDraft(val id: UUID, val updatedAt: Instant, val content: JsonObject)

/**
 * What this device last agreed with the Nextcloud about one draft: the time both had, or a tombstone's
 * deletion, and the file's etag as last seen, so an unchanged file is not downloaded again.
 */
@Serializable
internal data class LedgerEntry(
    @Serializable(with = InstantSerializer::class) val stamp: Instant,
    val deleted: Boolean,
    val etag: String? = null,
)

/**
 * What this device last agreed with the Nextcloud about, draft by draft, by id. The merge is three-way: a
 * draft changed here when it differs from its entry, and there when its file does.
 */
@Serializable
internal data class DraftLedger(
    val entries: Map<String, LedgerEntry> = emptyMap(),
    @Serializable(with = InstantSerializer::class) val lastSyncedAt: Instant? = null,
) {
    operator fun get(id: UUID): LedgerEntry? = entries[id.toString()]

    fun with(id: UUID, entry: LedgerEntry?): DraftLedger =
        copy(entries = if (entry == null) entries - id.toString() else entries + (id.toString() to entry))
}

/** One file in the folder: its etag, and the file, null when it was not downloaded since the ledger has it. */
internal data class RemoteDraft(val etag: String?, val file: DraftFile?)

internal sealed interface DraftAction {
    /** Write [draft] here, if the draft here is still as it was at [expected], or absent for a null one. */
    data class SaveLocal(val draft: SyncDraft, val expected: Instant?, val etag: String?) : DraftAction

    /** Delete the draft here, if it is still as it was at [expected], because of [tombstone]. */
    data class DeleteLocal(val id: UUID, val expected: Instant, val tombstone: DraftFile, val etag: String?) :
        DraftAction

    data class Upload(val file: DraftFile) : DraftAction

    /** Remove the file there: a tombstone past its time. */
    data class RemoveRemote(val id: UUID) : DraftAction

    /** Only the ledger changes: a new etag for an unchanged draft, or an entry that names nothing. */
    data class Remember(val id: UUID, val entry: LedgerEntry?) : DraftAction
}

/** Everything done about one draft, in order, stopping at the first action that fails. */
internal data class DraftStep(val id: UUID, val actions: List<DraftAction>)

/**
 * What one draft sync does, decided from the drafts here, the files there and the ledger. Text is never
 * lost silently: two devices that changed a draft differently both keep their words, the newer version
 * keeping the draft and the older becoming a copy beside it, and an edit made after another device deleted
 * the draft brings it back. Otherwise the newest wins; deletions travel as tombstones, applied only to a
 * draft unchanged here since the last sync.
 */
internal object DraftMerge {
    /** A tombstone older than this is cleared from the folder. */
    val TOMBSTONE_LIFETIME: Duration = Duration.ofDays(60)

    /**
     * The steps that bring this device and the folder into agreement, in the order of their ids; the
     * drafts [excluding] are left alone this time.
     */
    fun plan(
        local: List<SyncDraft>,
        remote: Map<UUID, RemoteDraft>,
        ledger: DraftLedger,
        now: Instant,
        excluding: Set<UUID> = emptySet(),
        makeId: () -> UUID = UUID::randomUUID,
    ): List<DraftStep> {
        val here = local.associateBy(SyncDraft::id)
        val ids = (here.keys + remote.keys + ledger.entries.keys.mapNotNull(::uuid)) - excluding
        return ids.sortedBy { it.toString().uppercase() }.mapNotNull { id ->
            val decision = Decision(id, here[id], ledger[id], now, makeId)
            decision.actions(remote[id]).takeIf { it.isNotEmpty() }?.let { DraftStep(id, it) }
        }
    }

    fun sameTime(a: Instant, b: Instant): Boolean = Duration.between(a, b).abs() < Duration.ofMillis(1)

    private fun uuid(text: String): UUID? = runCatching { UUID.fromString(text) }.getOrNull()

    private class Decision(
        val id: UUID,
        val local: SyncDraft?,
        val base: LedgerEntry?,
        val now: Instant,
        val makeId: () -> UUID,
    ) {
        val localChanged: Boolean =
            local != null && (base == null || base.deleted || !sameTime(local.updatedAt, base.stamp))

        fun expired(stamp: Instant): Boolean = Duration.between(stamp, now) > TOMBSTONE_LIFETIME

        fun actions(remote: RemoteDraft?): List<DraftAction> {
            val file = remote?.file
            return when {
                remote == null -> absent()
                file != null -> file(file, remote.etag)
                base != null -> unchanged(base)
                else -> emptyList()
            }
        }

        /** Nothing there: this device's draft goes there, new or removed there by hand. */
        private fun absent(): List<DraftAction> = when {
            local != null -> listOf(upload(local))
            base != null -> listOf(DraftAction.Remember(id, null))
            else -> emptyList()
        }

        /** The file is the one the ledger knows. */
        private fun unchanged(base: LedgerEntry): List<DraftAction> = when {
            local != null -> if (localChanged || base.deleted) listOf(upload(local)) else emptyList()
            base.deleted -> if (expired(base.stamp)) listOf(DraftAction.RemoveRemote(id)) else emptyList()
            else -> listOf(DraftAction.Upload(DraftFile.tombstone(id, now)))
        }

        private fun file(file: DraftFile, etag: String?): List<DraftAction> {
            val remoteChanged = base == null || base.deleted != file.isTombstone || !sameTime(base.stamp, file.stamp)
            val agreed = LedgerEntry(file.stamp, file.isTombstone, etag)
            val remember = if (base == agreed) emptyList() else listOf(DraftAction.Remember(id, agreed))
            val content = file.draft
            if (file.isTombstone || content == null) return tombstone(file, etag, remember)
            val incoming = SyncDraft(id, file.updatedAt, content)
            return when {
                local == null -> arrived(incoming, etag, remoteChanged)
                !localChanged && !remoteChanged -> remember
                !remoteChanged -> listOf(upload(local))
                !localChanged -> listOf(DraftAction.SaveLocal(incoming, local.updatedAt, etag))
                else -> conflict(local, incoming, etag)
            }
        }

        /**
         * There and not here: new there, or deleted here while edited there, an edit outweighing a deletion;
         * or deleted here and untouched there, a deletion to pass on.
         */
        private fun arrived(incoming: SyncDraft, etag: String?, remoteChanged: Boolean): List<DraftAction> =
            if (base != null && !base.deleted && !remoteChanged) {
                listOf(DraftAction.Upload(DraftFile.tombstone(id, now)))
            } else {
                listOf(DraftAction.SaveLocal(incoming, null, etag))
            }

        /** Deleted there: applied to a draft untouched here since the last sync; an edit since comes back. */
        private fun tombstone(file: DraftFile, etag: String?, remember: List<DraftAction>): List<DraftAction> = when {
            local == null -> if (expired(file.stamp)) listOf(DraftAction.RemoveRemote(id)) else remember
            !localChanged -> listOf(DraftAction.DeleteLocal(id, local.updatedAt, file, etag))
            else -> listOf(upload(local))
        }

        /** Both changed since they last agreed. */
        private fun conflict(local: SyncDraft, incoming: SyncDraft, etag: String?): List<DraftAction> {
            val localNewer = local.updatedAt >= incoming.updatedAt
            val winner = if (localNewer) upload(local) else DraftAction.SaveLocal(incoming, local.updatedAt, etag)
            if (local.content == incoming.content) return listOf(winner)
            val older = if (localNewer) incoming else local
            val copy = SyncDraft(makeId(), older.updatedAt, DraftContent.conflictCopy(older.content, makeId()))
            return listOf(DraftAction.SaveLocal(copy, null, null), upload(copy), winner)
        }

        private fun upload(draft: SyncDraft) =
            DraftAction.Upload(DraftFile(draft.id, draft.updatedAt, draft = draft.content))
    }
}
