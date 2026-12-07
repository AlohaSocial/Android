// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.timeline

import androidx.compose.runtime.Immutable
import java.time.Instant
import kotlinx.coroutines.flow.StateFlow
import social.aloha.core.data.Trouble
import social.aloha.core.data.timeline.Toggle
import social.aloha.core.model.FeedMode
import social.aloha.core.model.ServerCapabilities
import social.aloha.core.model.SwipeAction
import social.aloha.core.model.TimelineSource
import social.aloha.core.ui.RichTextColors
import social.aloha.core.ui.SeenBy
import social.aloha.core.ui.StatusRowUi

/** What a timeline screen reads: home, from the source chosen for it, or one hashtag's public posts. */
public sealed interface TimelineFeed {
    /** The mode the timeline is read in, which is part of its cache key. */
    public val mode: FeedMode get() = FeedMode.Home

    public data object Home : TimelineFeed

    /** A media mode's timeline, from the source chosen for that mode. */
    public data class Mode(override val mode: FeedMode) : TimelineFeed

    /** A hashtag's posts; with [accountId], only that account's, the account known as [handle]. */
    public data class Tag(val name: String, val accountId: String? = null, val handle: String? = null) : TimelineFeed

    /** One of the reader's lists, by its [id], called [title]. */
    public data class List(val id: String, val title: String) : TimelineFeed

    /** The posts of [source], such as a place's, under its [title], read as [readerId]. */
    public data class Titled(val source: TimelineSource, val title: String, val readerId: String) : TimelineFeed

    /** One of the feeds the reader pinned to Home, a page of Home's pager. */
    public data class Pinned(val source: TimelineSource) : TimelineFeed
}

/**
 * Where the home screen's posts can come from: the people followed, this server, or everyone it knows;
 * the last two only where the server serves them (mastodon.social, for one, disables both).
 */
internal fun homeSources(capabilities: ServerCapabilities): List<TimelineSource> = buildList {
    add(TimelineSource.Home)
    if (capabilities.localFeed) add(TimelineSource.Local)
    if (capabilities.federatedFeed) add(TimelineSource.Federated)
}

@Immutable
internal sealed interface TimelineItem {
    val key: String

    /** Whether this item shows the row [rowId], so a position saved at that row finds it. */
    fun shows(rowId: String): Boolean = key == rowId

    /** [seenBy]: where every account shows together, the reader's accounts that see it, the one it acts as first. */
    data class Post(val row: StatusRowUi, val seenBy: List<SeenBy> = emptyList()) : TimelineItem {
        override val key: String get() = row.rowId
    }

    data class Gap(val id: String, val loading: Boolean) : TimelineItem {
        override val key: String get() = id
    }

    /** Boosts in a row on Home, folded into one row of cards; it takes its first post's key. */
    data class Boosts(val rows: List<StatusRowUi>) : TimelineItem {
        override val key: String get() = rows.first().rowId

        override fun shows(rowId: String): Boolean = rows.any { it.rowId == rowId }
    }

    /** The line above the newest post of the previous visit: the posts above it are new since. */
    data object CaughtUp : TimelineItem {
        override val key: String get() = "caught-up"
    }
}

/**
 * What the home screen shows. [pending] posts arrived while the person was reading and wait behind the
 * pill, so the list never moves under them. [restoreTo] and [scrollToTop] are requests the screen
 * carries out once and reports back.
 */
@Immutable
internal data class TimelineUiState(
    val source: TimelineSource = TimelineSource.Home,
    val sources: List<TimelineSource> = listOf(TimelineSource.Home),
    val items: List<TimelineItem> = emptyList(),
    val loadedOnce: Boolean = false,
    val refreshing: Boolean = false,
    val pending: Int = 0,
    /** Who posted what waits behind the pill, newest first, a few at most. */
    val pendingAvatars: List<String?> = emptyList(),
    val trouble: Trouble? = null,
    val loadingOlder: Boolean = false,
    val reachedEnd: Boolean = false,
    /** A media mode the server cannot narrow: the device filters, so pages may be sparse. */
    val sparse: Boolean = false,
    /** Photos can be a grid or a feed; null for a timeline that is always a list. */
    val grid: Boolean? = null,
    /** Video's cards, with how far the reader got in each by post; null for a timeline of rows. */
    val watched: Map<String, Double>? = null,
    /** Whether the reader's server keeps collections. */
    val hasCollections: Boolean = false,
    val showBoosts: Boolean = true,
    val showReplies: Boolean = true,
    val now: Instant = Instant.EPOCH,
    val restoreTo: Restore? = null,
    val scrollToTop: Boolean = false,
    val actionFailed: Boolean = false,
    val swipeTowardsEnd: SwipeAction = SwipeAction.None,
    val swipeTowardsStart: SwipeAction = SwipeAction.None,
) {
    @Immutable
    data class Restore(val index: Int, val offset: Int)
}

/** What the screen can ask for beyond a row's own actions. */
internal interface TimelineScreenActions {
    fun onRefresh()
    fun onRevealPending()

    /** The caught-up line was tapped: back to the newest posts. */
    fun onCaughtUp()
    fun onScrolledToTop()
    fun onRestored()
    fun onSource(source: TimelineSource)
    fun onShowBoosts(show: Boolean)
    fun onShowReplies(show: Boolean)
    fun onGrid(grid: Boolean)
    fun onScrolled(rowId: String, offset: Int)
    fun onNearEnd()

    /** Fills a gap from the post above it, or, [fromBelow], from the post under it upwards. */
    fun onFillGap(gapId: String, fromBelow: Boolean = false)

    /** The boosts folded under [key] go back into the list as posts. */
    fun onExpandBoosts(key: String)

    /** A swipe that changes the post; a reply opens the post instead, which the screen does. */
    fun onSwipe(row: StatusRowUi, action: SwipeAction)
}

/** What a timeline screen reads and asks of the model behind it, one account's timeline or every account's. */
internal interface TimelineModel : TimelineScreenActions {
    val uiState: StateFlow<TimelineUiState>

    /** Rows are rendered with the theme's colours, which only the screen knows. */
    fun onColors(value: RichTextColors)

    /** The screen came into view or left it. */
    fun onShown(isShown: Boolean)

    fun onActionFailureShown()

    fun onToggle(statusId: String, toggle: Toggle)

    fun onVote(statusId: String, choices: List<Int>)

    fun onDelete(statusId: String)
}
