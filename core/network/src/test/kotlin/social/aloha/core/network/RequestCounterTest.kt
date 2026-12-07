// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RequestCounterTest {
    private val server = MockWebServer().apply { start() }

    @AfterEach
    fun close() = server.close()

    @Test
    fun `a route names its kind of thing, not the thing`() {
        fun route(url: String) = RequestCounter.route(url.toHttpUrl())
        assertEquals("/api/v1/statuses/{id}/context", route("https://cloud.example/api/v1/statuses/1150123/context"))
        assertEquals("/ocs/v2.php/apps/notifications", route("https://cloud.example/ocs/v2.php/apps/notifications"))
        assertEquals("/api/v1/timelines/home", route("https://cloud.example/api/v1/timelines/home?max_id=9"))
        assertEquals(
            "/api/v1/accounts/{id}",
            route("https://cloud.example/api/v1/accounts/aGVsbG8td29ybGQtdGhpcy1pcy1sb25n"),
        )
    }

    @Test
    fun `requests that reach the network are counted per method and route, busiest first`() {
        val minutes = longArrayOf(0)
        val counter = RequestCounter(nowMillis = { minutes[0] * 60_000 })
        val client = OkHttpClient.Builder().addNetworkInterceptor(counter).build()
        repeat(3) { at ->
            server.enqueue(MockResponse.Builder().body("{}").build())
            client.newCall(Request.Builder().url(server.url("/api/v1/statuses/$at")).build()).execute().close()
        }
        server.enqueue(MockResponse.Builder().body("{}").build())
        client.newCall(Request.Builder().url(server.url("/api/v1/timelines/home")).build()).execute().close()
        minutes[0] = 2

        val lines = counter.summary().lines()
        assertEquals("4 requests in 2 min", lines[0])
        assertTrue(lines[1].endsWith("GET ${server.hostName}/api/v1/statuses/{id}"), lines[1])
        assertEquals(listOf("3", "1.50/min"), lines[1].trim().split(Regex("\\s+")).take(2))
    }
}
