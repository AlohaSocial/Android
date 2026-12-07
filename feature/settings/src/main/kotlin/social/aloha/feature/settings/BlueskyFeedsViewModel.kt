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
import social.aloha.core.data.bluesky.Bluesky
import social.aloha.core.model.BlueskyFeed
import social.aloha.core.network.ApiError

@Immutable
internal data class BlueskyFeedsUiState(
    val status: PageStatus = PageStatus.Loading,
    val kept: List<BlueskyFeed> = emptyList(),
    val suggested: List<BlueskyFeed> = emptyList(),
    val working: Boolean = false,
    /** Why a feed could not be added, in the server's words, or empty for a failure without any. */
    val refused: String? = null,
)

/** What the Bluesky feeds page asks for. */
internal interface BlueskyFeedsActions {
    fun onAdd(feed: String)

    fun onRemove(uri: String)

    fun onRetry()

    fun onRefusalShown()
}

/** The Bluesky feeds and lists the reader keeps, and the ones Bluesky suggests, through the bridge. */
@HiltViewModel(assistedFactory = BlueskyFeedsViewModel.Factory::class)
internal class BlueskyFeedsViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val bluesky: Bluesky,
) : ViewModel(),
    BlueskyFeedsActions {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): BlueskyFeedsViewModel
    }

    private val state = MutableStateFlow(BlueskyFeedsUiState())
    val uiState: StateFlow<BlueskyFeedsUiState> = state.asStateFlow()

    init {
        load()
    }

    override fun onRetry() = load()

    override fun onAdd(feed: String) {
        val address = feed.trim().takeIf { it.isNotEmpty() } ?: return
        work {
            val reader = accounts.byId(readerId) ?: return@work
            when (val answer = bluesky.addFeed(reader, address)) {
                is Answer.Got -> answer.value?.let { added ->
                    state.update { it.copy(kept = listOf(added) + it.kept.filterNot { kept -> kept.uri == added.uri }) }
                }

                is Answer.Missed -> state.update {
                    it.copy(refused = (answer.error as? ApiError.Unprocessable)?.message.orEmpty())
                }
            }
        }
    }

    override fun onRemove(uri: String) {
        val before = state.value.kept
        state.update { it.copy(kept = it.kept.filterNot { feed -> feed.uri == uri }) }
        work {
            val reader = accounts.byId(readerId) ?: return@work
            if (bluesky.removeFeed(reader, uri) is Answer.Missed) state.update { it.copy(kept = before, refused = "") }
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
            val suggested = async { bluesky.suggestedFeeds(reader) }
            when (val kept = bluesky.feeds(reader)) {
                is Answer.Got -> state.update {
                    it.copy(
                        status = PageStatus.Ready,
                        kept = kept.value,
                        suggested = (suggested.await() as? Answer.Got)?.value.orEmpty(),
                    )
                }

                is Answer.Missed -> state.update { it.copy(status = statusOf(kept.error)) }
            }
        }
    }
}
