// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import java.time.Instant
import kotlinx.serialization.Serializable

/** What to paste into the old server's "move to" box. */
@Serializable
public data class MigrationAnnouncement(val handle: String, val address: String)

/** Which of some handles exist somewhere, one entry per handle. */
@Serializable
public data class MigrationLookup(val entries: List<MigrationEntry> = emptyList())

@Serializable
public data class MigrationEntry(val handle: String, val found: Boolean, val account: Account? = null) {
    val id: String get() = handle
}

/**
 * A server's account of what an import did. The keys vary by kind (`followed`, `skipped`,
 * `imported`, …), so they are kept as they came, sorted by key.
 */
@Serializable
public data class MigrationReport(val lines: List<MigrationLine> = emptyList(), val log: List<String> = emptyList())

@Serializable
public data class MigrationLine(val key: String, val value: String)

/** The lists an account can take somewhere else or bring here. */
public enum class MigrationListKind(override val wire: String) : WireValue {
    Following("following"),
    Followers("followers"),
    Blocks("blocks"),
    Mutes("mutes"),
    Lists("lists"),
    Bookmarks("bookmarks"),
    DomainBlocks("domain_blocks"),
    ;

    /** The route an import of this kind lives at: following goes in as `follows`, the rest keep their name. */
    public val importPath: String get() = if (this == Following) "follows" else wire

    /** Whether a file of this kind can be brought in: followers are each follower's own to give. */
    public val importable: Boolean get() = this != Followers
}

/** What an import brings in, as the server names it. */
public enum class ImportKind(override val wire: String) : WireValue {
    Follows("follows"),
    Blocks("blocks"),
    Mutes("mutes"),
    Lists("lists"),
    Bookmarks("bookmarks"),
    DomainBlocks("domain_blocks"),
    Posts("posts"),
    MoveIn("move_in"),
    BlueskyFollows("bluesky_follows"),
    Unknown(""),
    ;

    public companion object {
        public fun fromWire(raw: String?): ImportKind = entries.fromWire(raw, Unknown)
    }
}

/** Where an import got to. */
public enum class ImportStatus(override val wire: String) : WireValue {
    Queued("queued"),
    Running("running"),
    Done("done"),
    Failed("failed"),
    Unknown(""),
    ;

    /** Whether the server still works on it; a finished import can be taken off the list. */
    public val active: Boolean get() = this == Queued || this == Running

    public companion object {
        public fun fromWire(raw: String?): ImportStatus = entries.fromWire(raw, Unknown)
    }
}

/** An import the account asked for, with its counts: [done] of [total] rows so far, some [skipped] or [failed]. */
public data class ImportJob(
    val id: String,
    val kind: ImportKind,
    val status: ImportStatus,
    val total: Int = 0,
    val done: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
)

/** Whether the account moved away: where to and when, and from when it may move again. */
public data class MoveStatus(val movedTo: String = "", val movedAt: Instant? = null, val canMoveAt: Instant? = null) {
    val moved: Boolean get() = movedTo.isNotEmpty()
}

/** How much of a collection on another server can be copied: [total] items, listed only when [readable]. */
public data class Reach(val total: Int = 0, val readable: Boolean = false)

/** An account elsewhere as moving here would copy it; [finishable] when its server is Aloha Social too. */
public data class MoveInCandidate(
    val acct: String,
    val name: String = "",
    val avatarUrl: String? = null,
    val following: Reach = Reach(),
    val posts: Reach = Reach(),
    val finishable: Boolean = false,
)
