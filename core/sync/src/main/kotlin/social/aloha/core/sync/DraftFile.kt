// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One draft as it is kept in the account's own Nextcloud, `Aloha Social/Drafts/<ID>.json`, in the format
 * every Aloha Social app reads: [format], the [id] in capitals, when it was last changed, and the [draft]
 * itself. A deleted draft leaves a tombstone, the file with [deletedAt] and no draft, so a device that was
 * away learns of the deletion rather than putting the draft back.
 */
internal data class DraftFile(
    val id: UUID,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
    val draft: JsonObject? = null,
    val format: Int = FORMAT,
) {
    val isTombstone: Boolean get() = deletedAt != null || draft == null

    /** The moment this version stands for: the edit, or the deletion. */
    val stamp: Instant get() = deletedAt ?: updatedAt

    /** The file's text, its keys in order and indented, so a person reading their own file finds it legible. */
    fun encode(): String {
        val fields = buildMap {
            put("format", JsonPrimitive(format))
            put("id", JsonPrimitive(id.toString().uppercase(Locale.ROOT)))
            put("updatedAt", JsonPrimitive(timestamp(updatedAt)))
            deletedAt?.let { put("deletedAt", JsonPrimitive(timestamp(it))) }
            draft?.let { put("draft", it) }
        }
        return pretty.encodeToString(JsonElement.serializer(), sorted(JsonObject(fields)))
    }

    companion object {
        /** Bumped only by a change an older build would misread; a newer file is left alone. */
        const val FORMAT = 1

        /** Where the drafts are kept, from the root of the person's files. */
        const val FOLDER = "Aloha Social/Drafts"

        private const val SUFFIX = ".json"

        private val pretty = Json {
            prettyPrint = true
            prettyPrintIndent = "  "
        }

        /** Times to the millisecond: two edits a moment apart must not read as the same. */
        private val MILLIS = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

        fun tombstone(id: UUID, at: Instant): DraftFile = DraftFile(id, at, deletedAt = at)

        /**
         * The file [text] holds. Throws [IllegalArgumentException], which kotlinx.serialization's errors
         * are, for one that is not a draft file.
         */
        fun decode(text: String): DraftFile {
            val fields = Json.parseToJsonElement(text).jsonObject
            fun field(name: String) = fields[name]?.takeUnless { it is JsonNull }
            return DraftFile(
                id = UUID.fromString(requireNotNull(field("id")).jsonPrimitive.content),
                updatedAt = instant(requireNotNull(field("updatedAt")).jsonPrimitive.content),
                deletedAt = field("deletedAt")?.jsonPrimitive?.content?.let(::instant),
                draft = field("draft")?.jsonObject,
                format = requireNotNull(field("format")).jsonPrimitive.int,
            )
        }

        fun timestamp(at: Instant): String = MILLIS.format(at)

        fun instant(text: String): Instant = Instant.parse(text)

        fun path(id: UUID): String = "$FOLDER/${id.toString().uppercase(Locale.ROOT)}$SUFFIX"

        /** The draft a file in the folder is named after; null for anything else there. */
        fun id(fileName: String): UUID? = fileName.takeIf { it.endsWith(SUFFIX) }?.removeSuffix(SUFFIX)
            ?.takeIf { it.length == UUID_LENGTH }
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }

        private const val UUID_LENGTH = 36

        private fun sorted(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> JsonObject(element.toSortedMap().mapValues { sorted(it.value) })
            is JsonArray -> JsonArray(element.map(::sorted))
            else -> element
        }
    }
}
