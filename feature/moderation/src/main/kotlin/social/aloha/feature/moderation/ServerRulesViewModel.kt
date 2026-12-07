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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.moderation.ServerRules
import social.aloha.core.model.ServerRule
import social.aloha.core.model.ServerRuleList
import social.aloha.core.network.endpoints.AdminRuleEndpoints.Severity

/** Each shown list once it arrived, null until then; [failed] lists could not be loaded. */
@Immutable
internal data class ServerRulesState(
    val rules: Map<ServerRuleList, List<ServerRule>> = emptyMap(),
    val failed: Set<ServerRuleList> = emptySet(),
    val refused: Boolean = false,
)

/** The [lists] of servers and addresses [readerId] may keep, read and changed. */
@HiltViewModel(assistedFactory = ServerRulesViewModel.Factory::class)
internal class ServerRulesViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    @Assisted private val lists: List<ServerRuleList>,
    private val accounts: AccountRepository,
    private val rules: ServerRules,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String, lists: List<ServerRuleList>): ServerRulesViewModel
    }

    private val current = MutableStateFlow(ServerRulesState())
    val state: StateFlow<ServerRulesState> = current.asStateFlow()
    private val loads = mutableMapOf<ServerRuleList, Job>()

    init {
        lists.forEach(::load)
    }

    fun add(list: ServerRuleList, value: String, severity: Severity) {
        viewModelScope.launch {
            val reader = accounts.byId(readerId) ?: return@launch
            if (rules.add(reader, list, value.trim(), severity) is Answer.Got) {
                load(list)
            } else {
                current.update { it.copy(refused = true) }
            }
        }
    }

    /**
     * The entry leaves the list at once, and a reading of the list still on its way is dropped and done
     * again once the entry is gone; when the server refused, the list is read again too.
     */
    fun remove(list: ServerRuleList, rule: ServerRule) {
        if (current.value.rules[list] == null) return
        val interrupted = loads.remove(list)?.takeIf { it.isActive }?.also { it.cancel() } != null
        current.update { state ->
            state.copy(rules = state.rules + (list to state.rules[list].orEmpty() - rule))
        }
        viewModelScope.launch {
            val reader = accounts.byId(readerId)
            if (reader == null || rules.remove(reader, list, rule.id) !is Answer.Got) {
                current.update { it.copy(refused = true) }
                load(list)
            } else if (interrupted) {
                load(list)
            }
        }
    }

    fun onRefusalShown() = current.update { it.copy(refused = false) }

    /** Reads [list], in place of a reading of it still on its way. */
    private fun load(list: ServerRuleList) {
        loads.remove(list)?.cancel()
        loads[list] = viewModelScope.launch {
            val reader = accounts.byId(readerId) ?: return@launch
            when (val answer = rules.all(reader, list)) {
                is Answer.Got -> current.update {
                    it.copy(rules = it.rules + (list to answer.value), failed = it.failed - list)
                }

                is Answer.Missed -> current.update { it.copy(failed = it.failed + list) }
            }
        }
    }
}
