// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.conversations

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import social.aloha.core.data.AccountRepository
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.data.map
import social.aloha.core.data.sync.UnreadCounts
import social.aloha.core.data.sync.UserStream
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError
import social.aloha.core.network.endpoints.TimelineEndpoints

/**
 * How many direct conversations of each account hold something unread, as its server last said, for the badge
 * on Direct messages. No route pushes the number, so it is asked for again when something may have moved it.
 */
@Singleton
public class UnreadMessages @Inject constructor(
    private val accounts: AccountRepository,
    private val clients: ClientFactory,
    private val notifications: UnreadCounts,
    private val stream: UserStream,
) {
    private val counts = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val returns = MutableStateFlow(0)

    // one question at a time, so an older answer never replaces a newer one
    private val asking = Mutex()

    /** The counts by account; an account not asked yet has none. */
    public val all: StateFlow<Map<String, Int>> = counts.asStateFlow()

    /**
     * Keeps the count of the account in use: asked for as it comes into use, when the app comes back
     * ([onForeground]), when its unread notifications move, as a message raises them, and when the stream says
     * a conversation changed. Runs until cancelled.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    public suspend fun follow() {
        accounts.activeAccount.distinctUntilChanged { a, b -> a?.id == b?.id && a?.needsReauth == b?.needsReauth }
            .flatMapLatest { account -> account?.takeUnless { it.needsReauth }?.let(::moves) ?: emptyFlow() }
            .conflate()
            .collect { refresh(it) }
    }

    private fun moves(account: SignedInAccount): Flow<SignedInAccount> = combine(
        returns,
        notifications.all.map { it[account.id] }.distinctUntilChanged(),
        stream.conversations.filter { (id, _) -> id == account.id }.map { }.onStart { emit(Unit) },
    ) { _, _, _ -> account }

    /** The app came back into sight: another device may have read the messages meanwhile. */
    public fun onForeground() {
        returns.update { it + 1 }
    }

    /** Asks [account]'s server; a failure keeps the count that was known. */
    public suspend fun refresh(account: SignedInAccount) {
        asking.withLock {
            (count(account) as? Answer.Got)?.let { got -> counts.update { it + (account.id to got.value) } }
        }
    }

    private suspend fun count(account: SignedInAccount): Answer<Int> {
        val counted = clients.answer(account, TimelineEndpoints.conversationsUnreadCount()).map { it.count }
        if ((counted as? Answer.Missed)?.error != ApiError.NotFound) return counted
        // Mastodon has no count; its newest conversations say themselves which are unread
        return clients.answer(account, TimelineEndpoints.conversations()).map { page -> page.count { it.unread } }
    }
}
