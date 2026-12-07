// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.bluesky.ModerationLists
import social.aloha.core.model.ModerationList
import social.aloha.core.network.ApiError

@Immutable
internal data class ModerationListsUiState(
    val status: PageStatus = PageStatus.Loading,
    val lists: List<ModerationList> = emptyList(),
    val working: Boolean = false,
    /** Why a list could not be subscribed to, in the server's words, or empty for a failure without any. */
    val refused: String? = null,
)

/** What the shared moderation lists page asks for. */
internal interface ModerationListsActions {
    fun onSubscribe(url: String, block: Boolean)

    fun onUnsubscribe(uri: String)

    fun onRetry()

    fun onRefusalShown()
}

/**
 * The shared Bluesky lists whose accounts the reader mutes or blocks, which their server keeps in step
 * with the list.
 */
@HiltViewModel(assistedFactory = ModerationListsViewModel.Factory::class)
internal class ModerationListsViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val moderation: ModerationLists,
) : ViewModel(),
    ModerationListsActions {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): ModerationListsViewModel
    }

    private val state = MutableStateFlow(ModerationListsUiState())
    val uiState: StateFlow<ModerationListsUiState> = state.asStateFlow()

    init {
        load()
    }

    override fun onRetry() = load()

    override fun onSubscribe(url: String, block: Boolean) {
        val address = url.trim().takeIf { it.isNotEmpty() } ?: return
        work {
            val reader = accounts.byId(readerId) ?: return@work
            when (val answer = moderation.subscribe(reader, address, block)) {
                is Answer.Got -> answer.value?.let { added ->
                    state.update { it.copy(lists = listOf(added) + it.lists.filterNot { l -> l.uri == added.uri }) }
                }

                is Answer.Missed -> state.update {
                    it.copy(refused = (answer.error as? ApiError.Unprocessable)?.message.orEmpty())
                }
            }
        }
    }

    override fun onUnsubscribe(uri: String) = work {
        val reader = accounts.byId(readerId) ?: return@work
        when (val answer = moderation.unsubscribe(reader, uri)) {
            is Answer.Got -> state.update { it.copy(lists = answer.value) }
            is Answer.Missed -> state.update { it.copy(refused = "") }
        }
    }

    override fun onRefusalShown() = state.update { it.copy(refused = null) }

    private fun work(block: suspend () -> Unit) {
        state.update { it.copy(working = true) }
        viewModelScope.launch {
            block()
            state.update { it.copy(working = false) }
        }
    }

    private fun load() {
        state.update { it.copy(status = PageStatus.Loading) }
        viewModelScope.launch {
            val reader = accounts.byId(readerId)
            if (reader == null || !reader.nextcloudConnected) {
                state.update { it.copy(status = if (reader == null) PageStatus.Failed else PageStatus.NeedsConnection) }
                return@launch
            }
            when (val answer = moderation.list(reader)) {
                is Answer.Got -> state.update { it.copy(status = PageStatus.Ready, lists = answer.value) }
                is Answer.Missed -> state.update { it.copy(status = statusOf(answer.error)) }
            }
        }
    }
}
