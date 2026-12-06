// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.thread

import social.aloha.core.html.StatusHtmlParser
import social.aloha.core.model.Card
import social.aloha.core.model.Reaction
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.model.Status
import social.aloha.core.model.StatusEdit
import social.aloha.core.navigation.StatusListKind
import social.aloha.core.ui.RichTextColors
import social.aloha.core.ui.StatusRowCache
import social.aloha.core.ui.toAnnotatedString

/** How a laid-out thread becomes what the screen draws. */
internal object ThreadPresentation {
    /** The rows of [lines], [shown] by id (the focused post with its extras); a post not stored is left out. */
    fun items(
        lines: List<ThreadLine>,
        shown: Map<String, Status>,
        rows: StatusRowCache,
        viewer: String,
    ): List<ThreadItem> = lines.mapNotNull { line ->
        if (line is ThreadLine.More) return@mapNotNull ThreadItem.More(line.parentId, line.count, line.depth)
        shown[line.statusId]?.let {
            val depth = (line as? ThreadLine.Reply)?.depth ?: 0
            ThreadItem.Post(rows.rowFor(it, viewer, null), line is ThreadLine.Focused, depth)
        }
    }

    /** The focused post with its extras, built again only when the post or they change. */
    class Extras {
        private var last: Triple<Status, Pair<Card?, List<Reaction>?>, Status>? = null

        fun of(status: Status, card: Card?, reactions: List<Reaction>?): Status {
            last?.let { (source, extras, shown) -> if (source === status && extras == card to reactions) return shown }
            return withExtras(status, card, reactions).also { last = Triple(status, card to reactions, it) }
        }
    }

    /** The focused post with what only the thread fetches: its card, when it carries none, and its reactions. */
    fun withExtras(status: Status, card: Card?, reactions: List<Reaction>?): Status {
        val shown = status.displayed
        val extended = shown.copy(card = shown.card ?: card, reactions = reactions ?: shown.reactions)
        return if (status.reblog != null) status.copy(reblog = extended) else extended
    }

    /**
     * [reactions] as they are once the reader's reaction [name] is added, or taken back unless [add]:
     * counted, marked as theirs, and gone when nobody is left reacting with it.
     */
    fun reacted(reactions: List<Reaction>, name: String, add: Boolean, url: String? = null): List<Reaction> {
        val known = reactions.any { it.name == name }
        val changed = reactions.map { reaction ->
            if (reaction.name != name || reaction.me == add) {
                reaction
            } else {
                reaction.copy(count = reaction.count + if (add) 1 else -1, me = add)
            }
        }.filter { it.count > 0 }
        return if (add && !known) changed + Reaction(name, count = 1, me = true, url = url) else changed
    }

    /**
     * The lists worth a button: who favourited or boosted, when anyone did; reactions where served; quotes where
     * served, with their number where the server gives one, and not when it says there are none.
     */
    fun lists(shown: Status, capabilities: ServerCapabilities): Map<StatusListKind, Int?> = buildMap {
        if (shown.favouritesCount > 0) put(StatusListKind.FavouritedBy, shown.favouritesCount)
        if (shown.reblogsCount > 0) put(StatusListKind.BoostedBy, shown.reblogsCount)
        if (capabilities.quotePosts && shown.quotesCount != 0) put(StatusListKind.Quotes, shown.quotesCount)
        shown.reactions?.takeIf { it.isNotEmpty() }?.let { put(StatusListKind.Reactions, it.sumOf(Reaction::count)) }
    }

    fun versions(edits: List<StatusEdit>, colors: RichTextColors): List<EditVersion> = edits.map { edit ->
        EditVersion(
            createdAt = edit.createdAt,
            spoiler = edit.spoilerText.takeIf { it.isNotBlank() },
            body = StatusHtmlParser.parse(edit.content).toAnnotatedString(colors),
            media = edit.mediaAttachments.map { it.description?.takeIf(String::isNotBlank) },
        )
    }
}
