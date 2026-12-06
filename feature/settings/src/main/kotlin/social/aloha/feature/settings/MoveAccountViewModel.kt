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
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.nextcloud.AccountMove
import social.aloha.core.model.MoveInCandidate
import social.aloha.core.model.MoveStatus
import social.aloha.core.model.SignedInAccount

/** What came of the reader's last request on the move page. */
internal enum class MoveNotice { AliasFailed, NotFound, Queued, AlreadyRunning, Failed }

@Immutable
internal data class MoveAccountUiState(
    val status: PageStatus = PageStatus.Loading,
    val move: MoveStatus = MoveStatus(),
    val handle: String = "",
    /** The reader's other accounts the server knows of; null when they could not be read. */
    val aliases: List<String>? = null,
    val candidate: MoveInCandidate? = null,
    val busy: Boolean = false,
    val notice: MoveNotice? = null,
    /** The server's own migration page, where what needs the password is done. */
    val webPage: String = "",
)

/** What the move page asks for. */
internal interface MoveAccountActions {
    fun onAddAlias(alias: String)

    fun onRemoveAlias(alias: String)

    /** Looks up the account at [handle] elsewhere, to show what moving here would copy. */
    fun onLookUp(handle: String)

    fun onMoveIn(follows: Boolean, posts: Boolean)

    fun onRetry()

    fun onNoticeShown()
}

/** [readerId]'s account moving here from elsewhere, and where it stands if it moved away. */
@HiltViewModel(assistedFactory = MoveAccountViewModel.Factory::class)
internal class MoveAccountViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val move: AccountMove,
) : ViewModel(),
    MoveAccountActions {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): MoveAccountViewModel
    }

    private val state = MutableStateFlow(MoveAccountUiState())
    val uiState: StateFlow<MoveAccountUiState> = state.asStateFlow()

    init {
        load()
    }

    override fun onRetry() = load()

    override fun onNoticeShown() = state.update { it.copy(notice = null) }

    override fun onAddAlias(alias: String) = aliases { move.addAlias(it, alias.trim().removePrefix("@")) }

    override fun onRemoveAlias(alias: String) = aliases { move.removeAlias(it, alias) }

    override fun onLookUp(handle: String) = busy { account ->
        when (val answer = move.inspect(account, handle.trim())) {
            is Answer.Got -> state.update { it.copy(candidate = answer.value) }
            is Answer.Missed -> state.update { it.copy(candidate = null, notice = MoveNotice.NotFound) }
        }
    }

    override fun onMoveIn(follows: Boolean, posts: Boolean) {
        val candidate = state.value.candidate ?: return
        busy { account ->
            val notice = when (val answer = move.moveIn(account, candidate.acct, follows, posts)) {
                is Answer.Got -> MoveNotice.Queued

                is Answer.Missed ->
                    if (answer.error.refusal?.code == IMPORT_RUNNING) MoveNotice.AlreadyRunning else MoveNotice.Failed
            }
            state.update { it.copy(notice = notice, candidate = candidate.takeUnless { notice == MoveNotice.Queued }) }
            if (notice == MoveNotice.Queued) refreshAliases(account)
        }
    }

    private fun aliases(change: suspend (SignedInAccount) -> Answer<List<String>>) = busy { account ->
        when (val answer = change(account)) {
            is Answer.Got -> state.update { it.copy(aliases = answer.value) }
            is Answer.Missed -> state.update { it.copy(notice = MoveNotice.AliasFailed) }
        }
    }

    private suspend fun refreshAliases(account: SignedInAccount) {
        (move.aliases(account) as? Answer.Got)?.let { got -> state.update { it.copy(aliases = got.value) } }
    }

    private fun busy(work: suspend (SignedInAccount) -> Unit) {
        if (state.value.busy) return
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                accounts.byId(readerId)?.let { work(it) }
            } finally {
                state.update { it.copy(busy = false) }
            }
        }
    }

    private fun load() {
        state.update { it.copy(status = PageStatus.Loading) }
        viewModelScope.launch {
            val account = accounts.byId(readerId)
            if (account == null || !account.nextcloudConnected) {
                state.update {
                    it.copy(
                        status = if (account ==
                            null
                        ) {
                            PageStatus.Failed
                        } else {
                            PageStatus.NeedsConnection
                        },
                    )
                }
                return@launch
            }
            val announcement = async { move.announcement(account) }
            val aliases = async { move.aliases(account) }
            val status = move.status(account)
            if (status !is Answer.Got) {
                state.update { it.copy(status = PageStatus.Failed) }
                return@launch
            }
            state.update {
                it.copy(
                    status = PageStatus.Ready,
                    move = status.value,
                    handle = (announcement.await() as? Answer.Got)?.value?.handle ?: account.qualifiedHandle,
                    aliases = (aliases.await() as? Answer.Got)?.value,
                    webPage = account.apiBase.trimEnd('/') + "/migration",
                )
            }
        }
    }
}

private const val IMPORT_RUNNING = "import-running"
