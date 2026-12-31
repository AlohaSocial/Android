// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.explore

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import social.aloha.core.data.explore.TrendingPhotos
import social.aloha.core.model.Status
import social.aloha.core.ui.LocalReselections
import social.aloha.core.ui.PostSquare
import social.aloha.core.ui.PostSquareSize
import social.aloha.core.ui.rememberReducedMotion

/** Trending photos as squares: those here, then those only on other servers. */
@Composable
internal fun PhotosTab(photos: TrendingPhotos, onOpen: (statusId: String) -> Unit) {
    if (photos.isEmpty) return Empty(R.string.explore_photos_none)
    Squares {
        items(photos.here, key = { "here:${it.id}" }) { PostSquare(it, onOpen) }
        if (photos.elsewhere.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "elsewhere") { SectionTitle(R.string.explore_elsewhere) }
            items(photos.elsewhere, key = { "elsewhere:${it.id}" }) { PostSquare(it, onOpen) }
        }
    }
}

/** Trending videos as squares, each opening its watch page. */
@Composable
internal fun VideosTab(videos: List<Status>, onOpen: (statusId: String) -> Unit) {
    if (videos.isEmpty()) return Empty(R.string.explore_videos_none)
    Squares { items(videos, key = { it.id }) { PostSquare(it, onOpen) } }
}

/** A grid of squares; a tap on the destination already shown scrolls it back to the top. */
@Composable
private fun Squares(content: LazyGridScope.() -> Unit) {
    val grid = rememberLazyGridState()
    val reduced by rememberUpdatedState(rememberReducedMotion())
    val reselections = LocalReselections.current
    LaunchedEffect(reselections, grid) {
        reselections.collect { if (reduced) grid.scrollToItem(0) else grid.animateScrollToItem(0) }
    }
    LazyVerticalGrid(GridCells.Adaptive(PostSquareSize), Modifier.fillMaxSize(), grid, content = content)
}
