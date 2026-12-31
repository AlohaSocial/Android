// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.directory

import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import social.aloha.core.model.DirectoryList
import social.aloha.core.model.LogArea
import social.aloha.core.network.AlohaJson
import social.aloha.core.network.ApiError
import social.aloha.core.network.ApiResult
import social.aloha.core.network.HttpExchange
import social.aloha.core.network.valueOrNull
import timber.log.Timber

/**
 * The Aloha Directory's list of servers, for someone who has no account yet. It is asked only when someone looks
 * for a server, and the request says nothing about them.
 *
 * @param file keeps the lists as they were signed, and with them the serials nothing older may replace, so not in a
 *   cache. They are checked again on every use: a list whose key has been revoked since is dropped, and offline the
 *   last one still serves.
 * @param roots the directory's offline keys, base64url by key id.
 */
public class ServerDirectory(
    private val exchange: HttpExchange,
    private val file: File,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    private val lists: HttpUrl = LISTS.toHttpUrl(),
    roots: Map<String, String> = ROOT_KEYS,
) {
    private val roots = roots.mapValues { SignedList.bytes(it.value) }
    private val mutex = Mutex()

    @Serializable
    private data class Kept(val keys: String? = null, val servers: String? = null)

    /** The newest list that can be trusted; null when there is none, or none younger than ninety days. */
    public suspend fun servers(): DirectoryList? = mutex.withLock {
        withContext(io) {
            val before = read()
            val (list, after) = refresh(before)
            if (after != before) write(after)
            list?.takeIf { Duration.between(it.issuedAt, clock.instant()) <= MAX_AGE }
        }
    }

    private suspend fun refresh(kept: Kept): Pair<DirectoryList?, Kept> {
        val now = clock.instant()
        val (keys, keysFile) = newest(kept.keys, fetch("keys.json"), { it.serial }) { file, isKept ->
            SignedList.keys(file, roots, now, isKept)
        } ?: return null to Kept()
        val servers = newest(kept.servers, fetch("servers.json"), { it.serial }) { file, isKept ->
            SignedList.servers(file, keys.keys, now, isKept)
        }
        return servers?.first to Kept(keysFile, servers?.second)
    }

    /** [fetched] where it holds up and is newer than [kept]: an older list than the one held is a replay. */
    private fun <T> newest(
        kept: String?,
        fetched: String?,
        serial: (T) -> Long,
        verify: (file: String, isKept: Boolean) -> T?,
    ): Pair<T, String>? {
        val held = kept?.let { text -> verify(text, true)?.let { it to text } }
        val fresh = fetched?.let { text -> verify(text, false)?.let { it to text } }
        if (fetched != null && fresh == null) Timber.tag(LogArea.Network.name).w("Directory list refused")
        return when {
            fresh == null -> held
            held == null || serial(fresh.first) > serial(held.first) -> fresh
            else -> held
        }
    }

    private suspend fun fetch(name: String): String? {
        val url = lists.newBuilder().addPathSegment(name).build()
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        return exchange.exchange(request, "GET directory $name") { response ->
            val source = response.body.source()
            when {
                response.code != OK -> ApiResult.Failure(exchange.error(response))
                source.request(MAX_BYTES + 1) -> ApiResult.Failure(ApiError.Server(response.code, null))
                else -> ApiResult.Success(source.readUtf8())
            }
        }.valueOrNull()
    }

    private fun read(): Kept = try {
        if (file.exists()) AlohaJson.decodeFromString(Kept.serializer(), file.readText()) else Kept()
    } catch (_: IOException) {
        Kept()
    } catch (_: SerializationException) {
        Kept()
    }

    /** Best effort: without the file the lists are fetched again next time. */
    private fun write(kept: Kept) {
        try {
            file.parentFile?.mkdirs()
            file.writeText(AlohaJson.encodeToString(Kept.serializer(), kept))
        } catch (e: IOException) {
            Timber.tag(LogArea.Network.name).w("Directory list not kept: %s", e.javaClass.simpleName)
        }
    }

    public companion object {
        /** Where the same servers can be browsed. */
        public const val WEBSITE: String = "https://directory.aloha.social/"
        private const val LISTS = "${WEBSITE}lists/v1/"
        private val ROOT_KEYS = mapOf("aloha-root-2026" to "ZO7uwcJAyHOrjodIZ3YkovSB5XbcX4num7El5qkBe0o")
        private const val OK = 200

        /** The largest file the directory asks its clients to take. */
        private const val MAX_BYTES = 8_000_000L
        private val MAX_AGE = Duration.ofDays(90)
    }
}
