// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import kotlinx.serialization.Serializable

/**
 * Where an account is on Bluesky through its server's bridge: shown on a profile when [handle] is
 * set and the account is not switched off there.
 */
@Serializable
public data class BlueskyHandle(
    val handle: String,
    val did: String = "",
    val url: String? = null,
    val active: Boolean? = null,
) {
    val showable: Boolean get() = handle.isNotEmpty() && active != false
}

/** A Bluesky feed or list the reader keeps, or one Bluesky suggests; [creator] is a handle. */
public data class BlueskyFeed(
    val uri: String,
    val name: String,
    val description: String = "",
    val avatar: String? = null,
    val creator: String = "",
    val list: Boolean = false,
    val pinned: Boolean = false,
) {
    val title: String get() = name.ifEmpty { uri }
}

/**
 * The reader's own presence on Bluesky. [handle] is the one in use, [assignedHandle] the server's,
 * which keeps resolving, and [customHandle] one on the reader's own domain, [customHandleBroken]
 * when that domain no longer points here. [publishBlocks] is absent where an answer leaves it out.
 */
public data class BlueskyIdentity(
    val handle: String,
    val did: String,
    val url: String?,
    val active: Boolean,
    val assignedHandle: String = "",
    val customHandle: String = "",
    val customHandleBroken: Boolean = false,
    val publishBlocks: Boolean? = null,
)

/** A topic trending on Bluesky: its [feed] where it has one, else what to [search] for. */
public data class BlueskyTrend(val topic: String, val label: String, val feed: String = "", val search: String = "") {
    val title: String get() = label.ifEmpty { topic }
}

/** Someone on Bluesky, by [did] and [handle], as suggestions and starter packs list them. */
public data class BlueskyPerson(
    val did: String,
    val handle: String,
    val name: String = "",
    val avatar: String? = null,
    val note: String = "",
) {
    val displayName: String get() = name.ifEmpty { handle }
}

/** A Bluesky starter pack: people and feeds to follow at once, and how many [joined] through it. */
public data class BlueskyStarterPack(
    val uri: String,
    val url: String?,
    val name: String,
    val description: String = "",
    val joined: Int = 0,
    val creator: BlueskyPerson? = null,
    val members: List<BlueskyPerson> = emptyList(),
    val feeds: List<BlueskyFeed> = emptyList(),
)

/** What following part of a starter pack did, by DID. */
public data class StarterPackFollow(val followed: List<String>, val failed: List<String>)

/** A shared Bluesky list the reader mutes or blocks every account on, kept up to date by the server. */
public data class ModerationList(val uri: String, val name: String, val block: Boolean, val accounts: Int)

/** Whether the reader's server bridges to Bluesky, as far as the reader can use it. */
public sealed interface BlueskyAvailability {
    public data object Available : BlueskyAvailability

    /** The server has Bluesky switched off. */
    public data object Off : BlueskyAvailability

    /** The routes take the Nextcloud session, which is not connected. */
    public data object NeedsNextcloud : BlueskyAvailability

    /** The reader's account is not set up on the server yet; [setupUrl] finishes it in a browser. */
    public data class NotSetUp(val setupUrl: String?) : BlueskyAvailability

    /** Not known: the server could not be reached. */
    public data object Unknown : BlueskyAvailability
}
