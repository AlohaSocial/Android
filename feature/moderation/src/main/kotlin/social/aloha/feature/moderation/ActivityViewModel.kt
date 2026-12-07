// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.moderation

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.moderation.AdminMetrics
import social.aloha.core.model.ServerActivity

/** The server's activity once it arrived, null until then; [failed] when it could not be read. */
@Immutable
internal data class ActivityState(val activity: ServerActivity? = null, val failed: Boolean = false)

/** The server's activity for [readerId], its administrator, read when the tab is first shown. */
@HiltViewModel(assistedFactory = ActivityViewModel.Factory::class)
internal class ActivityViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val metrics: AdminMetrics,
    private val clock: Clock,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): ActivityViewModel
    }

    private val current = MutableStateFlow(ActivityState())
    val state: StateFlow<ActivityState> = current.asStateFlow()

    init {
        load()
    }

    fun load() {
        current.value = ActivityState()
        viewModelScope.launch {
            val reader = accounts.byId(readerId) ?: return@launch
            val activity = metrics.activity(reader, clock.instant())
            current.value = ActivityState(activity, failed = activity == null)
        }
    }
}
