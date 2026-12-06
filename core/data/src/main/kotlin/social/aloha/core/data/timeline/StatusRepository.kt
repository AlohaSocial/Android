// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.timeline

import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import social.aloha.core.database.CachedStatusEntity
import social.aloha.core.database.StatusDao
import social.aloha.core.html.StatusHtmlParser
import social.aloha.core.model.ContentClassifier
import social.aloha.core.model.ContentKind
import social.aloha.core.model.MediaDimensions
import social.aloha.core.model.Status
import social.aloha.core.model.StatusCounts

/**
 * One status, one truth: every status an account has seen is stored once, and every timeline points
 * at that copy, so an edit, a favourite or a deletion shows up everywhere it appears.
 */
@Singleton
public class StatusRepository @Inject constructor(private val dao: StatusDao, private val clock: Clock) {
    private val decoded = DecodedStatuses()
    private val toggles = Toggles(clock)

    /** Held from working out a page's rows to writing them, so a toggle saved meanwhile is not undone. */
    private val saves = Mutex()

    public fun observe(accountId: String, statusId: String): Flow<Status?> = dao.observe(accountId, statusId).map {
        it?.let { entity -> decoded.of(accountId, entity.serverId, entity.payloadJson, entity.cachedAt) }
    }

    /** The stored copies of [statusIds], by id, as they change; ids not stored are missing from the map. */
    public fun observe(accountId: String, statusIds: List<String>): Flow<Map<String, Status>> {
        if (statusIds.isEmpty()) return flowOf(emptyMap())
        val chunks = statusIds.distinct().chunked(MAXIMUM_BOUND_IDS).map { ids ->
            dao.observeMany(accountId, ids).map { rows ->
                rows.mapNotNull { decoded.of(accountId, it.serverId, it.payloadJson, it.cachedAt) }
            }
        }
        return combine(chunks) { parts -> parts.flatMap { it }.associateBy { it.id } }
    }

    /**
     * Stores each of [statuses], as [save] does, in one write: a thread can bring hundreds, and encoding
     * them happens off the caller's thread.
     */
    public suspend fun saveAll(accountId: String, statuses: List<Status>) {
        if (statuses.isEmpty()) return
        saves.withLock {
            val rows = withContext(Dispatchers.Default) {
                val byId = statuses.associateBy { it.id }
                val boosts = byId.keys.chunked(MAXIMUM_BOUND_IDS).flatMap { dao.boostsOfAny(accountId, it) }
                    .filter { it.serverId !in byId }
                    .mapNotNull { boost ->
                        val boosted = byId[boost.reblogOfId] ?: return@mapNotNull null
                        decoded.of(accountId, boost.serverId, boost.payloadJson, boost.cachedAt)
                            ?.copy(reblog = boosted)
                    }
                entities(accountId, byId.values + boosts)
            }
            dao.upsertAll(rows)
        }
    }

    /**
     * The numbers of each stored post [counts] names set to them, on what a boost boosts where the post is
     * one, each stored as [save] stores it: a recent toggle of the reader's keeps its own. A post not
     * stored is left alone.
     */
    public suspend fun saveCounts(accountId: String, counts: List<StatusCounts>) {
        saves.withLock {
            counts.forEach { counted -> get(accountId, counted.id)?.let { save(accountId, it.counted(counted)) } }
        }
    }

    public suspend fun get(accountId: String, statusId: String): Status? =
        dao.get(accountId, statusId)?.let { decoded.of(accountId, it.serverId, it.payloadJson, it.cachedAt) }

    /**
     * Replaces the stored copy, which is what an action the server confirmed or refused does. A boost
     * carries a copy of what it boosts, so every stored boost of [status] is rewritten with it: a
     * favourite shows on the post and on each boost of it alike.
     */
    public suspend fun save(accountId: String, status: Status) {
        val boosts = dao.boostsOfAny(accountId, listOf(status.id)).mapNotNull { boost ->
            decoded.of(accountId, boost.serverId, boost.payloadJson, boost.cachedAt)?.copy(reblog = status)
        }
        dao.upsertAll(entities(accountId, listOf(status) + boosts))
    }

    /**
     * Stores what the reader's own toggle set on [status], a favourite, a boost, a bookmark, as [save]
     * does. For [TOGGLE_HOLD] after, a page fetched around it, which may predate it, cannot take that
     * back: what was toggled is kept on any copy stored meanwhile.
     */
    public suspend fun saveToggled(accountId: String, status: Status) {
        saves.withLock {
            toggles.remember(accountId, status)
            save(accountId, status)
        }
    }

    /**
     * What each of [statuses] is, for the mode it belongs in. The server's description decides; where
     * it described too little, what a player saw since and settled through [reclassify] does.
     */
    public suspend fun kinds(accountId: String, statuses: List<Status>): Map<String, ContentKind> {
        val classified = statuses.associate { it.id to ContentClassifier.classify(it) }
        val open = classified.filterValues { it == ContentKind.Undetermined }.keys.toList()
        if (open.isEmpty()) return classified
        val settled = open.chunked(MAXIMUM_BOUND_IDS).flatMap { dao.kinds(accountId, it) }
            .mapNotNull { stored -> kindOf(stored.contentKind)?.let { stored.serverId to it } }
            .filter { (_, kind) -> kind != ContentKind.Undetermined }
        return classified + settled
    }

    /**
     * A player has seen the real length and size of [attachmentId] in [statusId], which the server did
     * not describe: what the post is follows from that, for it and every boost of it, and is kept, so it
     * is never worked out twice. Null when the post is not stored.
     */
    public suspend fun reclassify(
        accountId: String,
        statusId: String,
        attachmentId: String,
        observed: MediaDimensions,
    ): ContentKind? {
        val status = get(accountId, statusId) ?: return null
        val kind = ContentClassifier.reclassify(status, attachmentId, observed)
        val shown = status.displayed.id
        val rows = listOfNotNull(dao.get(accountId, statusId), dao.get(accountId, shown)) +
            dao.boostsOfAny(accountId, listOf(shown))
        dao.upsertAll(rows.distinctBy { it.serverId }.map { it.copy(contentKind = kind.name) })
        return kind
    }

    /** The rows to store for [statuses], keeping what a player settled about any of them. */
    internal suspend fun entities(accountId: String, statuses: List<Status>): List<CachedStatusEntity> {
        val kinds = kinds(accountId, statuses)
        return statuses.map { entity(accountId, toggles.applied(accountId, it), kinds.getValue(it.id)) }
    }

    /** A deletion, or a 404 on refetch: the status goes, and from every timeline. */
    public suspend fun delete(accountId: String, statusId: String) {
        dao.delete(accountId, statusId)
    }

    /** Everything [authorId] posted or was boosted in, gone at once: what blocking or muting them means. */
    public suspend fun removeAuthor(accountId: String, authorId: String) {
        dao.deleteByAuthor(accountId, authorId)
    }

    private fun entity(accountId: String, status: Status, kind: ContentKind): CachedStatusEntity = CachedStatusEntity(
        accountId = accountId,
        serverId = status.id,
        payloadJson = json.encodeToString(Status.serializer(), status),
        cachedAt = clock.millis(),
        contentKind = kind.name,
        plainText = StatusHtmlParser.plainText(status.displayed.content),
        authorId = status.account.id,
        boostedAuthorId = status.reblog?.account?.id,
        reblogOfId = status.reblog?.id,
    )

    internal fun decode(accountId: String, statusId: String, payloadJson: String, cachedAt: Long): Status? =
        decoded.of(accountId, statusId, payloadJson, cachedAt)

    internal companion object {
        const val MAXIMUM_BOUND_IDS = 900

        /** How long a toggle outweighs pages fetched around it: longer than a page takes to arrive. */
        const val TOGGLE_HOLD = 30_000L
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }
    }
}

/**
 * Decoded statuses by id and write time, so a re-emitted timeline decodes only the rows that changed
 * rather than every payload on the screen. The least recently used entry goes once the cache is full.
 */
private class DecodedStatuses(private val capacity: Int = CAPACITY) {
    /** A decode with the payload it came from: two saves within one millisecond differ in payload. */
    private class Decoded(val payloadJson: String, val status: Status)

    private val entries = object : LinkedHashMap<String, Decoded>(capacity, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Decoded>?): Boolean = size > capacity
    }

    fun of(accountId: String, statusId: String, payloadJson: String, cachedAt: Long): Status? {
        val key = "$accountId|$statusId|$cachedAt"
        synchronized(entries) { entries[key] }?.takeIf { it.payloadJson == payloadJson }?.let { return it.status }
        return decode(payloadJson)?.also { synchronized(entries) { entries[key] = Decoded(payloadJson, it) } }
    }

    // a payload written by an older build that no longer decodes is a cache miss, not a crash
    private fun decode(payloadJson: String): Status? = try {
        StatusRepository.json.decodeFromString(Status.serializer(), payloadJson)
    } catch (_: SerializationException) {
        null
    }

    private companion object {
        const val CAPACITY = 1_000
        const val LOAD_FACTOR = 0.75f
    }
}

private fun kindOf(name: String): ContentKind? = ContentKind.entries.firstOrNull { it.name == name }

/** The reader's recent toggles, by account and status, and when each was made. */
private class Toggles(private val clock: Clock) {
    private class Toggled(val at: Long, val status: Status)

    private val made = ConcurrentHashMap<String, Toggled>()

    fun remember(accountId: String, status: Status) {
        made["$accountId/${status.id}"] = Toggled(clock.millis(), status)
    }

    /** [status] with what a recent toggle set on it, or on what it boosts, kept. */
    fun applied(accountId: String, status: Status): Status {
        val now = clock.millis()
        fun recent(id: String) = made["$accountId/$id"]?.takeIf { now - it.at < StatusRepository.TOGGLE_HOLD }?.status
        val boosted = status.reblog?.let { reblog -> recent(reblog.id)?.let { reblog.keeping(it) } }
        val own = recent(status.id)?.let { status.keeping(it) } ?: status
        return if (boosted != null) own.copy(reblog = boosted) else own
    }
}

/** [this] with [counts]' numbers, or what it boosts with them. */
private fun Status.counted(counts: StatusCounts): Status = reblog?.let { copy(reblog = it.counted(counts)) } ?: copy(
    repliesCount = counts.replies,
    reblogsCount = counts.reblogs,
    favouritesCount = counts.favourites,
    dislikesCount = counts.dislikes,
    quotesCount = counts.quotes ?: quotesCount,
)

/** [this] with the interaction state of [toggled]: what the reader set, and the counts that came with it. */
private fun Status.keeping(toggled: Status): Status = copy(
    favourited = toggled.favourited,
    favouritesCount = toggled.favouritesCount,
    reblogged = toggled.reblogged,
    reblogsCount = toggled.reblogsCount,
    bookmarked = toggled.bookmarked,
    pinned = toggled.pinned,
    muted = toggled.muted,
    disliked = toggled.disliked,
    dislikesCount = toggled.dislikesCount,
    video = video?.let { video -> toggled.video?.let { video.copy(dislikes = it.dislikes) } ?: video },
)
