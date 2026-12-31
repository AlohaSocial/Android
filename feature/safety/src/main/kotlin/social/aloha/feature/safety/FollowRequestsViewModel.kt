// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.safety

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
import okhttp3.HttpUrl
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.profile.FollowRequests

/**
 * Who waits for an answer, null until the first page arrived. [failed] when the last page could not be read,
 * which keeps what is listed; [refused] after the server would not take an answer, said once.
 */
@Immutable
internal data class FollowRequestsState(
    val waiting: List<Kept>? = null,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val refused: Boolean = false,
)

/**
 * Who asked to follow the reader. An answer takes the row away at once; where the server refused it, the row
 * comes back where it was, and only it.
 */
@HiltViewModel(assistedFactory = FollowRequestsViewModel.Factory::class)
internal class FollowRequestsViewModel @AssistedInject constructor(
    @Assisted private val readerId: String,
    private val accounts: AccountRepository,
    private val requests: FollowRequests,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(readerId: String): FollowRequestsViewModel
    }

    private val current = MutableStateFlow(FollowRequestsState())
    val state: StateFlow<FollowRequestsState> = current.asStateFlow()

    private var next: HttpUrl? = null
    private var loading: Job? = null

    // answered here, so a page read before the server took the answer does not list them again
    private val answered = mutableSetOf<String>()

    init {
        onRefresh()
    }

    /** The first page again, in place of what is listed. */
    fun onRefresh() {
        loading?.cancel()
        loading = viewModelScope.launch { load(null) }
    }

    /** The next page, unless one is on its way or there is none. */
    fun onNearEnd() {
        val after = next ?: return
        if (loading?.isActive == true || current.value.failed) return
        loading = viewModelScope.launch { load(after) }
    }

    private suspend fun load(after: HttpUrl?) {
        current.update { it.copy(loading = true, failed = false) }
        val answer = accounts.byId(readerId)?.let { requests.page(it, after) }
        if (answer !is Answer.Got) {
            current.update { it.copy(loading = false, failed = true) }
            return
        }
        next = answer.value.next
        val page = answer.value.accounts.filter { it.id !in answered }.map(::kept)
        current.update {
            val listed = if (after == null) page else it.waiting.orEmpty() + page
            it.copy(waiting = listed.distinctBy(Kept::id), loading = false)
        }
    }

    fun onAnswer(id: String, accept: Boolean) {
        val rows = current.value.waiting.orEmpty()
        val at = rows.indexOfFirst { it.id == id }
        val row = rows.getOrNull(at) ?: return
        answered += id
        current.update { it.copy(waiting = it.waiting?.filterNot { kept -> kept.id == id }, refused = false) }
        viewModelScope.launch {
            val reader = accounts.byId(readerId)
            if (reader == null || requests.answer(reader, id, accept) is Answer.Missed) {
                answered -= id
                current.update { it.copy(waiting = it.waiting?.putBack(row, at), refused = true) }
            }
        }
    }

    fun onRefusalShown() {
        current.update { it.copy(refused = false) }
    }
}
