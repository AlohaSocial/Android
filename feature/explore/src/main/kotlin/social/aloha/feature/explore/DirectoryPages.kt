// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.explore

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import social.aloha.core.data.Answer
import social.aloha.core.data.Trouble
import social.aloha.core.data.explore.Explore
import social.aloha.core.data.trouble
import social.aloha.core.model.Account
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.endpoints.DirectoryOrder

/** The directory as far as it was paged, in [order]; [end] once the server sent a short page. */
@Immutable
internal data class Directory(
    val order: DirectoryOrder = DirectoryOrder.Active,
    val accounts: List<Account> = emptyList(),
    /** Where the next page starts: as many as the server sent, which the accounts read may be fewer than. */
    val offset: Int = 0,
    val loading: Boolean = false,
    val end: Boolean = false,
    val trouble: Trouble? = null,
)

/** The server's directory as [reader] sees it, a page at a time, from the start again in another order. */
internal class DirectoryPages(
    private val state: MutableStateFlow<ExploreUiState>,
    private val scope: CoroutineScope,
    private val explore: Explore,
    private val reader: () -> SignedInAccount?,
) {
    fun onOrder(order: DirectoryOrder) {
        state.update { it.copy(directory = Directory(order = order)) }
        more()
    }

    /** The next page, unless one is on its way or there is none. */
    fun more() {
        val account = reader() ?: return
        val now = state.value.directory
        if (now.loading || now.end) return
        state.update { it.copy(directory = now.copy(loading = true, trouble = null)) }
        scope.launch {
            val answer = explore.directory(account, now.order, now.offset)
            state.update { current ->
                if (current.directory.order != now.order) return@update current
                val page = (answer as? Answer.Got)?.value
                current.copy(
                    // an account that moved up while paging comes once: a key used twice crashes the list
                    directory = current.directory.copy(
                        accounts = (current.directory.accounts + page?.accounts.orEmpty()).distinctBy { it.id },
                        offset = current.directory.offset + (page?.sent ?: 0),
                        loading = false,
                        end = page?.done == true,
                        trouble = (answer as? Answer.Missed)?.error?.trouble,
                    ),
                )
            }
        }
    }
}
