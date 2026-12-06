// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import androidx.window.core.layout.WindowSizeClass
import social.aloha.core.navigation.AudioKey
import social.aloha.core.navigation.HomeKey
import social.aloha.core.navigation.ListKey
import social.aloha.core.navigation.NewsKey
import social.aloha.core.navigation.PhotosKey
import social.aloha.core.navigation.ShortsKey
import social.aloha.core.navigation.TagKey
import social.aloha.core.navigation.VideoKey
import social.aloha.core.ui.StatusNavigation
import social.aloha.feature.explore.ContextColumn
import social.aloha.feature.explore.ContextLinks

/** The context column beside a feed, [current] being the destination shown, once the window is extra wide. */
@Composable
internal fun ContextBeside(readerId: String, current: NavKey?, navigation: StatusNavigation, push: (NavKey) -> Unit) {
    val wide = currentWindowAdaptiveInfoV2().windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXTRA_LARGE_LOWER_BOUND)
    if (!wide || current !in FEEDS) return
    ContextColumn(
        readerId,
        ContextLinks(
            onTag = { push(TagKey(readerId, it)) },
            onProfile = { navigation.openProfile(it, null) },
            onList = { id, title -> push(ListKey(readerId, id, title)) },
        ),
    )
}

private val FEEDS = setOf(HomeKey, PhotosKey, VideoKey, ShortsKey, NewsKey, AudioKey)
