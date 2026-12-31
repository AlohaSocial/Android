// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.directory

import java.security.KeyPairGenerator
import java.security.Signature
import java.time.Instant
import java.util.Base64
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import social.aloha.core.model.DirectoryServer

class SignedListTest {
    private val list = TestSigner("list")

    private fun servers(entry: String): List<DirectoryServer> = checkNotNull(
        SignedList.servers(list.sign("servers", """"entries":[$entry]"""), mapOf("list" to list.key), TestSigner.NOW),
    ).servers

    private fun server(more: String = ""): DirectoryServer = servers("""{"domain":"a.example"$more}""").single()

    @Test
    fun `Bluesky is said to work only where the list says so`() {
        assertTrue(server(""","atproto":{"enabled":true,"handle_example":"alice.a.example"}""").bluesky)
        assertFalse(server(""","atproto":{"enabled":false}""").bluesky)
        assertFalse(server(""","atproto":{}""").bluesky)
        assertFalse(server().bluesky)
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
