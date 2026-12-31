// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.directory

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import social.aloha.core.network.ApiError
import social.aloha.core.network.ApiResult
import social.aloha.core.network.HttpExchange
import social.aloha.core.network.RateLimiter

/** Why there is no new list. */
internal enum class Trouble {
    /** The directory could not be reached. */
    Offline,

    /** It answered with something other than a list. */
    Unavailable,

    /** The list does not verify. */
    Refused,
}

internal class NotFetchedException(val trouble: Trouble) : Exception()

/** Fetches the signed lists under [lists], and nothing else: it follows no redirect, wherever an answer points. */
internal class ListFetcher(
    private val lists: HttpUrl,
    http: OkHttpClient,
    private val rateLimiter: RateLimiter,
    private val io: CoroutineDispatcher,
) {
    private val exchange =
        HttpExchange(http.newBuilder().followRedirects(false).followSslRedirects(false).build(), rateLimiter, io)

    /** The list called [name] as it came, not verified; with [anew] no cache answers. */
    suspend fun fetch(name: String, anew: Boolean): ByteArray {
        // a screen that waits for the answer does not wait out a rate limit
        if (rateLimiter.isBlocked(lists.host)) throw NotFetchedException(Trouble.Unavailable)
        val request = Request.Builder().url(lists.newBuilder().addPathSegment("$name.json").build())
            .header("Accept", "application/json")
            .apply { if (anew) cacheControl(CacheControl.FORCE_NETWORK) }
            .build()
        val answer = exchange.exchange(request, "$name.json of the directory") { response ->
            if (response.code == HTTP_OK) {
                ApiResult.Success(response.limitedBytes())
            } else {
                ApiResult.Failure(exchange.error(response))
            }
        }
        return when (answer) {
            is ApiResult.Success -> answer.value

            is ApiResult.Failure -> throw NotFetchedException(
                if (answer.error is ApiError.Transport) Trouble.Offline else Trouble.Unavailable,
            )
        }
    }

    private suspend fun Response.limitedBytes(): ByteArray = withContext(io) {
        val source = body.source()
        if (source.request(ListVerifier.MAX_ENVELOPE_BYTES + 1L)) throw NotFetchedException(Trouble.Unavailable)
        source.buffer.readByteArray()
    }

    companion object {
        val ALOHA_LISTS: HttpUrl = "https://directory.aloha.social/lists/v1/".toHttpUrl()
        private const val HTTP_OK = 200
    }
}
