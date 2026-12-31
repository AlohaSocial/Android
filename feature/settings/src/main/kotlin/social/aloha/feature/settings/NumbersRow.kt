// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.ServerCounts
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.ui.SwitchRow

/**
 * The numbers of the account in use: [shown] or not, the [account]'s handle where several are signed in, and
 * whether its server [failed] to take the last change, which then shows what it kept.
 */
@Immutable
internal data class NumbersState(val shown: Boolean = false, val account: String? = null, val failed: Boolean = false)

@HiltViewModel
internal class NumbersSettingViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val counts: ServerCounts,
) : ViewModel() {
    // the account whose server refused the last change
    private val refused = MutableStateFlow<String?>(null)
    private var changes = 0

    val state: StateFlow<NumbersState> =
        combine(counts.shown, accounts.activeAccount, accounts.accounts, refused) { shown, active, all, refusedBy ->
            NumbersState(
                shown = shown,
                account = active?.takeIf { all.size > 1 }?.qualifiedHandle,
                failed = active != null && active.id == refusedBy,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MILLIS), NumbersState())

    fun choose(show: Boolean) {
        val asked = ++changes
        refused.value = null
        viewModelScope.launch {
            val account = accounts.activeAccount.filterNotNull().first()
            // only the latest choice's answer is shown
            if (!counts.choose(account, show) && asked == changes) refused.value = account.id
        }
    }

    private companion object {
        const val STOP_MILLIS = 5_000L
    }
}

/** *Show the numbers* for the account in use, named where there are several, with any refusal of its server. */
@Composable
internal fun NumbersRow(state: NumbersState, onChoose: (Boolean) -> Unit) {
    val summary = stringResource(R.string.reading_counts_summary)
    SwitchRow(
        stringResource(R.string.reading_counts),
        state.shown,
        onChoose,
        state.account?.let { summary + " " + stringResource(R.string.reading_counts_account, it) } ?: summary,
    )
    if (state.failed) {
        Text(
            stringResource(R.string.reading_counts_failed),
            Modifier
                .padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.xs)
                .semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}
