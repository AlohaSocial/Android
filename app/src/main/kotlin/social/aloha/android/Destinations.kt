// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.badgeCount
import social.aloha.core.model.FeedMode
import social.aloha.core.model.ModeChoices
import social.aloha.core.navigation.AudioKey
import social.aloha.core.navigation.DiscoverKey
import social.aloha.core.navigation.HomeKey
import social.aloha.core.navigation.MessagesKey
import social.aloha.core.navigation.NewsKey
import social.aloha.core.navigation.NotificationsKey
import social.aloha.core.navigation.PhotosKey
import social.aloha.core.navigation.ShortsKey
import social.aloha.core.navigation.TopLevelKey
import social.aloha.core.navigation.VideoKey
import social.aloha.core.ui.LocalReadingStyle

internal data class TopLevelDestination(
    val key: TopLevelKey,
    @param:StringRes val label: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

/** The modes the navigation shows: on a rail or drawer, and in a phone's bar, up to three. */
data class ModeNavigation(val wide: List<FeedMode> = ModeChoices.PHONE, val phone: List<FeedMode> = ModeChoices.PHONE)

/** What waits unread: the accounts' [notifications], and the direct [messages] of the account in use. */
data class Unread(val notifications: Int = 0, val messages: Int = 0)

/** Every main place, in the web's order: My Feed, the modes, Activities, Direct messages, Discover. */
internal fun allDestinations(modes: ModeNavigation): List<TopLevelDestination> =
    listOf(HOME) + modes.wide.map(::destinationOf) + ACTIVITIES + MESSAGES + DISCOVER

/**
 * The places of a bar, five at most, the most a Material 3 navigation bar takes: My Feed, the modes chosen for
 * its slots, and Discover. Activities and Direct messages open from the top of each feed instead ([InboxButtons]).
 */
internal fun barDestinations(modes: ModeNavigation): List<TopLevelDestination> =
    listOf(HOME) + modes.phone.map(::destinationOf) + DISCOVER

/** The navigation a window gets: its [type] and the [destinations] it shows. */
internal class Suite(val type: NavigationSuiteType, val destinations: List<TopLevelDestination>) {
    /** The destination [stack] is at: the last of those shown, so what opens over one keeps it selected. */
    fun current(stack: List<NavKey>): TopLevelKey? {
        val shown = destinations.map { it.key }
        return stack.lastOrNull { it in shown } as? TopLevelKey
    }

    operator fun contains(key: TopLevelKey): Boolean = destinations.any { it.key == key }
}

/**
 * The navigation for a window [height] tall: a rail or drawer with every place where there is room for them,
 * a rail with a bar's places where only they fit, as in a low window beside another, and else the bar.
 */
internal fun suiteFor(adaptive: WindowAdaptiveInfo, height: Dp, modes: ModeNavigation): Suite {
    val all = allDestinations(modes)
    val bar = barDestinations(modes)
    val full = suiteTypeFor(adaptive, height, all.size)
    if (!full.isBar) return Suite(full, all)
    return Suite(suiteTypeFor(adaptive, height, bar.size), bar)
}

/** Whether the back stack is at [key] itself or something opened from it, rather than at another main place over it. */
internal fun List<NavKey>.isAt(key: TopLevelKey): Boolean = lastOrNull { it is TopLevelKey } == key

/**
 * Goes to the main place [key], leaving what is open. One a phone's bar does not show lies over My Feed, so
 * a window made narrower has a way back from it.
 */
internal fun MutableList<NavKey>.switchTo(key: TopLevelKey, modes: ModeNavigation) {
    val base = if (barDestinations(modes).none { it.key == key }) listOf(HomeKey, key) else listOf(key)
    clear()
    addAll(base)
}

/** [key] tapped in the navigation: goes there, or where it is what is shown already asks it to scroll to its top. */
internal fun MutableList<NavKey>.tap(key: TopLevelKey, selected: Boolean, modes: ModeNavigation, onAgain: () -> Unit) =
    if (selected && isAt(key)) onAgain() else switchTo(key, modes)

/** Takes [key] away, and never the last screen: My Feed takes its place then. */
internal fun MutableList<NavKey>.leave(key: NavKey) {
    if (size > 1) {
        remove(key)
    } else {
        add(0, HomeKey)
        remove(key)
    }
}

private fun destinationOf(mode: FeedMode): TopLevelDestination = when (mode) {
    FeedMode.Home -> HOME

    FeedMode.Photos -> TopLevelDestination(
        PhotosKey,
        R.string.destination_photos,
        AlohaIcons.Photos,
        AlohaIcons.PhotosSelected,
    )

    FeedMode.Video -> TopLevelDestination(
        VideoKey,
        R.string.destination_video,
        AlohaIcons.Video,
        AlohaIcons.VideoSelected,
    )

    FeedMode.Shorts -> TopLevelDestination(
        ShortsKey,
        R.string.destination_shorts,
        AlohaIcons.Shorts,
        AlohaIcons.ShortsSelected,
    )

    FeedMode.News -> TopLevelDestination(NewsKey, R.string.destination_news, AlohaIcons.News, AlohaIcons.NewsSelected)

    FeedMode.Audio -> TopLevelDestination(
        AudioKey,
        R.string.destination_audio,
        AlohaIcons.Audio,
        AlohaIcons.AudioSelected,
    )
}

private val HOME = TopLevelDestination(HomeKey, R.string.destination_home, AlohaIcons.Home, AlohaIcons.HomeSelected)
private val ACTIVITIES = TopLevelDestination(
    NotificationsKey,
    R.string.destination_notifications,
    AlohaIcons.Notifications,
    AlohaIcons.NotificationsSelected,
)
private val MESSAGES = TopLevelDestination(
    MessagesKey,
    R.string.destination_messages,
    AlohaIcons.Messages,
    AlohaIcons.MessagesSelected,
)
private val DISCOVER = TopLevelDestination(
    DiscoverKey,
    R.string.destination_discover,
    AlohaIcons.Explore,
    AlohaIcons.ExploreSelected,
)

/** What waits unread on its destination; nothing on the others, with nothing unread, or with the badge turned off. */
@Composable
internal fun DestinationBadge(key: TopLevelKey, unread: Unread) {
    val count = when (key) {
        NotificationsKey -> unread.notifications
        MessagesKey -> unread.messages
        else -> 0
    }
    if (count > 0 && LocalReadingStyle.current.unreadBadge) Badge { Text(badgeCount(count)) }
}

/**
 * Activities and Direct messages at the top of a feed, each with what waits unread, where the navigation has no
 * room for them.
 */
@Composable
internal fun InboxButtons(unread: Unread, onActivities: () -> Unit, onMessages: () -> Unit) {
    InboxButton(ACTIVITIES, unread, unread.notifications, R.plurals.inbox_activities_unread, onActivities)
    InboxButton(MESSAGES, unread, unread.messages, R.plurals.inbox_messages_unread, onMessages)
}

@Composable
private fun InboxButton(
    place: TopLevelDestination,
    unread: Unread,
    count: Int,
    @PluralsRes counted: Int,
    onOpen: () -> Unit,
) {
    val name = stringResource(place.label)
    val shown = count > 0 && LocalReadingStyle.current.unreadBadge
    Box {
        IconButton(onClick = onOpen) {
            Icon(place.icon, if (shown) pluralStringResource(counted, count, count) else name)
        }
        // over the button rather than in it, whose round shape would cut it off, and no larger than leaves the
        // icon to be seen; the button's name says the number too
        val density = LocalDensity.current
        val capped = Density(density.density, density.fontScale.coerceAtMost(BADGE_FONT_SCALE))
        Box(Modifier.align(Alignment.TopEnd).padding(BADGE_INSET).clearAndSetSemantics {}) {
            CompositionLocalProvider(LocalDensity provides capped) { DestinationBadge(place.key, unread) }
        }
    }
}

private val BADGE_INSET = 6.dp
private const val BADGE_FONT_SCALE = 1.3f
