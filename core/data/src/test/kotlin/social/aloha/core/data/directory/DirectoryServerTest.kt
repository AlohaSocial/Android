// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.directory

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectoryServerTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun entry(domain: String = "a.example", more: String = ""): DirectoryServer? = json.decodeFromString(
        EntryDto.serializer(),
        """{"domain":"$domain","signup":{"state":"open","mode":"open","capacity":"some"}$more}""",
    ).toServer()

    private fun known(domain: String = "a.example", more: String = "") = checkNotNull(entry(domain, more))

    private fun server(name: String, places: Places = Places.Some, joining: Joining = Joining.Open) =
        DirectoryServer("${name.lowercase()}.example", name, joining, places, languages = listOf("en"))

    @Test
    fun `Bluesky is said to work only where the list says so`() {
        assertTrue(known(more = ""","atproto":{"enabled":true,"handle_example":"alice.a.example"}""").bluesky)
        assertFalse(known(more = ""","atproto":{"enabled":false}""").bluesky)
        assertFalse(known().bluesky)
    }

    @Test
    fun `only a plain host name is a server`() {
        assertEquals("cloud.example.org", known("Cloud.Example.org").domain)
        assertEquals("xn--bcher-kva.example", known("xn--bcher-kva.example").domain)
        listOf(
            "", "localhost", "127.0.0.1", "[::1]", "a.example:8080", "a.example/path", "https://a.example",
            "user@a.example", "-a.example", "a..example", "a.example.", "a b.example", "bücher.example",
        ).forEach { assertNull(it, entry(it)) }
    }

    @Test
    fun `only https links to a named host are kept`() {
        fun terms(url: String) = known(more = ""","terms_url":"$url"""").termsUrl
        assertEquals("https://a.example/terms", terms("https://a.example/terms"))
        listOf(
            "http://a.example/terms",
            "javascript:alert(1)",
            "https://user:pass@a.example/",
            "https://127.0.0.1/",
            "https://a.example/" + "a".repeat(2048),
            "",
        ).forEach { assertNull(it, terms(it)) }
        assertNull(known().privacyUrl)
    }

    @Test
    fun `texts are one plain line of a bounded length`() {
        val named = known(more = ""","name":"  Al\n\toha \u202Egro.live\u2069 ","description":"${"é".repeat(500)}"""")
        assertEquals("Al oha gro.live", named.name)
        assertEquals("é".repeat(400) + "…", named.description)
        assertEquals("👋".repeat(3) + "…", plainText("👋".repeat(4), 3))
        assertEquals("a.example", known(more = ""","name":" """").name)
    }

    @Test
    fun `how to join and how much room there is come from the list, never better than it says`() {
        fun signup(state: String, mode: String, capacity: String) = checkNotNull(
            json.decodeFromString(
                EntryDto.serializer(),
                """{"domain":"a.example","signup":{"state":"$state","mode":"$mode","capacity":"$capacity"}}""",
            ).toServer(),
        )
        assertEquals(Joining.Open, signup("open", "open", "plenty").joining)
        assertEquals(Joining.Approval, signup("open", "approval", "few").joining)
        assertEquals(Joining.Approval, signup("open", "invite", "few").joining)
        assertEquals(Joining.Closed, signup("closed", "open", "full").joining)
        assertEquals(Joining.Unavailable, signup("unavailable", "open", "some").joining)
        assertFalse(signup("open", "open", "full").joinable)
        assertTrue(signup("open", "open", "someday").joinable)
        assertNull(signup("open", "open", "someday").places)
        assertFalse(known(more = ""","state":"full"""").joinable)
    }

    @Test
    fun `servers to join come first, then the reader's language, the featured, the weight and the name`() {
        val servers = listOf(
            server("Closed", joining = Joining.Closed).copy(languages = listOf("de"), featured = true),
            server("Full", places = Places.Full).copy(languages = listOf("de")),
            server("beta"),
            server("Alpha"),
            server("Heavy").copy(score = 1.5),
            server("Featured").copy(featured = true),
            server("German").copy(languages = listOf("en", "de-AT")),
        )
        val order = listOf("German", "Featured", "Heavy", "Alpha", "beta", "Closed", "Full")
        assertEquals(order, servers.ranked("de").map { it.name })
        assertEquals(order, servers.reversed().ranked("de-DE").map { it.name })
    }

    @Test
    fun `the weight counts within the directory's bounds`() {
        assertEquals(1.0, known().score, 0.0)
        assertEquals(0.6, known(more = ""","weight":1.2,"balance":0.5""").score, 1e-9)
        assertEquals(0.5, known(more = ""","weight":1000,"balance":0""").score, 1e-9)
    }
}
