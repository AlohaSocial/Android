// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

/** Some of the people who may reply to a post, as Aloha Social's `reply_policy` names them. */
public enum class ReplyAudience(override val wire: String) : WireValue {
    Followers("followers"),
    Following("following"),
    Mentioned("mentioned"),
}

/** Who may reply to a post, Aloha Social's `reply_policy`. The author always may. */
public sealed interface ReplyPolicy {
    /** The policy as the server takes it. */
    public val wire: String

    public data object Everyone : ReplyPolicy {
        override val wire: String get() = "everyone"
    }

    /** Only [audiences] and the members of [lists], the author's own lists by id; with neither, nobody. */
    public data class Only(val audiences: Set<ReplyAudience> = emptySet(), val lists: List<String> = emptyList()) :
        ReplyPolicy {
        override val wire: String
            get() = if (audiences.isEmpty() && lists.isEmpty()) {
                NOBODY
            } else {
                (ReplyAudience.entries.filter { it in audiences }.map { it.wire } + lists.map { "$LIST$it" })
                    .joinToString(",")
            }
    }

    public companion object {
        private const val NOBODY = "nobody"
        private const val LIST = "list:"

        /** The policy [wire] names; null for none, and parts this app does not know are left out. */
        public fun parse(wire: String?): ReplyPolicy? {
            val parts = wire?.split(',')?.map(String::trim)?.filter(String::isNotEmpty).orEmpty()
            return when {
                parts.isEmpty() -> null

                Everyone.wire in parts -> Everyone

                else -> Only(
                    ReplyAudience.entries.filter { it.wire in parts }.toSet(),
                    parts.filter { it.startsWith(LIST) }.map { it.removePrefix(LIST) },
                )
            }
        }
    }
}
