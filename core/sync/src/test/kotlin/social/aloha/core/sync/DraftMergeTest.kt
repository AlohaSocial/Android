// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftMergeTest {
    private val t0 = Instant.parse("2027-01-15T08:00:00.000Z")
    private val later = t0.plusSeconds(60)
    private val now = t0.plusSeconds(3600)
    private val id = UUID.fromString("0f9b8f8e-3c1a-4c55-9a43-1d6f8c1b2a10")
    private val copyId = UUID.fromString("7d2c1e44-8b0f-4a2e-9e6d-5c3b2a190f88")

    private fun content(text: String) = JsonObject(mapOf("text" to JsonPrimitive(text)))

    private fun draft(text: String, at: Instant = t0) = SyncDraft(id, at, content(text))

    private fun file(text: String, at: Instant = t0) = DraftFile(id, at, draft = content(text))

    private fun remote(file: DraftFile, etag: String? = "e1") = mapOf(id to RemoteDraft(etag, file))

    private fun ledger(stamp: Instant, deleted: Boolean = false, etag: String? = "e1") =
        DraftLedger().with(id, LedgerEntry(stamp, deleted, etag))

    private fun plan(
        local: List<SyncDraft> = emptyList(),
        remote: Map<UUID, RemoteDraft> = emptyMap(),
        ledger: DraftLedger = DraftLedger(),
        excluding: Set<UUID> = emptySet(),
    ) = DraftMerge.plan(local, remote, ledger, now, excluding) { copyId }.flatMap(DraftStep::actions)

    @Test
    fun `a draft only here is uploaded`() {
        assertEquals(listOf(DraftAction.Upload(file("Hello"))), plan(local = listOf(draft("Hello"))))
    }

    @Test
    fun `a draft only there arrives with the time it was written there`() {
        assertEquals(
            listOf(DraftAction.SaveLocal(draft("From the Mac", later), null, "e1")),
            plan(remote = remote(file("From the Mac", later))),
        )
    }

    @Test
    fun `nothing changed on either side does nothing`() {
        assertEquals(emptyList<DraftAction>(), plan(listOf(draft("Same")), remote(file("Same")), ledger(t0)))
    }

    @Test
    fun `changed only here is uploaded`() {
        assertEquals(
            listOf(DraftAction.Upload(file("Edited", later))),
            plan(listOf(draft("Edited", later)), remote(file("Same")), ledger(t0)),
        )
    }

    @Test
    fun `changed only there is saved here, if still as sync found it`() {
        assertEquals(
            listOf(DraftAction.SaveLocal(draft("Edited there", later), t0, "e2")),
            plan(listOf(draft("Same")), remote(file("Edited there", later), "e2"), ledger(t0)),
        )
    }

    @Test
    fun `deleted here sends a tombstone there`() {
        assertEquals(
            listOf(DraftAction.Upload(DraftFile.tombstone(id, now))),
            plan(remote = mapOf(id to RemoteDraft("e1", null)), ledger = ledger(t0)),
        )
    }

    @Test
    fun `deleted there and untouched here is deleted here`() {
        val tombstone = DraftFile.tombstone(id, later)
        assertEquals(
            listOf(DraftAction.DeleteLocal(id, t0, tombstone, "e2")),
            plan(listOf(draft("Same")), remote(tombstone, "e2"), ledger(t0)),
        )
    }

    @Test
    fun `deleted there but edited here since brings the edit back`() {
        val edited = draft("Still writing", later)
        assertEquals(
            listOf(DraftAction.Upload(file("Still writing", later))),
            plan(listOf(edited), remote(DraftFile.tombstone(id, later), "e2"), ledger(t0)),
        )
    }

    @Test
    fun `deleted here but edited there since brings the edit back here`() {
        assertEquals(
            listOf(DraftAction.SaveLocal(draft("Edited there", later), null, "e2")),
            plan(remote = remote(file("Edited there", later), "e2"), ledger = ledger(t0)),
        )
    }

    @Test
    fun `changed differently on both keeps the older as a copy beside the newer`() {
        val actions = plan(
            listOf(draft("Newer here", now.minusSeconds(10))),
            remote(file("Older there", later), "e2"),
            ledger(t0),
        )
        val copy = (actions[0] as DraftAction.SaveLocal).draft
        assertEquals(copyId, copy.id)
        assertEquals(JsonPrimitive("Older there"), copy.content["text"])
        assertEquals(JsonPrimitive(true), copy.content["isConflictCopy"])
        assertEquals(DraftAction.Upload(DraftFile(copyId, later, draft = copy.content)), actions[1])
        assertEquals(DraftAction.Upload(file("Newer here", now.minusSeconds(10))), actions[2])
    }

    @Test
    fun `changed on both to the same words keeps the newer time and makes no copy`() {
        assertEquals(
            listOf(DraftAction.SaveLocal(draft("Same words", later.plusSeconds(5)), later, "e2")),
            plan(
                listOf(draft("Same words", later)),
                remote(file("Same words", later.plusSeconds(5)), "e2"),
                ledger(t0),
            ),
        )
    }

    @Test
    fun `a draft both have but the ledger forgot is compared by content`() {
        assertEquals(
            DraftAction.Upload(file("Mine", later)),
            plan(listOf(draft("Mine", later)), remote(file("Mine"))).single(),
        )
    }

    @Test
    fun `an old tombstone is cleared, a recent one stays`() {
        val old = t0.minus(DraftMerge.TOMBSTONE_LIFETIME).minus(Duration.ofDays(1))
        assertEquals(
            listOf(DraftAction.RemoveRemote(id)),
            plan(remote = remote(DraftFile.tombstone(id, old)), ledger = ledger(old, deleted = true)),
        )
        val recent = DraftFile.tombstone(id, t0)
        assertEquals(emptyList<DraftAction>(), plan(remote = remote(recent), ledger = ledger(t0, deleted = true)))
    }

    @Test
    fun `a file removed by hand is put back rather than taken as a deletion`() {
        assertEquals(listOf(DraftAction.Upload(file("Kept"))), plan(listOf(draft("Kept")), ledger = ledger(t0)))
    }

    @Test
    fun `a draft open in a composer is left alone`() {
        assertTrue(plan(listOf(draft("Typing", later)), remote(file("Other", later)), ledger(t0), setOf(id)).isEmpty())
    }

    @Test
    fun `a new etag on an unchanged draft only updates the ledger`() {
        assertEquals(
            listOf(DraftAction.Remember(id, LedgerEntry(t0, false, "e9"))),
            plan(listOf(draft("Same")), remote(file("Same"), "e9"), ledger(t0)),
        )
    }
}
