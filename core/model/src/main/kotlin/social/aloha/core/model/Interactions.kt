// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import kotlinx.serialization.Serializable

/** An event put into Nextcloud Calendar: [already] there before, in the calendar called [calendar]. */
public data class EventImport(val already: Boolean, val calendar: String)

/**
 * What the author's server lets the reader do with a post from elsewhere, as Aloha Social passes it on;
 * what it does not speak about is allowed.
 */
@Serializable
public data class AllowedInteractions(val reply: Boolean = true, val boost: Boolean = true, val like: Boolean = true)

/** Where a reply of the reader's stands with a server that approves replies before showing them. */
@Serializable
public enum class ReplyApproval(override val wire: String) : WireValue {
    Pending("pending"),
    Approved("approved"),
    Rejected("rejected"),
    ;

    public companion object {
        /** The state [wire] names; null for none or one this app does not know. */
        public fun of(wire: String?): ReplyApproval? = entries.firstOrNull { it.wire == wire }
    }
}
