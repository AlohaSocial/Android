// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.conversations

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.data.sync.TimelineSignals
import social.aloha.core.data.sync.UserStream
import social.aloha.core.testing.SignedInFixture

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class UnreadMessagesTest {
    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Application>())
    private val answers = Counting()
    private val server = MockWebServer().apply {
        dispatcher = answers
        start()
    }
    private val messages = UnreadMessages(
        fixture.accounts,
        fixture.clients,
        fixture.unread,
        UserStream(
            fixture.accounts,
            { _, _, _ -> error("no socket is opened here") },
            fixture.statuses,
            fixture.filters,
            TimelineSignals(),
        ),
    )

    @After
    fun close() {
        fixture.close()
        server.close()
    }

    /** Counts [count] unread conversations; null answers as Mastodon does, which has no such route. */
    private class Counting : Dispatcher() {
        @Volatile var count: Int? = 2

        @Volatile var broken = false

        override fun dispatch(request: RecordedRequest): MockResponse {
            val unread = count
            return when {
                broken -> json(500, "{}")
                !request.url.encodedPath.endsWith("/unread_count") -> json(200, CONVERSATIONS)
                unread == null -> json(404, "{}")
                else -> json(200, """{"count":$unread}""")
            }
        }

        private fun json(code: Int, body: String) =
            MockResponse.Builder().code(code).body(body).addHeader("content-type", "application/json").build()
    }

    @Test
    fun `the count is the server's, and a failure keeps what was known`() = runBlocking {
        val reader = fixture.signIn(server.url("/"))
        messages.refresh(reader)
        assertEquals(mapOf(reader.id to 2), messages.all.value)
        answers.broken = true
        messages.refresh(reader)
        assertEquals(mapOf(reader.id to 2), messages.all.value)
    }

    @Test
    fun `where the server has no count, its newest conversations are counted`() = runBlocking {
        val reader = fixture.signIn(server.url("/"))
        answers.count = null
        messages.refresh(reader)
        assertEquals(1, messages.all.value[reader.id])
    }

    @Test
    fun `the account in use is asked at once, and again as the app comes back or a notification arrives`() =
        runBlocking {
            val reader = fixture.signIn(server.url("/"))
            val following = launch { messages.follow() }
            awaitCount(reader.id, 2)
            answers.count = 0
            messages.onForeground()
            awaitCount(reader.id, 0)
            answers.count = 1
            fixture.unread.set(reader.id, 5)
            awaitCount(reader.id, 1)
            following.cancel()
        }

    private suspend fun awaitCount(accountId: String, count: Int) {
        withTimeout(10.seconds) { messages.all.first { it[accountId] == count } }
    }

    private companion object {
        const val CONVERSATIONS =
            """[{"id":"1","unread":true,"accounts":[]},{"id":"2","unread":false,"accounts":[]}]"""
    }
}
