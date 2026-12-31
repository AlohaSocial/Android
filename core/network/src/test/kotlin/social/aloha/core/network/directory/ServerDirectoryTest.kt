// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.directory

import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import social.aloha.core.model.DirectoryList
import social.aloha.core.model.DirectoryServer
import social.aloha.core.network.HttpExchange
import social.aloha.core.network.RateLimiter

/**
 * With the files every Aloha client tests its reader with, signed with keys made for them, and with those of
 * `/directory`: the lists of a test directory, and what directory.aloha.social published on 31 December 2026.
 */
class ServerDirectoryTest {
    @TempDir
    lateinit var folder: File

    private val vectors: Map<String, String> = Json.decodeFromString(
        MapSerializer(String.serializer(), String.serializer()),
        checkNotNull(javaClass.getResource("/directory-vectors.json")).readText(),
    )

    /** What a test signed itself, by name. */
    private val signed = mutableMapOf<String, String>()
    private var keys = "keys"
    private var servers = "servers"
    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = if (request.url.encodedPath.endsWith("/keys.json")) keys else servers
                return content(name)?.let { MockResponse.Builder().body(it).build() }
                    ?: MockResponse.Builder().code(503).build()
            }
        }
        start()
    }

    @AfterEach
    fun stop() {
        web.close()
    }

    private fun directory(now: Instant = NOW, roots: Map<String, String> = mapOf("root" to vectors.getValue("root"))) =
        ServerDirectory(
            HttpExchange(OkHttpClient(), RateLimiter(nowMillis = { 0L }), Dispatchers.IO),
            File(folder, "kept/directory.json"),
            Clock.fixed(now, ZoneOffset.UTC),
            Dispatchers.IO,
            web.url("/lists/v1/"),
            roots,
        )

    /** The file called [name]: signed in the test, of `/directory`, or of the shared vectors. */
    private fun content(name: String): String? =
        signed[name] ?: javaClass.getResource("/$name.json")?.readText() ?: vectors[name]

    /** What the test directory's lists come to, minutes after they were made. */
    private suspend fun testDirectory() = directory(TEST_NOW, TEST_ROOT).servers()

    private suspend fun domains() = directory().servers()?.servers?.map { it.domain }

    @Test
    fun `a signed list is read, and an entry that makes no sense hides no other`() = runTest {
        val list = checkNotNull(directory().servers())
        assertEquals(
            listOf("cloud.example", "small.example", "full.example", "closed.example"),
            list.servers.map { it.domain },
        )
        val server = list.servers.first()
        assertEquals("Example Social", server.name)
        assertEquals("DE", server.hostingCountry)
        assertEquals("NL", server.operatorCountry)
        assertEquals("Example e.V.", server.operatorName)
        assertEquals("https://example.org/", server.operatorWebsite)
        assertEquals("https://cloud.example/terms", server.termsUrl)
        assertEquals(listOf("Be kind.", "No spam."), server.rules)
        assertEquals(4 to 24, server.moderators to server.responseHours)
        assertEquals(16 to 2048, server.minimumAge to server.storageMegabytes)
        assertEquals(DirectoryServer.Places.Plenty, server.places)
        assertTrue(server.needsApproval && server.needsEmail)
    }

    @Test
    fun `only servers taking people are offered, language first, then featured ones`() = runTest {
        val list = checkNotNull(directory().servers())
        assertEquals(listOf("cloud.example", "small.example"), list.offer("de", "").map { it.domain })
        assertEquals(listOf("small.example", "cloud.example"), list.offer("en", "DE").map { it.domain })
    }

    @Test
    fun `chance decides among equals, in the measure of their share`() {
        val list = DirectoryList(
            1,
            NOW,
            listOf(
                DirectoryServer("large.example", signUpOpen = true, share = 9.0),
                DirectoryServer("small.example", signUpOpen = true),
            ),
        )
        val random = Random(1)
        val first = (1..1000).count { list.offer("en", "", random).first().domain == "large.example" }
        assertTrue(first in 850..950, "$first of 1000")
    }

    @Test
    fun `a list nobody known signed, or that is not a server list, is refused`() = runTest {
        for (refused in listOf("serversUnknown", "serversAltered", "serversFuture", "searchList")) {
            servers = refused
            assertNull(directory().servers(), refused)
        }
    }

    @Test
    fun `keys are only taken from the root the app knows`() = runTest {
        assertNull(directory(roots = mapOf("root" to vectors.getValue("root").reversed())).servers())
        assertNull(directory(roots = emptyMap()).servers())
    }

    @Test
    fun `offline the kept list serves until it is ninety days old`() = runTest {
        assertEquals(5L, directory().servers()?.serial)
        keys = "gone"
        servers = "gone"
        assertEquals(5L, directory().servers()?.serial)
        assertNull(directory(now = NOW + Duration.ofDays(120)).servers())
    }

    @Test
    fun `an older or altered list never replaces a newer one`() = runTest {
        directory().servers()
        for (refused in listOf("serversOlder", "serversAltered")) {
            servers = refused
            assertEquals(5L, directory().servers()?.serial, refused)
        }
    }

    @Test
    fun `revoking a key drops the list it signed, however new that list claims to be`() = runTest {
        directory().servers()
        // what a stolen key can do until it is revoked
        servers = "serversForged"
        assertEquals(listOf("forged.example"), domains())
        keys = "keysRotated"
        assertNull(domains())
        servers = "serversRotated"
        assertEquals(listOf("real.example"), domains())
        // the old key set does not come back either
        keys = "keys"
        servers = "servers"
        assertEquals(listOf("real.example"), domains())
    }

    @Test
    fun `a list without servers is an answer, not a failure`() = runTest {
        servers = "serversEmpty"
        assertEquals(emptyList<String>(), domains())
    }

    @Test
    fun `the test directory's servers say whether they work with Bluesky`() = runTest {
        keys = "directory/keys"
        servers = "directory/servers"
        assertEquals(
            mapOf(
                "atelier.example.com" to true,
                "full.example.org" to false,
                "hallo.example.org" to true,
                "reef.example.net" to false,
            ),
            testDirectory()?.servers?.associate { it.domain to it.bluesky },
        )
        for (refused in listOf("directory/servers-tampered", "directory/servers-older")) {
            servers = refused
            assertEquals(1_794_621_724, testDirectory()?.serial, refused)
        }
    }

    @Test
    fun `revoking the only key drops the list kept, for good`() = runTest {
        keys = "directory/keys"
        servers = "directory/servers"
        assertEquals(4, testDirectory()?.servers?.size)
        keys = "directory/keys-revoked"
        assertNull(testDirectory())
        keys = "gone"
        servers = "gone"
        assertNull(testDirectory())
        // the key set from before the revocation does not bring the list back
        keys = "directory/keys"
        servers = "directory/servers"
        assertNull(testDirectory())
    }

    @Test
    fun `a forged list does not outlive its key's last day, however high its serial`() = runTest {
        val root = TestSigner("root")
        val stolen = TestSigner("stolen")
        val next = TestSigner("next")
        val until = """"keys":[${stolen.listed(""","not_after":"2026-12-21T00:00:00Z"""")},${next.listed()}]"""
        signed["keys-until"] = root.sign("keys", until)
        signed["forged"] = stolen.sign("servers", """"entries":[{"domain":"forged.example"}]""", Long.MAX_VALUE)
        signed["real"] = next.sign("servers", """"entries":[{"domain":"real.example"}]""", serial = 2)
        val roots = mapOf("root" to root.encodedKey)
        suspend fun domains(now: Instant) = directory(now, roots).servers()?.servers?.map { it.domain }
        keys = "keys-until"
        servers = "forged"
        assertEquals(listOf("forged.example"), domains(NOW))
        servers = "real"
        assertEquals(listOf("forged.example"), domains(NOW))
        assertEquals(listOf("real.example"), domains(NOW + Duration.ofDays(1)))
    }

    @Test
    fun `a list serves for ninety days, fetched or kept`() = runTest {
        val made = checkNotNull(directory().servers()).issuedAt
        for (answering in listOf(true, false)) {
            if (!answering) servers = "gone"
            assertEquals(5L, directory(made + Duration.ofDays(90)).servers()?.serial)
            assertNull(directory(made + Duration.ofDays(90) + Duration.ofSeconds(1)).servers())
        }
    }

    @Test
    fun `a clock set back brings back neither a revoked key nor an older list`() = runTest {
        keys = "keysRotated"
        servers = "serversRotated"
        assertEquals(6L, directory().servers()?.serial)
        val before = NOW - Duration.ofDays(400)
        keys = "gone"
        servers = "gone"
        assertEquals(6L, directory(before).servers()?.serial)
        keys = "keys"
        servers = "serversForged"
        assertEquals(6L, directory(before).servers()?.serial)
        assertEquals(6L, directory().servers()?.serial)
        // nothing kept: a list from the future is refused as before
        File(folder, "kept/directory.json").delete()
        assertNull(directory(before).servers())
    }

    @Test
    fun `the directory's own lists verify with the root key the app has`() = runTest {
        keys = "directory/live-keys"
        servers = "directory/live-servers"
        val directory = ServerDirectory(
            HttpExchange(OkHttpClient(), RateLimiter(nowMillis = { 0L }), Dispatchers.IO),
            File(folder, "live.json"),
            Clock.fixed(Instant.parse("2026-12-31T12:00:00Z"), ZoneOffset.UTC),
            Dispatchers.IO,
            web.url("/lists/v1/"),
        )
        assertEquals(1_798_622_881, directory.servers()?.serial)
        // signed by a stranger to that key
        keys = "directory/keys"
        File(folder, "live.json").delete()
        assertNull(directory.servers())
    }

    @Test
    fun `an answer over the size limit is not read`() = runTest {
        signed["large"] = " ".repeat(8_000_001)
        servers = "large"
        assertNull(directory().servers())
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-12-20T00:00:00Z")
        val TEST_NOW: Instant = Instant.parse("2026-11-14T02:02:04Z")
        val TEST_ROOT = mapOf("test-root" to "gTl3Dqh9F19Wo1Rmw0x-zMuNipG07jeiXfYPW4_Js5Q")
    }
}
