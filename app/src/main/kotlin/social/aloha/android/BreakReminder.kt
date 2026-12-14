// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.di.ApplicationScope
import social.aloha.core.data.wellbeing.BreakReminderSetting
import social.aloha.core.datastore.BreakReminderPreferences
import social.aloha.core.model.BreakReminderClock

/**
 * When to suggest a break: after the limit the reader chose for the active account
 * ([BreakReminderSetting]: 30 minutes until they choose, never where it is 0) of continuous use; a new
 * limit applies at once to the time already counted. Time counts while a signed-in account's shell is in
 * sight, resumed and unlocked ([inSight]); ten minutes away in one go start the count again, also across launches, as
 * [BreakReminderClock] keeps it. While the reminder is due the count is held, and dismissing it
 * ([dismiss]) starts a fresh one. Nothing is shown, sounded or sent while the app is away.
 */
@Singleton
class BreakReminder internal constructor(
    limitMinutes: Flow<Int?>,
    locked: Flow<Boolean?>,
    private val store: BreakReminderPreferences,
    private val clock: Clock,
    scope: CoroutineScope,
) {
    @Inject constructor(
        accounts: AccountRepository,
        setting: BreakReminderSetting,
        lock: AppLock,
        store: BreakReminderPreferences,
        clock: Clock,
        @ApplicationScope scope: CoroutineScope,
    ) : this(accounts.limitMinutes(setting), lock.locked, store, clock, scope) {
        // the server's value read on launch and on each switch of account; Settings reads it again
        scope.launch {
            accounts.activeAccount.filterNotNull().distinctUntilChangedBy { it.id }.collect { setting.refresh(it) }
        }
    }

    private val shells = MutableStateFlow(0)
    private val dismissals = MutableStateFlow(0)
    private val due = MutableStateFlow<Int?>(null)

    /** The limit in minutes, which the reminder names, while it is due and in sight; null otherwise. */
    val reminder: StateFlow<Int?> = due.asStateFlow()

    init {
        scope.launch {
            val timer = BreakReminderClock(clock::instant, store.read())
            var handled = 0
            combine(
                shells.map { it > 0 },
                locked.map { it == false },
                limitMinutes,
                dismissals,
            ) { shown, unlocked, minutes, dismissed ->
                // without an account there is no limit to count towards
                Tick(visible = shown && unlocked && minutes != null, minutes = minutes, dismissals = dismissed)
            }
                .distinctUntilChanged()
                .collectLatest { tick ->
                    if (tick.dismissals != handled) {
                        handled = tick.dismissals
                        timer.restart()
                    }
                    follow(timer, tick)
                }
        }
    }

    /**
     * A signed-in shell came into sight ([on]), resumed with an account showing, or went out of it. Each
     * window counts on its own; the time counts while any is in sight.
     */
    fun inSight(on: Boolean) {
        shells.update { if (on) it + 1 else (it - 1).coerceAtLeast(0) }
    }

    /** The reader chose to keep scrolling: the reminder closes and the count starts afresh. */
    fun dismiss() {
        due.value = null
        dismissals.update { it + 1 }
    }

    private suspend fun follow(timer: BreakReminderClock, tick: Tick) {
        val minutes = tick.minutes
        if (!tick.visible || minutes == null) {
            timer.background()
            due.value = null
            store.write(timer.record())
        } else {
            timer.foreground()
            count(timer, minutes)
        }
    }

    /** Counts in sight until the reminder is due, keeping the count as it goes. */
    private suspend fun count(timer: BreakReminderClock, minutes: Int) {
        var left = timer.untilDue(minutes)
        while (left != null && !left.isZero) {
            timer.hold(false)
            due.value = null
            delay(minOf(left, SAVE_EVERY).toMillis())
            // kept as it goes, so a process that ends in sight loses at most a minute
            store.write(timer.record())
            left = timer.untilDue(minutes)
        }
        // due, and held while it shows; or turned off by the server, and nothing counts towards it
        timer.hold(true)
        store.write(timer.record())
        due.value = minutes.takeIf { left != null }
    }

    private data class Tick(val visible: Boolean, val minutes: Int?, val dismissals: Int)

    private companion object {
        val SAVE_EVERY: Duration = Duration.ofMinutes(1)
    }
}

/** The active account's break reminder limit in minutes as it changes; null without an account. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun AccountRepository.limitMinutes(setting: BreakReminderSetting): Flow<Int?> =
    activeAccount.map { it?.id }.distinctUntilChanged().flatMapLatest { id ->
        id?.let(setting::minutes) ?: flowOf(null)
    }

/** The break reminder as one signed-in shell sees it. */
@HiltViewModel
class BreakReminderViewModel @Inject constructor(private val reminder: BreakReminder) : ViewModel() {
    /** The limit in minutes while the reminder is due; null otherwise. */
    val due: StateFlow<Int?> = reminder.reminder

    fun inSight(on: Boolean) = reminder.inSight(on)

    fun dismiss() = reminder.dismiss()
}
