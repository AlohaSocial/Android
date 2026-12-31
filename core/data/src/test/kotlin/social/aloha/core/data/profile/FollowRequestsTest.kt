// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.profile

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import social.aloha.core.data.Answer
import social.aloha.core.testing.SignedInFixture

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class FollowRequestsTest {
    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Application>())
    private val server = MockWebServer().apply { start() }
    private val requests = FollowRequests(fixture.clients)

    @After
    fun close() {
        fixture.close()
        server.close()
    }

    private fun answer(code: Int, body: String, link: String? = null) = server.enqueue(
        MockResponse.Builder().code(code).body(body).addHeader("content-type", "application/json").apply {
            link?.let { addHeader("Link", it) }
        }.build(),
    )

    @Test
    fun `the pages follow the server's own cursor`() = runBlocking {
        val reader = fixture.signIn(server.url("/"))
        val next = server.url("/api/v1/follow_requests?max_id=40")
        answer(200, """[{"id":"7","username":"kai","acct":"kai"}]""", "<$next>; rel=\"next\"")
        answer(200, """[{"id":"8","username":"lani","acct":"lani"}]""")
        val first = (requests.page(reader) as Answer.Got).value
        assertEquals(listOf("7"), first.accounts.map { it.id })
        assertNotNull(first.next)
        val second = (requests.page(reader, first.next) as Answer.Got).value
        assertEquals(listOf("8"), second.accounts.map { it.id })
        assertNull(second.next)
        server.takeRequest()
        assertEquals("40", server.takeRequest().url.queryParameter("max_id"))
    }

    @Test
    fun `an answer reaches its own route, and a request already gone counts as answered`() = runBlocking {
        val reader = fixture.signIn(server.url("/"))
        answer(200, """{"id":"7"}""")
        answer(404, "{}")
        answer(500, "{}")
        assertTrue(requests.answer(reader, "7", accept = true) is Answer.Got)
        assertTrue(requests.answer(reader, "8", accept = false) is Answer.Got)
        assertTrue(requests.answer(reader, "9", accept = true) is Answer.Missed)
        assertEquals("/api/v1/follow_requests/7/authorize", server.takeRequest().url.encodedPath)
        assertEquals("/api/v1/follow_requests/8/reject", server.takeRequest().url.encodedPath)
    }
}
