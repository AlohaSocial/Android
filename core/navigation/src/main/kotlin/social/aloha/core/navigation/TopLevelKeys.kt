// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * The app's main places, in the web's order: My Feed, the feeds by kind, Activities, Direct messages and
 * Discover. A rail or drawer shows them all; a phone's bar holds five, so there Activities and Direct
 * messages open from the top of the feeds. Keys are serialisable so the back stack survives process death.
 */
@Serializable
public sealed interface TopLevelKey : NavKey

@Serializable
public data object HomeKey : TopLevelKey

@Serializable
public data object PhotosKey : TopLevelKey

@Serializable
public data object VideoKey : TopLevelKey

@Serializable
public data object ShortsKey : TopLevelKey

@Serializable
public data object NewsKey : TopLevelKey

@Serializable
public data object AudioKey : TopLevelKey

/** Activities: the mentions, favorites, boosts and follows. */
@Serializable
public data object NotificationsKey : TopLevelKey

/** Direct messages: the reader's direct conversations. */
@Serializable
public data object MessagesKey : TopLevelKey

/** Discover: people, starter packs, photos, videos and hashtags to find, under the search field. */
@Serializable
public data object DiscoverKey : TopLevelKey

@Serializable
public data object ProfileKey : TopLevelKey
