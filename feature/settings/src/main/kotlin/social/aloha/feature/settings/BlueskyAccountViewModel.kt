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
import social.aloha.core.data.bluesky.Bluesky
import social.aloha.core.model.BlueskyAvailability
import social.aloha.core.model.BlueskyIdentity
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError

/** Something the Bluesky page tells once, in a snackbar. */
internal enum class BlueskyNotice { Failed, FollowStarted, ImportRunning }

@Immutable
internal data class BlueskyAccountUiState(
    val status: PageStatus = PageStatus.Loading,
    val availability: BlueskyAvailability = BlueskyAvailability.Unknown,
    /** None where the account is not published on Bluesky. */
    val identity: BlueskyIdentity? = null,
    val publishBlocks: Boolean = false,
    val working: Boolean = false,
    val notice: BlueskyNotice? = null,
    /** The Social settings on the web, for what only a password confirmation allows. */
    val webPage: String = "",
    /** The web page is to open now: a change the app password may not make. */
    val toWeb: Boolean = false,
)

/** What the Bluesky page asks for. */
internal interface BlueskyAccountActions {
    fun onActive(active: Boolean)

    fun onPublishBlocks(publish: Boolean)

    fun onHandle(handle: String)

    fun onClearHandle()

    fun onFollowFrom(account: String)

    fun onRetry()

    fun onNoticeShown()

    fun onWebOpened()
}

/**
 * The reader's presence on Bluesky through their server: being there at all, publishing their blocks,
 * a handle on their own domain, and following who a Bluesky account follows. Every switch shows the
 * server's answer, so a refused one goes back.
 */
@HiltViewModel(assistedFactory = BlueskyAccountViewModel.Factory::class)
internal class BlueskyAccountViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val bluesky: Bluesky,
) : ViewModel(),
    BlueskyAccountActions {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): BlueskyAccountViewModel
    }

    private val state = MutableStateFlow(BlueskyAccountUiState())
    val uiState: StateFlow<BlueskyAccountUiState> = state.asStateFlow()

    init {
        load()
    }

    override fun onRetry() = load()

    override fun onActive(active: Boolean) = change { reader ->
        bluesky.setActive(reader, active).also { answer ->
            if (answer is Answer.Got) state.update { it.copy(identity = answer.value) }
        }
    }

    override fun onPublishBlocks(publish: Boolean) = change { reader ->
        bluesky.setPublishBlocks(reader, publish).also { answer ->
            if (answer is Answer.Got) state.update { it.copy(publishBlocks = answer.value) }
        }
    }

    override fun onHandle(handle: String) {
        val wanted = handle.trim().removePrefix("@").takeIf { it.isNotEmpty() } ?: return
        change { reader ->
            when (val answer = bluesky.setHandle(reader, wanted)) {
                is Answer.Got -> answer.also { got -> state.update { it.copy(identity = got.value) } }

                is Answer.Missed -> if (answer.error is ApiError.Forbidden) {
                    state.update { it.copy(toWeb = true) }
                    Answer.Got(Unit)
                } else {
                    answer
                }
            }
        }
    }

    override fun onClearHandle() = change { reader ->
        bluesky.clearHandle(reader).also { answer ->
            if (answer is Answer.Got) state.update { it.copy(identity = answer.value) }
        }
    }

    override fun onFollowFrom(account: String) {
        val source = account.trim().removePrefix("@").takeIf { it.isNotEmpty() } ?: return
        change { reader ->
            when (val answer = bluesky.followFrom(reader, source)) {
                is Answer.Got -> answer.also { state.update { it.copy(notice = BlueskyNotice.FollowStarted) } }

                is Answer.Missed -> if ((answer.error as? ApiError.Unprocessable)?.refusal?.code == IMPORT_RUNNING) {
                    state.update { it.copy(notice = BlueskyNotice.ImportRunning) }
                    Answer.Got(Unit)
                } else {
                    answer
                }
            }
        }
    }

    override fun onNoticeShown() = state.update { it.copy(notice = null) }

    override fun onWebOpened() = state.update { it.copy(toWeb = false) }

    /** Runs [request] as the reader, one at a time; a refusal says so. */
    private fun change(request: suspend (SignedInAccount) -> Answer<*>) {
        if (state.value.working) return
        state.update { it.copy(working = true) }
        viewModelScope.launch {
            val reader = accounts.byId(readerId)
            val answer = reader?.let { request(it) }
            state.update {
                it.copy(working = false, notice = if (answer is Answer.Got) it.notice else BlueskyNotice.Failed)
            }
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
            val webPage = reader.apiBase.trimEnd('/') + "/settings"
            val availability = bluesky.probe(reader)
            if (availability != BlueskyAvailability.Available) {
                val status = when (availability) {
                    BlueskyAvailability.Unknown -> PageStatus.Failed
                    BlueskyAvailability.NeedsNextcloud -> PageStatus.NeedsConnection
                    else -> PageStatus.Ready
                }
                state.update { it.copy(status = status, availability = availability, webPage = webPage) }
                return@launch
            }
            val answer = bluesky.identity(reader)
            val identity = (answer as? Answer.Got)?.value
            val unpublished = (answer as? Answer.Missed)?.error == ApiError.NotFound
            state.update {
                it.copy(
                    status = if (identity != null || unpublished) PageStatus.Ready else PageStatus.Failed,
                    availability = availability,
                    identity = identity,
                    publishBlocks = identity?.publishBlocks ?: false,
                    webPage = webPage,
                )
            }
        }
    }

    private companion object {
        const val IMPORT_RUNNING = "import-in-progress"
    }
}
