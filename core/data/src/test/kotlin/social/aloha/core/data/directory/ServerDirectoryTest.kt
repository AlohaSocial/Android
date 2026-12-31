// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.directory

import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Cache
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import social.aloha.core.network.RateLimiter

@RunWith(RobolectricTestRunner::class)
class ServerDirectoryTest {
    private val answers = mutableMapOf<String, MockResponse>()
    private val asked = mutableListOf<RecordedRequest>()
    private val folder: File = Files.createTempDirectory("directory").toFile()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request
                return answers[request.url.encodedPath.removePrefix("/lists/v1/")] ?: MockResponse(code = 404)
            }
        }
    }
    private var now: Instant = DirectoryFixtures.now

    @Before
    fun start() = server.start()

    @After
    fun close() {
        server.close()
        folder.deleteRecursively()
    }

    private fun serve(keys: String, servers: String) {
        answers["keys.json"] = answer(keys)
        answers["servers.json"] = answer(servers)
    }

    private fun answer(name: String) =
        MockResponse.Builder().body(Buffer().write(DirectoryFixtures.bytes(name))).build()

    /** A directory as after a restart of the app: only what it kept in its folder lives on. */
    private fun load(
        roots: Map<String, String> = DirectoryFixtures.testRoot,
        http: OkHttpClient = OkHttpClient(),
    ): DirectoryAnswer = runBlocking {
        SignedServerDirectory(
            roots,
            ListFetcher(
                server.url("/lists/v1/"),
                http,
                RateLimiter(nowMillis = Clock.systemUTC()::millis),
                Dispatchers.IO,
            ),
            jdkEd25519,
            folder,
            Clock.fixed(now, ZoneOffset.UTC),
            Dispatchers.IO,
        ).load()
    }

    private fun listed(answer: DirectoryAnswer) = answer as DirectoryAnswer.Listed

    private fun names(answer: DirectoryAnswer) = listed(answer).servers.map { it.name }

    @Test
    fun `the servers come from the signed lists, asked for without anything about the reader`() {
        serve("keys.json", "servers.json")
        val answer = listed(load())
        assertNull(answer.asOf)
        val (atelier, full, hallo) = answer.servers
        assertEquals("Example e.V.", atelier.operator)
        assertEquals("https://atelier.example.com/terms", atelier.termsUrl)
        assertEquals("https://atelier.example.com/privacy", atelier.privacyUrl)
        assertEquals("FR", atelier.country)
        assertEquals(listOf("fr", "en"), atelier.languages)
        assertTrue(atelier.bluesky)
        assertEquals(Places.Full, full.places)
        assertFalse(full.bluesky)
        assertEquals(Joining.Approval, hallo.joining)
        assertTrue(hallo.featured)

        assertEquals(listOf("/lists/v1/keys.json", "/lists/v1/servers.json"), asked.map { it.target })
        listOf("Cookie", "Authorization", "Accept-Language", "Referer").forEach { header ->
            assertTrue(header, asked.all { it.headers[header] == null })
        }
    }

    @Test
    fun `the directory's own empty list is a list`() {
        serve("live-keys.json", "live-servers.json")
        now = DirectoryFixtures.liveNow
        assertEquals(DirectoryAnswer.Listed(emptyList(), asOf = null), load(roots = ALOHA_ROOTS))
    }

    @Test
    fun `a changed list is refused after one more try, and nothing of it shown`() {
        serve("keys.json", "servers-tampered.json")
        assertEquals(DirectoryAnswer.Refused, load())
        assertEquals(4, asked.size)
        assertEquals("no-cache", asked.last().headers["Cache-Control"])
    }

    @Test
    fun `a refusal is tried again past the cache, which may hold the older list`() {
        val http = OkHttpClient.Builder().cache(Cache(File(folder, "http"), 1_000_000)).build()
        serve("keys.json", "servers.json")
        load(http = http)
        val old = Buffer().write(DirectoryFixtures.bytes("servers-older.json"))
        answers["servers.json"] = MockResponse.Builder().body(old).addHeader("Cache-Control", "max-age=300").build()
        assertEquals(now, listed(load(http = http)).asOf)
        serve("keys.json", "servers.json")
        assertNull(listed(load(http = http)).asOf)
    }

    @Test
    fun `lists signed under another root are refused`() {
        serve("keys.json", "servers.json")
        assertEquals(DirectoryAnswer.Refused, load(roots = ALOHA_ROOTS))
    }

    @Test
    fun `an older list does not replace a newer one, not after a restart either`() {
        serve("keys.json", "servers.json")
        load()
        serve("keys.json", "servers-older.json")
        val answer = listed(load())
        assertEquals(4, answer.servers.size)
        assertEquals(DirectoryFixtures.now, answer.asOf)
    }

    @Test
    fun `an older list is accepted where no newer one was`() {
        serve("keys.json", "servers-older.json")
        assertNull(listed(load()).asOf)
        serve("keys.json", "servers.json")
        assertNull(listed(load()).asOf)
    }

    @Test
    fun `once the key that signed it is revoked, the list kept is dropped and its serial with it`() {
        serve("keys.json", "servers.json")
        load()
        serve("keys-revoked.json", "servers.json")
        assertEquals(DirectoryAnswer.Refused, load())
        // offline too: the list is gone, not only out of sight
        answers.clear()
        assertEquals(DirectoryAnswer.Refused, load())
        assertFalse(File(folder, "servers.json").exists())
        // the revocation holds against the key set that came before it
        serve("keys.json", "servers.json")
        assertEquals(DirectoryAnswer.Refused, load())
    }

    @Test
    fun `a list kept serves while nothing newer comes, for 90 days`() {
        serve("keys.json", "servers.json")
        load()
        answers.clear()
        now = DirectoryFixtures.now + Duration.ofDays(90)
        assertEquals(DirectoryFixtures.now, listed(load()).asOf)
        now += Duration.ofSeconds(1)
        assertEquals(DirectoryAnswer.Refused, load())
        serve("keys.json", "servers.json")
        assertEquals(DirectoryAnswer.Refused, load())
    }

    @Test
    fun `an expired list is shown with its date`() {
        serve("keys.json", "servers.json")
        now = DirectoryFixtures.now + Duration.ofDays(31)
        assertEquals(DirectoryFixtures.now, listed(load()).asOf)
    }

    @Test
    fun `without a connection the list kept is shown, and without one kept the directory is unreachable`() {
        serve("keys.json", "servers.json")
        val names = names(load())
        server.close()
        assertEquals(names, names(load()))
        folder.deleteRecursively()
        assertEquals(DirectoryAnswer.Unreachable, load())
    }

    @Test
    fun `an answer that is no list, too large or a redirect is not followed or read`() {
        answers["keys.json"] = MockResponse.Builder().code(302).addHeader("Location", server.url("/elsewhere")).build()
        assertEquals(DirectoryAnswer.Refused, load())
        assertEquals(listOf("/lists/v1/keys.json"), asked.map { it.target })
        answers["keys.json"] = MockResponse.Builder().body(" ".repeat(ListVerifier.MAX_ENVELOPE_BYTES + 1)).build()
        assertEquals(DirectoryAnswer.Refused, load())
        answers["keys.json"] = MockResponse.Builder().code(503).build()
        assertEquals(DirectoryAnswer.Refused, load())
    }
}
