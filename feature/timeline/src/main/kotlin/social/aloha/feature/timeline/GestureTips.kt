// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.timeline

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import social.aloha.core.datastore.AppPreferences
import social.aloha.core.designsystem.AlohaIcons
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.model.SwipeAction

/** A gesture the timeline answers to, told once until put away. */
internal enum class GestureTip(val text: Int) {
    LongPress(R.string.tip_long_press),
    Swipe(R.string.tip_swipe),
    ;

    val nudge: String get() = "tip_${name.lowercase()}"
}

/** The tip to show, of those not put away: swiping only once a swipe does something. */
internal fun nextTip(silenced: Set<String>, swipes: Boolean): GestureTip? =
    GestureTip.entries.firstOrNull { it.nudge !in silenced && (it != GestureTip.Swipe || swipes) }

@HiltViewModel
internal class GestureTipsViewModel @Inject constructor(private val preferences: AppPreferences) : ViewModel() {
    val tip: StateFlow<GestureTip?> = combine(
        preferences.silencedNudges,
        preferences.swipeTowardsEnd,
        preferences.swipeTowardsStart,
    ) { silenced, end, start -> nextTip(silenced, end != SwipeAction.None || start != SwipeAction.None) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MILLIS), null)

    fun onDismiss(tip: GestureTip) {
        viewModelScope.launch { preferences.silenceNudge(tip.nudge) }
    }
}

/** One gesture tip above the timeline, each shown until put away and then never again. */
@Composable
public fun GestureTips(modifier: Modifier = Modifier) {
    val viewModel = hiltViewModel<GestureTipsViewModel>()
    val tip by viewModel.tip.collectAsStateWithLifecycle()
    val shown = tip ?: return
    OutlinedCard(modifier.fillMaxWidth().padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.xs)) {
        ListItem(
            leadingContent = { Icon(AlohaIcons.Tip, contentDescription = null) },
            trailingContent = {
                IconButton(onClick = { viewModel.onDismiss(shown) }) {
                    Icon(AlohaIcons.Close, stringResource(R.string.tip_dismiss))
                }
            },
        ) { Text(stringResource(shown.text)) }
    }
}

private const val STOP_MILLIS = 5_000L
