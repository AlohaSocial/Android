// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import social.aloha.core.model.LogArea
import timber.log.Timber

/**
 * Counts the requests that reach the network, per method, host and route with its ids left out, and
 * writes the tally to the log every [every] requests. Only debug builds bind it, so no other build
 * counts anything.
 *
 * @param nowMillis the clock in milliseconds, for how long the tally has run.
 */
public class RequestCounter(private val nowMillis: () -> Long, private val every: Int = EVERY) : Interceptor {
    private val counts = ConcurrentHashMap<String, AtomicInteger>()
    private val total = AtomicInteger()
    private val since = nowMillis()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        counts.computeIfAbsent("${request.method} ${request.url.host}${route(request.url)}") { AtomicInteger() }
            .incrementAndGet()
        if (total.incrementAndGet() % every == 0) Timber.tag(LogArea.Network.name).d("%s", summary())
        return chain.proceed(request)
    }

    /** The requests since the counter started, the busiest routes first, with how many each a minute. */
    public fun summary(): String {
        val minutes = maxOf(1L, TimeUnit.MILLISECONDS.toMinutes(nowMillis() - since))
        val lines = counts.entries.map { it.key to it.value.get() }.sortedByDescending { it.second }
            .joinToString("\n") { (route, count) -> LINE.format(Locale.ROOT, count, count / minutes.toDouble(), route) }
        return "${total.get()} requests in $minutes min\n$lines"
    }

    internal companion object {
        const val EVERY = 100

        private const val LINE = "%6d  %6.2f/min  %s"

        private val VERSION = Regex("v\\d+(\\.php)?")

        /** [url]'s path, each segment that names one thing (it holds a digit, or is long) read as `{id}`. */
        fun route(url: HttpUrl): String = url.pathSegments.joinToString("/", "/") { segment ->
            val names = segment.length > ID_LENGTH || (segment.any(Char::isDigit) && !segment.matches(VERSION))
            if (names) "{id}" else segment
        }

        private const val ID_LENGTH = 24
    }
}
