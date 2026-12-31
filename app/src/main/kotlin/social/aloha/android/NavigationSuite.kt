// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass

/**
 * The navigation for a window [height] tall: the full drawer with labels from large widths, where the panes keep
 * their room beside it; below, Material's choice, but the bar where a rail could not hold its [railItems].
 */
internal fun suiteTypeFor(adaptive: WindowAdaptiveInfo, height: Dp, railItems: Int): NavigationSuiteType {
    if (adaptive.windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND)) {
        return NavigationSuiteType.NavigationDrawer
    }
    val type = NavigationSuiteScaffoldDefaults.navigationSuiteType(adaptive)
    val rail = type != NavigationSuiteType.None && suiteInsetsSide(type) == WindowInsetsSides.Start
    return if (rail && !railFits(railItems, height)) NavigationSuiteType.NavigationBar else type
}

/** Whether a rail of [items] destinations, which does not scroll, fits a window [height] tall. */
internal fun railFits(items: Int, height: Dp): Boolean = height >= RAIL_ITEM * items + RAIL_ROOM

/** Whether this lies along the bottom rather than the side. */
internal val NavigationSuiteType.isBar: Boolean get() = suiteInsetsSide(this) == WindowInsetsSides.Bottom

/** The system bar edge [type] takes up: the bottom for a bar, the start for a rail or drawer. */
@Composable
internal fun suiteInsets(type: NavigationSuiteType): WindowInsets =
    if (type == NavigationSuiteType.None) WindowInsets(0) else WindowInsets.systemBars.only(suiteInsetsSide(type))

private fun suiteInsetsSide(type: NavigationSuiteType): WindowInsetsSides = when (type) {
    NavigationSuiteType.NavigationBar,
    NavigationSuiteType.ShortNavigationBarCompact,
    NavigationSuiteType.ShortNavigationBarMedium,
    -> WindowInsetsSides.Bottom

    else -> WindowInsetsSides.Start
}

/**
 * A destination's [label] on one line, as large as the reader's font size within its item allows but never smaller
 * than at 100 %, and cut short with an ellipsis only where even that does not fit. Below 100 % it keeps the size the
 * reader chose.
 */
@Composable
internal fun DestinationLabel(label: String) {
    val size = LocalTextStyle.current.fontSize
    val smallest = size / maxOf(LocalDensity.current.fontScale, 1f)
    Text(
        label,
        modifier = Modifier.padding(horizontal = LABEL_GAP),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = size),
    )
}

private val LABEL_GAP = 4.dp
private val RAIL_ITEM = 64.dp
private val RAIL_ROOM = 64.dp
