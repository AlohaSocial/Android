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

/** With the files every Aloha client tests its reader with, signed with keys made for them. */
class ServerDirectoryTest {
    @TempDir
    lateinit var folder: File

    private val vectors: Map<String, String> = Json.decodeFromString(
        MapSerializer(String.serializer(), String.serializer()),
        checkNotNull(javaClass.getResource("/directory-vectors.json")).readText(),
    )
    private var keys = "keys"
    private var servers = "servers"
    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = if (request.url.encodedPath.endsWith("/keys.json")) keys else servers
                return vectors[name]?.let { MockResponse.Builder().body(it).build() }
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

    private companion object {
        val NOW: Instant = Instant.parse("2026-12-20T00:00:00Z")
    }
}
