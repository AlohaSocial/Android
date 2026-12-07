// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.conversations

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
import social.aloha.core.data.compose.ComposeRepository
import social.aloha.core.data.nextcloud.TalkCalls
import social.aloha.core.model.Conversation
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.TalkCapabilities
import social.aloha.core.model.Visibility
import social.aloha.core.network.endpoints.StatusPost

/** Whether calls can start; [joinUrl] once one did and its link went out, to be opened; [failed] when not. */
@Immutable
internal data class TalkCallUiState(
    val available: Boolean = false,
    val calling: Boolean = false,
    val joinUrl: String? = null,
    val failed: Boolean = false,
)

/**
 * Starts a Nextcloud Talk call from a direct conversation, where the connected Nextcloud's Talk allows it:
 * a public room named after everybody in it, whose link goes to them all as a direct message.
 */
@HiltViewModel(assistedFactory = TalkCallViewModel.Factory::class)
internal class TalkCallViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val talkCalls: TalkCalls,
    private val compose: ComposeRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): TalkCallViewModel
    }

    private val state = MutableStateFlow(TalkCallUiState())
    val uiState: StateFlow<TalkCallUiState> = state.asStateFlow()

    private var reader: SignedInAccount? = null
    private var talk: TalkCapabilities? = null

    init {
        viewModelScope.launch {
            val account = accounts.byId(readerId)?.takeIf { it.nextcloudConnected } ?: return@launch
            reader = account
            talk = talkCalls.capabilities(account)?.takeIf { it.canStartCalls }
            state.update { it.copy(available = talk != null) }
        }
    }

    /** Makes the room and sends its link into [conversation], [message] holding `%1$s` for the link. */
    fun onCall(conversation: Conversation, message: String) {
        val account = reader ?: return
        val capabilities = talk ?: return
        state.update { it.copy(calling = true, failed = false) }
        viewModelScope.launch {
            val name = (conversation.accounts.map { it.bestDisplayName } + account.displayName).joinToString(", ")
            val url = (talkCalls.start(account, capabilities, name) as? Answer.Got)?.value
            val posted = url != null && compose.post(account, linkPost(conversation, message.format(url))) is Answer.Got
            state.update { it.copy(calling = false, joinUrl = url.takeIf { posted }, failed = !posted) }
        }
    }

    fun onOpened() {
        state.update { it.copy(joinUrl = null) }
    }

    fun onFailureShown() {
        state.update { it.copy(failed = false) }
    }

    private fun linkPost(conversation: Conversation, text: String) = StatusPost(
        text = (conversation.accounts.map { "@${it.acct}" } + text).joinToString(" "),
        visibility = Visibility.Direct,
        inReplyToId = conversation.lastStatus?.id,
    )
}
