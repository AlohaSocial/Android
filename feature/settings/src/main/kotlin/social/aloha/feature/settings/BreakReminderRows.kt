// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.wellbeing.BreakReminderSetting
import social.aloha.core.designsystem.AlohaSpacing
import social.aloha.core.ui.ChoiceRows

/** The lengths offered for the break reminder, in minutes, in the order shown; 0 is off. */
internal val BREAK_REMINDER_CHOICES: List<Int> = listOf(0, 15, 30, 45, 60, 90, 120)

/** The lengths to offer when [current] is chosen: the usual ones, and [current] in its place where it is not one. */
internal fun breakReminderChoices(current: Int): List<Int> =
    if (current in BREAK_REMINDER_CHOICES) BREAK_REMINDER_CHOICES else (BREAK_REMINDER_CHOICES + current).sorted()

/**
 * The break reminder's length for the active account: [minutes] as chosen, null until read; [failed] once
 * the server refused a change, which then shows the length it kept.
 */
@Immutable
internal data class BreakReminderState(val minutes: Int? = null, val failed: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class BreakReminderSettingViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val setting: BreakReminderSetting,
) : ViewModel() {
    // a choice shown before its answer arrives, and whether the last one was refused
    private val choosing = MutableStateFlow<Int?>(null)
    private val failed = MutableStateFlow(false)
    private var changes = 0

    val state: StateFlow<BreakReminderState> = combine(
        accounts.activeAccount.filterNotNull().flatMapLatest { setting.minutes(it.id) },
        choosing,
        failed,
    ) { stored, chosen, refused -> BreakReminderState(chosen ?: stored, refused) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MILLIS), BreakReminderState())

    init {
        // the server's word, in case it changed on another device since the launch
        viewModelScope.launch { setting.refresh(accounts.activeAccount.filterNotNull().first()) }
    }

    /** Shows [minutes] at once and keeps it; a refusal returns to what was kept and says so. */
    fun choose(minutes: Int) {
        val asked = ++changes
        choosing.value = minutes
        failed.value = false
        viewModelScope.launch {
            val reader = accounts.activeAccount.filterNotNull().first()
            val taken = setting.choose(reader, minutes)
            // only the latest choice's answer is shown, so a slower earlier one cannot undo it
            if (asked != changes) return@launch
            choosing.update { null }
            if (!taken) failed.value = true
        }
    }

    private companion object {
        const val STOP_MILLIS = 5_000L
    }
}

/** The break reminder's length, one choice per row under its heading, with what it does and any refusal. */
@Composable
internal fun BreakReminderRows(state: BreakReminderState, onChoose: (Int) -> Unit) {
    val minutes = state.minutes ?: return
    val padding = Modifier.padding(horizontal = AlohaSpacing.m, vertical = AlohaSpacing.xs)
    Column {
        ChoiceRows(
            stringResource(R.string.break_reminder_setting),
            breakReminderChoices(minutes).map { it to breakReminderLabel(it) },
            minutes,
            onChoose,
        )
        Text(
            stringResource(R.string.break_reminder_setting_summary),
            padding,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.failed) {
            Text(
                stringResource(R.string.break_reminder_setting_failed),
                padding.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun breakReminderLabel(minutes: Int): String = when (minutes) {
    0 -> stringResource(R.string.break_reminder_off)
    HOUR -> stringResource(R.string.break_reminder_one_hour)
    HOUR_AND_A_HALF -> stringResource(R.string.break_reminder_hour_and_a_half)
    TWO_HOURS -> stringResource(R.string.break_reminder_two_hours)
    else -> pluralStringResource(R.plurals.break_reminder_minutes, minutes, minutes)
}

private const val HOUR = 60
private const val HOUR_AND_A_HALF = 90
private const val TWO_HOURS = 120
