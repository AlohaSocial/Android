// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.directory

import java.security.KeyPairGenerator
import java.security.Signature
import java.time.Duration
import java.time.Instant
import java.util.Base64
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import social.aloha.core.model.DirectoryServer

class SignedListTest {
    private val root = TestSigner("root")
    private val list = TestSigner("list")

    private fun servers(entry: String): List<DirectoryServer> = checkNotNull(
        SignedList.servers(list.sign("servers", """"entries":[$entry]"""), mapOf("list" to list.key), TestSigner.NOW),
    ).servers

    private fun server(more: String = ""): DirectoryServer = servers("""{"domain":"a.example"$more}""").single()

    private fun trusted(notAfter: String): Set<String>? = SignedList.keys(
        root.sign("keys", """"keys":[${list.listed(notAfter)}]"""),
        mapOf("root" to root.key),
        TestSigner.NOW,
    )?.keys?.keys

    @Test
    fun `Bluesky is said to work only where the list says so`() {
        assertTrue(server(""","atproto":{"enabled":true,"handle_example":"alice.a.example"}""").bluesky)
        assertFalse(server(""","atproto":{"enabled":false}""").bluesky)
        assertFalse(server(""","atproto":{}""").bluesky)
        assertFalse(server().bluesky)
    }

    @Test
    fun `only a plain host name is a server`() {
        assertEquals("cloud.example.org", servers("""{"domain":"Cloud.Example.org"}""").single().domain)
        assertEquals("xn--bcher-kva.example", servers("""{"domain":"xn--bcher-kva.example"}""").single().domain)
        listOf(
            "", "localhost", "127.0.0.1", "[::1]", "a.example:8080", "a.example/path", "https://a.example",
            "user@a.example", "-a.example", "a..example", "a.example.", "a b.example", "bücher.example",
        ).forEach { assertEquals(emptyList<DirectoryServer>(), servers("""{"domain":"$it"}"""), it) }
    }

    @Test
    fun `only https pages are kept`() {
        fun terms(url: String) = server(""","terms_url":"$url","privacy_url":"$url","operator":{"website":"$url"}""")
            .run { setOf(termsUrl, privacyUrl, operatorWebsite) }
        assertEquals(setOf("https://a.example/terms"), terms("https://a.example/terms"))
        for (url in listOf("http://a.example/terms", "javascript:alert(1)", "a.example/terms", "")) {
            assertEquals(setOf(null), terms(url), url)
        }
    }

    @Test
    fun `a key counts until its last day, and not at all when that day cannot be read`() {
        assertEquals(setOf("list"), trusted(""))
        assertEquals(setOf("list"), trusted(""","not_after":"2026-12-20T00:00:01Z""""))
        assertEquals(setOf("list"), trusted(""","not_after":"2026-12-20T01:00:01+01:00""""))
        for (past in listOf("2026-12-20T00:00:00Z", "2026-12-19T23:59:59Z", "2027-06-01", "soon", "")) {
            assertEquals(emptySet<String>(), trusted(""","not_after":"$past""""), past)
        }
    }

    @Test
    fun `a revocation holds beside a key whose last day cannot be read`() {
        val keys = """"keys":[${list.listed(
            status = "revoked",
        )},${TestSigner("next").listed(""","not_after":"soon"""")}]"""
        val set = SignedList.keys(root.sign("keys", keys), mapOf("root" to root.key), TestSigner.NOW)
        assertEquals(emptySet<String>(), set?.keys?.keys)
    }

    @Test
    fun `a list from the future is refused, five minutes of clock difference are not`() {
        val file = list.sign("servers", """"entries":[]""")
        fun at(now: Instant) = SignedList.servers(file, mapOf("list" to list.key), now)
        assertNotNull(at(TestSigner.NOW - Duration.ofMinutes(5)))
        assertNull(at(TestSigner.NOW - Duration.ofMinutes(5) - Duration.ofSeconds(1)))
    }

    @Test
    fun `only the list asked for, in the version known, is accepted`() {
        val keys = mapOf("list" to list.key)
        assertNull(SignedList.servers(list.sign("search", """"entries":[]"""), keys, TestSigner.NOW))
        assertNull(SignedList.servers(list.sign("servers", """"entries":[]""", version = 2), keys, TestSigner.NOW))
        assertNull(SignedList.servers("<html>", keys, TestSigner.NOW))
        assertNull(SignedList.servers("""{"payload":"e30","signatures":[]}""", keys, TestSigner.NOW))
        assertNull(SignedList.servers("""{"payload":"no base64url!","signatures":[]}""", keys, TestSigner.NOW))
    }
}

/** Signs lists as the directory does, with a key made for the test and called [kid]. */
internal class TestSigner(private val kid: String) {
    private val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    /** The key's 32 raw bytes: the end of its X.509 form. */
    val key: ByteArray = pair.public.encoded.let { it.copyOfRange(it.size - 32, it.size) }
    val encodedKey: String = base64(key)

    /** This key as `keys.json` names it. */
    fun listed(more: String = "", status: String = "active"): String =
        """{"kid":"$kid","alg":"Ed25519","public_key":"$encodedKey","status":"$status"$more}"""

    fun sign(list: String, content: String, serial: Long = 1, version: Int = 1): String {
        val payload = """{"list":"$list","version":$version,"serial":$serial,"issued_at":"$NOW",$content}"""
            .toByteArray()
        val signature = Signature.getInstance("Ed25519").run {
            initSign(pair.private)
            update(payload)
            sign()
        }
        return """{"payload":"${base64(payload)}","signatures":[{"kid":"$kid","alg":"Ed25519",""" +
            """"sig":"${base64(signature)}"}]}"""
    }

    companion object {
        /** When every list is made. */
        val NOW: Instant = Instant.parse("2026-12-20T00:00:00Z")

        private fun base64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
