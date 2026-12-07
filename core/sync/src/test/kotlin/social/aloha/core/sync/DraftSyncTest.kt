// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.data.compose.DraftPost
import social.aloha.core.data.compose.DraftSegment
import social.aloha.core.data.compose.OutboxEntry
import social.aloha.core.model.OutboxState
import social.aloha.core.testing.SignedInFixture

@RunWith(RobolectricTestRunner::class)
class DraftSyncTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val folder = MemoryFolder()
    private val clock = SteppingClock()
    private val phone = Device()
    private val tablet = Device()

    @After
    fun close() {
        phone.fixture.close()
        tablet.fixture.close()
    }

    @Test
    fun `written on one, edited on the other, deleted on the first, all three travel`() = runBlocking {
        val id = UUID.randomUUID().toString()
        phone.outbox.saveDraft(id, ACCOUNT, post("Started on the phone"))
        phone.sync()
        tablet.sync()
        assertEquals(listOf("Started on the phone"), tablet.texts())

        tablet.outbox.saveDraft(id, ACCOUNT, post("Finished on the tablet"))
        tablet.sync()
        phone.sync()
        assertEquals(listOf("Finished on the tablet"), phone.texts())

        phone.outbox.delete(id, files = true)
        phone.sync()
        assertTrue(DraftFile.decode(folder.files.getValue(UUID.fromString(id)).first).isTombstone)
        tablet.sync()
        assertEquals(emptyList<String>(), tablet.texts())

        val before = folder.writes
        assertEquals(0, phone.sync().failures)
        assertEquals(before, folder.writes)
    }

    @Test
    fun `edited differently on both while apart, each device ends with both versions`() = runBlocking {
        val id = UUID.randomUUID().toString()
        phone.outbox.saveDraft(id, ACCOUNT, post("Draft"))
        phone.sync()
        tablet.sync()
        phone.outbox.saveDraft(id, ACCOUNT, post("Phone’s ending"))
        tablet.outbox.saveDraft(id, ACCOUNT, post("Tablet’s ending"))

        phone.sync()
        assertEquals(1, tablet.sync().conflicts)
        phone.sync()

        val both = setOf("Phone’s ending", "Tablet’s ending")
        assertEquals(both, phone.texts().toSet())
        assertEquals(both, tablet.texts().toSet())
        val copy = tablet.all().single { it.post.elsewhere?.contains("isConflictCopy") == true }
        assertEquals("Phone’s ending", copy.post.segments.single().text)
    }

    @Test
    fun `a post queued to send, or open in a composer, is left alone`() = runBlocking {
        phone.outbox.queue("q", ACCOUNT, post("Going out"))
        val open = UUID.randomUUID().toString()
        phone.outbox.saveDraft(open, ACCOUNT, post("Typing"))
        phone.synced.hold(open)
        phone.sync()
        assertTrue(folder.files.isEmpty())

        phone.synced.release(open)
        phone.sync()
        assertEquals(setOf(UUID.fromString(open)), folder.files.keys)
    }

    @Test
    fun `a draft saved while sync was deciding is not overwritten`() = runBlocking {
        val id = UUID.randomUUID().toString()
        phone.outbox.saveDraft(id, ACCOUNT, post("Typed just now"))
        val seen = requireNotNull(phone.outbox.get(id)).updatedAt
        phone.outbox.saveDraft(id, ACCOUNT, post("Typed a moment later"))
        val incoming = OutboxEntry(id, ACCOUNT, OutboxState.Draft, post("From elsewhere"), clock.instant(), null)
        assertFalse(phone.synced.replace(incoming, seen))
        assertEquals(listOf("Typed a moment later"), phone.texts())
        assertEquals(OutboxState.Draft, phone.outbox.get(id)?.state)
    }

    private fun post(text: String) = DraftPost(listOf(DraftSegment(text)))

    private inner class Device {
        val fixture = SignedInFixture(context, clock)
        val outbox = fixture.outbox
        val synced = fixture.syncedDrafts
        private var ledger = DraftLedger()

        suspend fun sync(): DraftSynchronizer.Outcome {
            val outcome = DraftSynchronizer(folder, synced).sync(ACCOUNT, ledger, synced.held, clock.instant())
            ledger = outcome.ledger
            return outcome
        }

        suspend fun all() = synced.all(ACCOUNT)

        suspend fun texts(): List<String> = all().map { it.post.segments.first().text }
    }

    /** A clock a millisecond on at every reading, so every save is later than the one before. */
    private class SteppingClock : Clock() {
        private var now = Instant.parse("2027-01-15T08:00:00Z")

        override fun instant(): Instant = now.also { now = now.plusMillis(1) }

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock = this
    }

    private class MemoryFolder : DraftFolder {
        val files = HashMap<UUID, Pair<String, String>>()
        var writes = 0

        override suspend fun list(): Map<UUID, String?> = files.mapValues { it.value.second }

        override suspend fun read(id: UUID): String = files.getValue(id).first

        override suspend fun write(id: UUID, text: String): String {
            writes++
            files[id] = text to "etag-$writes"
            return "etag-$writes"
        }

        override suspend fun remove(id: UUID) {
            files -= id
        }
    }

    private companion object {
        const val ACCOUNT = "account"
    }
}
