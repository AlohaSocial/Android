// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.explore

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.data.Answer
import social.aloha.core.testing.SignedInFixture

/**
 * Serves trending posts by what the server is: Aloha Social's narrowed route while [narrowed], Pixelfed's
 * while [pixelfed], and Mastodon's always; everything fails while [down] is set.
 */
private class Discover : Dispatcher() {
    @Volatile var narrowed = true

    @Volatile var pixelfed = true

    @Volatile var down = false

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        if (down) return MockResponse.Builder().code(503).body("{}").build()
        return when {
            path.endsWith("/v2/discover/posts") && narrowed ->
                json(if (request.url.queryParameter("media") == "video") "[$VIDEO,$PHOTO]" else "[$PHOTO,$TEXT]")

            path.endsWith("/v1.1/discover/posts/trending") && pixelfed -> json("[$PHOTO,$VIDEO,$TEXT]")

            path.endsWith("/v1.1/discover/posts/network/trending") && pixelfed -> json("[$FAR,$PHOTO,$VIDEO]")

            path.endsWith("/v1/trends/statuses") -> json("[$FAR,$VIDEO]")

            else -> MockResponse.Builder().code(404).body("{}").build()
        }
    }

    private fun json(body: String) =
        MockResponse.Builder().code(200).body(body).addHeader("content-type", "application/json").build()

    companion object {
        private const val ALICE = """{"id":"6","username":"alice","acct":"alice"}"""
        private const val IMAGE = """[{"id":"m","type":"image","url":"https://media.example/1"}]"""
        private const val CLIP = """[{"id":"v","type":"video","url":"https://media.example/2"}]"""
        const val PHOTO = """{"id":"p1","content":"","account":$ALICE,"media_attachments":$IMAGE}"""
        const val TEXT = """{"id":"t1","content":"<p>Words</p>","account":$ALICE}"""
        const val FAR = """{"id":"p2","content":"","account":$ALICE,"media_attachments":$IMAGE}"""
        const val VIDEO = """{"id":"v1","content":"","account":$ALICE,"media_attachments":$CLIP}"""
    }
}

@RunWith(RobolectricTestRunner::class)
class MediaDiscoveryTest {
    private val fixture = SignedInFixture(ApplicationProvider.getApplicationContext<Context>())
    private val answers = Discover()
    private val server = MockWebServer().apply {
        dispatcher = answers
        start()
    }
    private val discovery = MediaDiscovery(fixture.clients, fixture.statuses)

    @After
    fun close() {
        fixture.close()
        server.close()
    }

    @Test
    fun `photos keep the pictures here and those only elsewhere, and store them to open`() = runBlocking {
        val reader = fixture.signIn(server.url("/"))
        val photos = (discovery.photos(reader) as Answer.Got).value
        assertEquals(listOf("p1"), photos.here.map { it.id })
        assertEquals(listOf("p2"), photos.elsewhere.map { it.id })
        assertNotNull(fixture.statuses.get(reader.id, "p1"))
        assertNotNull(fixture.statuses.get(reader.id, "p2"))
    }

    @Test
    fun `videos keep the videos, and store them to open`() = runBlocking {
        val reader = fixture.signIn(server.url("/"))
        assertEquals(listOf("v1"), (discovery.videos(reader) as Answer.Got).value.map { it.id })
        assertNotNull(fixture.statuses.get(reader.id, "v1"))
    }

    @Test
    fun `a server without the narrowed route trends through Pixelfed's`() = runBlocking {
        answers.narrowed = false
        val reader = fixture.signIn(server.url("/"))
        assertEquals(listOf("p1"), (discovery.photos(reader) as Answer.Got).value.here.map { it.id })
        assertEquals(listOf("v1"), (discovery.videos(reader) as Answer.Got).value.map { it.id })
    }

    @Test
    fun `a server without Pixelfed's routes trends through Mastodon's, and leaves the rest out`() = runBlocking {
        answers.narrowed = false
        answers.pixelfed = false
        val reader = fixture.signIn(server.url("/"))
        val photos = (discovery.photos(reader) as Answer.Got).value
        assertEquals(listOf("p2"), photos.here.map { it.id })
        assertTrue(photos.elsewhere.isEmpty())
        assertEquals(listOf("v1"), (discovery.videos(reader) as Answer.Got).value.map { it.id })
    }

    @Test
    fun `a server that answers nothing is a failure, not an empty page`() = runBlocking {
        answers.down = true
        val reader = fixture.signIn(server.url("/"))
        assertTrue(discovery.photos(reader) is Answer.Missed)
        assertTrue(discovery.videos(reader) is Answer.Missed)
    }
}
