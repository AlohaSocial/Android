// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import java.time.Instant
import java.util.UUID
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import social.aloha.core.data.compose.DraftMedia
import social.aloha.core.data.compose.DraftPoll
import social.aloha.core.data.compose.DraftPost
import social.aloha.core.data.compose.DraftSegment
import social.aloha.core.model.Visibility

class DraftFileTest {
    private val id = UUID.fromString("0f9b8f8e-3c1a-4c55-9a43-1d6f8c1b2a10")

    @Test
    fun `a draft survives the file, its time to the millisecond and its id in capitals`() {
        val at = Instant.parse("2027-01-15T08:00:00.123Z")
        val post = DraftPost(
            listOf(DraftSegment("First"), DraftSegment("Second")),
            spoiler = "Spoilers",
            visibility = Visibility.Unlisted,
            language = "de",
            poll = DraftPoll(listOf("Yes", "No"), 3600, multiple = true),
            scheduledAt = Instant.parse("2027-02-01T10:00:00.500Z"),
        )
        val text = DraftFile(id, at, draft = DraftContent.of(post, id)).encode()
        assertTrue(text.contains("\"id\": \"0F9B8F8E-3C1A-4C55-9A43-1D6F8C1B2A10\""))
        assertTrue(text.contains("\"updatedAt\": \"2027-01-15T08:00:00.123Z\""))
        val keys = Regex("^  \"(\\w+)\"", RegexOption.MULTILINE).findAll(text).map { it.groupValues[1] }.toList()
        assertEquals(keys.sorted(), keys)
        val back = DraftFile.decode(text)
        assertEquals(at, back.updatedAt)
        val restored = DraftContent.post(requireNotNull(back.draft), null)
        assertEquals(listOf("First", "Second"), restored.segments.map(DraftSegment::text))
        assertEquals(post.copy(elsewhere = restored.elsewhere), restored)
    }

    @Test
    fun `a sparse file still reads, each missing field its default`() {
        val file = DraftFile.decode(
            """{"format":1,"id":"$id","updatedAt":"2027-01-15T08:00:00Z","draft":{"text":"Hi"}}""",
        )
        val post = DraftContent.post(requireNotNull(file.draft), null)
        assertEquals("Hi", post.segments.single().text)
        assertEquals(Visibility.Public, post.visibility)
        assertNull(post.poll)
        val written = DraftContent.of(post, id)
        assertEquals(JsonPrimitive(id.toString().uppercase()), written["idempotencyKey"])
    }

    @Test
    fun `a tombstone has no draft`() {
        val at = Instant.parse("2027-01-15T08:00:00Z")
        val tombstone = DraftFile.decode(DraftFile.tombstone(id, at).encode())
        assertTrue(tombstone.isTombstone)
        assertNull(tombstone.draft)
        assertEquals(at, tombstone.stamp)
    }

    @Test
    fun `file names carry the id, and nothing else is taken for a draft`() {
        assertEquals("Aloha Social/Drafts/0F9B8F8E-3C1A-4C55-9A43-1D6F8C1B2A10.json", DraftFile.path(id))
        assertEquals(id, DraftFile.id("0F9B8F8E-3C1A-4C55-9A43-1D6F8C1B2A10.json"))
        assertNull(DraftFile.id("notes.txt"))
        assertNull(DraftFile.id("1-2-3-4-5.json"))
        assertNull(DraftFile.id("0F9B8F8E-3C1A-4C55-9A43-1D6F8C1B2A10.json.bak"))
    }

    @Test
    fun `files on the device do not travel, their number does, and stay here when the draft comes back`() {
        val local = DraftMedia("a.jpg", "image/jpeg", path = "/files/uploads/a.jpg")
        val uploaded = DraftMedia("b.jpg", "image/jpeg", mediaId = "109", description = "A bird")
        val post = DraftPost(listOf(DraftSegment("Pictures", listOf(local, uploaded))))
        val content = DraftContent.of(post, id)
        assertEquals(JsonArray(listOf(JsonPrimitive("109"))), content["uploadedMediaIDs"])
        assertEquals(JsonPrimitive(1), content["attachmentsLeftOnDevice"])
        assertFalse(content.toString().contains("/files/uploads"))
        val back = DraftContent.post(content, post)
        assertEquals(listOf(uploaded, local), back.segments.single().media)
    }

    @Test
    fun `what this app does not show is written back as it came`() {
        val incoming = JsonObject(
            mapOf(
                "text" to JsonPrimitive("Video"),
                "videoTitle" to JsonPrimitive("Sunset"),
                "marksAsAIGenerated" to JsonPrimitive(true),
                "idempotencyKey" to JsonPrimitive("KEY-1"),
            ),
        )
        val post = DraftContent.post(incoming, null).let { it.copy(segments = listOf(DraftSegment("Video, edited"))) }
        val written = DraftContent.of(post, id)
        assertEquals(JsonPrimitive("Sunset"), written["videoTitle"])
        assertEquals(JsonPrimitive(true), written["marksAsAIGenerated"])
        assertEquals(JsonPrimitive("KEY-1"), written["idempotencyKey"])
        assertEquals(JsonPrimitive("Video, edited"), written["text"])
    }

    @Test
    fun `a visibility this app does not know is never public`() {
        val post = DraftContent.post(JsonObject(mapOf("visibility" to JsonPrimitive("local"))), null)
        assertEquals(Visibility.Direct, post.visibility)
        assertEquals(
            JsonPrimitive("direct"),
            DraftContent.of(DraftPost(visibility = Visibility.Unknown), id).jsonObject["visibility"],
        )
    }
}
