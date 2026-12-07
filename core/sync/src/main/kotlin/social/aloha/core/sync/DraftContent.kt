// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.sync

import java.util.Locale
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import social.aloha.core.data.compose.DraftMedia
import social.aloha.core.data.compose.DraftPoll
import social.aloha.core.data.compose.DraftPost
import social.aloha.core.data.compose.DraftSegment
import social.aloha.core.model.StatusPlace
import social.aloha.core.model.Visibility

/**
 * A draft's content as the synced file holds it, and back. The thread is the first post's text and the
 * texts after it; media already uploaded travel by id with the first post, and the files only on this
 * device stay here, their number going instead. What the file holds that this app does not show is kept
 * with the draft and written back as it came.
 */
internal object DraftContent {
    /** [post], draft [id], as the file holds it. */
    fun of(post: DraftPost, id: UUID): JsonObject {
        val first = post.segments.first()
        val leftHere = first.media.count { it.mediaId == null } + post.segments.drop(1).sumOf { it.media.size }
        val fields = elsewhere(post).toMutableMap()
        fields.putIfAbsent(KEY, JsonPrimitive(id.toString().uppercase(Locale.ROOT)))
        if (leftHere > 0) fields[LEFT_HERE] = JsonPrimitive(leftHere)
        fields["text"] = JsonPrimitive(first.text)
        fields["threadSegments"] = strings(post.segments.drop(1).map(DraftSegment::text))
        fields["spoilerText"] = JsonPrimitive(post.spoiler.orEmpty())
        fields["visibility"] = JsonPrimitive(post.visibility.takeUnless { it == Visibility.Unknown }?.wire ?: DIRECT)
        fields["sensitive"] = JsonPrimitive(post.spoiler != null || post.mediaSensitive)
        fields["uploadedMediaIDs"] = strings(first.media.mapNotNull(DraftMedia::mediaId))
        fields["pollOptions"] = strings(post.poll?.options.orEmpty())
        fields["pollMultiple"] = JsonPrimitive(post.poll?.multiple == true)
        fields["pollHideTotals"] = JsonPrimitive(post.poll?.hideTotals == true)
        val optional = mapOf(
            "language" to post.language,
            "inReplyToID" to post.replyToId,
            "pollExpiresIn" to post.poll?.seconds,
            "scheduledAt" to post.scheduledAt?.let(DraftFile::timestamp),
            "quotedID" to post.quotedId,
            "quotePolicy" to post.quotePolicy,
            "replyPolicy" to post.replyPolicy,
            "placeID" to post.place?.id?.ifEmpty { null },
            "placeName" to post.place?.name?.ifEmpty { null },
            "placeCountry" to post.place?.country,
        )
        optional.forEach { (key, value) ->
            when (value) {
                null -> fields.remove(key)
                is Long -> fields[key] = JsonPrimitive(value)
                else -> fields[key] = JsonPrimitive(value.toString())
            }
        }
        return JsonObject(fields)
    }

    /**
     * The draft [content] describes, over [here], the draft as this device has it: what this app keeps
     * that the file does not stays, and so do the files attached only here.
     */
    fun post(content: JsonObject, here: DraftPost?): DraftPost {
        val base = here ?: DraftPost()
        val hereFirst = base.segments.first().media
        val first = content.strings("uploadedMediaIDs").map { id ->
            hereFirst.find { it.mediaId == id } ?: DraftMedia(fileName = id, mimeType = UNKNOWN_TYPE, mediaId = id)
        } + hereFirst.filter { it.mediaId == null }
        val texts = listOf(content.string("text").orEmpty()) + content.strings("threadSegments")
        val spoiler = content.string("spoilerText")?.ifEmpty { null }
        return base.copy(
            segments = texts.mapIndexed { index, text ->
                val media = if (index == 0) first else base.segments.getOrNull(index)?.media.orEmpty()
                DraftSegment(text, media)
            },
            spoiler = spoiler,
            visibility = content.string("visibility")?.let(::visibility) ?: Visibility.Public,
            mediaSensitive = spoiler == null && content.boolean("sensitive"),
            language = content.string("language"),
            replyToId = content.string("inReplyToID"),
            poll = poll(content),
            scheduledAt = content.string("scheduledAt")?.let { runCatching { DraftFile.instant(it) }.getOrNull() },
            quotedId = content.string("quotedID"),
            quotePolicy = content.string("quotePolicy"),
            replyPolicy = content.string("replyPolicy"),
            place = place(content),
            elsewhere = JsonObject(content - SHOWN).toString(),
        )
    }

    /** [content] marked as the copy a conflict left, under a key of its own, so it posts apart. */
    fun conflictCopy(content: JsonObject, key: UUID): JsonObject = JsonObject(
        content + mapOf(
            KEY to JsonPrimitive(key.toString().uppercase(Locale.ROOT)),
            "isConflictCopy" to JsonPrimitive(true),
        ),
    )

    private fun poll(content: JsonObject): DraftPoll? = content.strings("pollOptions").takeIf { it.isNotEmpty() }?.let {
        DraftPoll(
            it,
            content.long("pollExpiresIn") ?: DAY_SECONDS,
            content.boolean("pollMultiple"),
            content.boolean("pollHideTotals"),
        )
    }

    private fun place(content: JsonObject): StatusPlace? {
        val id = content.string("placeID")
        val name = content.string("placeName")
        if (id == null && name == null) return null
        return StatusPlace(id.orEmpty(), name.orEmpty(), content.string("placeCountry"))
    }

    private fun elsewhere(post: DraftPost): Map<String, JsonElement> = post.elsewhere
        ?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        .orEmpty()

    private fun visibility(wire: String): Visibility =
        Visibility.entries.firstOrNull { it.wire == wire && it != Visibility.Unknown } ?: Visibility.Direct

    private fun strings(values: List<String>) = JsonArray(values.map(::JsonPrimitive))

    private fun JsonObject.primitive(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

    private fun JsonObject.string(key: String): String? = primitive(key)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.boolean(key: String): Boolean = primitive(key)?.booleanOrNull == true

    private fun JsonObject.long(key: String): Long? = primitive(key)?.longOrNull

    private fun JsonObject.strings(key: String): List<String> =
        (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

    private const val KEY = "idempotencyKey"
    private const val LEFT_HERE = "attachmentsLeftOnDevice"
    private const val DIRECT = "direct"
    private const val UNKNOWN_TYPE = "application/octet-stream"
    private const val DAY_SECONDS = 86_400L

    /** The fields this app shows, and so writes from the draft itself. */
    private val SHOWN = setOf(
        "text", "threadSegments", "spoilerText", "visibility", "sensitive", "language", "inReplyToID",
        "uploadedMediaIDs", "pollOptions", "pollExpiresIn", "pollMultiple", "pollHideTotals", "scheduledAt",
        "quotedID", "quotePolicy", "replyPolicy", "placeID", "placeName", "placeCountry",
    )
}
