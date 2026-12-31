// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.profile

import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.HttpUrl
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.data.map
import social.aloha.core.model.Account
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.ApiError
import social.aloha.core.network.ApiResult
import social.aloha.core.network.endpoints.FollowRequestEndpoints
import social.aloha.core.network.endpoints.Paging

/** A page of the accounts waiting to follow; [next] is the server's cursor to the one after it. */
public data class FollowRequestPage(val accounts: List<Account>, val next: HttpUrl?)

/** Who asked to follow the reader and waits for an answer, and the answers. */
@Singleton
public class FollowRequests @Inject constructor(private val clients: ClientFactory) {
    public suspend fun page(reader: SignedInAccount, next: HttpUrl? = null): Answer<FollowRequestPage> {
        val client = clients.forAccount(reader) ?: return Answer.Missed(ApiError.NotFound)
        val request = FollowRequestEndpoints.all()
        val result = next?.let { client.page(it, request, Paging.DEFAULT_LIMIT) }
            ?: client.page(request, Paging.DEFAULT_LIMIT)
        return when (result) {
            is ApiResult.Success -> with(result.value) {
                Answer.Got(FollowRequestPage(items, link.next.takeIf { mayHaveMore }))
            }

            is ApiResult.Failure -> Answer.Missed(result.error)
        }
    }

    /** Lets [accountId] follow the reader, or turns them down. */
    public suspend fun answer(reader: SignedInAccount, accountId: String, accept: Boolean): Answer<Unit> {
        val request =
            if (accept) FollowRequestEndpoints.authorise(accountId) else FollowRequestEndpoints.reject(accountId)
        return when (val answer = clients.answer(reader, request)) {
            is Answer.Got -> Answer.Got(Unit)

            // withdrawn, or answered on another device: there is nothing left to answer
            is Answer.Missed -> if (answer.error == ApiError.NotFound) Answer.Got(Unit) else answer
        }
    }
}
