// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.thread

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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.timeline.StatusInteractions
import social.aloha.core.data.timeline.StatusRepository
import social.aloha.core.model.QuoteApprovalPolicy
import social.aloha.core.model.ReplyPolicy
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.Status
import social.aloha.core.network.ApiError

/** The quote dialog the screen shows, if any. */
@Immutable
internal sealed interface QuoteAsk {
    val statusId: String

    /** Who may quote the reader's post [statusId], starting at [current]. */
    data class Policy(override val statusId: String, val current: QuoteApprovalPolicy?) : QuoteAsk

    /** Who may reply to the reader's post [statusId], starting at [current]. */
    data class Reply(override val statusId: String, val current: ReplyPolicy) : QuoteAsk

    /** Whether to detach the reader's post from [statusId], which quotes it. */
    data class Detach(override val statusId: String) : QuoteAsk
}

/** What the quote controls show: the dialog asked for, and whether the last change failed. */
@Immutable
internal data class QuoteControlsState(val asking: QuoteAsk? = null, val failed: Boolean = false)

/** Changes who may quote and reply to the reader's own posts, and detaches them from posts that quote them. */
@HiltViewModel(assistedFactory = QuoteControlsViewModel.Factory::class)
internal class QuoteControlsViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val statuses: StatusRepository,
    private val interactions: StatusInteractions,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): QuoteControlsViewModel
    }

    private val state = MutableStateFlow(QuoteControlsState())
    val uiState: StateFlow<QuoteControlsState> = state.asStateFlow()

    fun onAskPolicy(statusId: String) {
        viewModelScope.launch {
            val wire = statuses.get(readerId, statusId)?.displayed?.quoteApprovalPolicy
            val current = QuoteApprovalPolicy.entries.firstOrNull { it.wire == wire }
            state.update { it.copy(asking = QuoteAsk.Policy(statusId, current)) }
        }
    }

    fun onAskReply(statusId: String) {
        viewModelScope.launch {
            val wire = statuses.get(readerId, statusId)?.displayed?.replyPolicy
            val current = ReplyPolicy.parse(wire) ?: ReplyPolicy.Everyone
            state.update { it.copy(asking = QuoteAsk.Reply(statusId, current)) }
        }
    }

    fun onHideReply(statusId: String, hidden: Boolean) = change(statusId) { account, status ->
        interactions.hideReply(account, status, hidden)
    }

    fun onAskDetach(statusId: String) = state.update { it.copy(asking = QuoteAsk.Detach(statusId)) }

    fun onDismiss() = state.update { it.copy(asking = null) }

    fun onPolicy(statusId: String, policy: QuoteApprovalPolicy) = change(statusId) { account, status ->
        interactions.setInteractionPolicy(account, status, quote = policy)
    }

    fun onReplyPolicy(statusId: String, policy: ReplyPolicy) = change(statusId) { account, status ->
        interactions.setInteractionPolicy(account, status, reply = policy)
    }

    fun onDetach(statusId: String) = change(statusId) { account, status ->
        interactions.revokeQuote(account, status)
    }

    fun onFailureShown() = state.update { it.copy(failed = false) }

    private fun change(statusId: String, block: suspend (SignedInAccount, Status) -> ApiError?) {
        state.update { it.copy(asking = null) }
        viewModelScope.launch {
            val account = accounts.accounts.first().firstOrNull { it.id == readerId } ?: return@launch
            val status = statuses.get(readerId, statusId)?.displayed ?: return@launch
            if (block(account, status) != null) state.update { it.copy(failed = true) }
        }
    }
}
