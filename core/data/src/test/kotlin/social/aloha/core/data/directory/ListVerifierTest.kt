// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.directory

import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ListVerifierTest {
    private val now = DirectoryFixtures.now
    private val verifier = ListVerifier(jdkEd25519)
    private val roots = DirectoryFixtures.testRoot.mapValues { ListVerifier.publicKey(it.value) }

    private fun keys(name: String = "keys.json") = verifier.keySet(DirectoryFixtures.bytes(name), roots)

    private fun servers(name: String) = verifier.serverList(DirectoryFixtures.bytes(name), keys().trusted(now))

    private fun refused(block: () -> Unit) {
        assertThrows(ListRefusedException::class.java) { block() }
    }

    /** An envelope as the test list, with [payload] and [signatures] in place of its own. */
    private fun envelope(payload: String, signatures: String): ByteArray =
        """{"payload":"$payload","signatures":[$signatures]}""".encodeToByteArray()

    @Test
    fun `a list signed by a key the root vouches for is read`() {
        val list = servers("servers.json")
        assertEquals(1_794_621_724, list.head.serial)
        assertEquals(
            listOf("atelier.example.com", "full.example.org", "hallo.example.org", "reef.example.net"),
            list.servers.map { it.domain },
        )
        list.head.requireAcceptable(servers("servers-older.json").head, now)
    }

    @Test
    fun `a payload that was changed is refused`() = refused { servers("servers-tampered.json") }

    @Test
    fun `keys signed by another root are refused, whatever name it goes by`() {
        val other = ListVerifier.publicKey(ALOHA_ROOTS.values.single())
        refused { verifier.keySet(DirectoryFixtures.bytes("keys.json"), mapOf("test-root" to other)) }
        refused { verifier.keySet(DirectoryFixtures.bytes("live-keys.json"), roots) }
    }

    @Test
    fun `the directory's own lists verify with the pinned root key`() {
        val pinned = ALOHA_ROOTS.mapValues { ListVerifier.publicKey(it.value) }
        val live = verifier.keySet(DirectoryFixtures.bytes("live-keys.json"), pinned)
        val list = verifier.serverList(
            DirectoryFixtures.bytes("live-servers.json"),
            live.trusted(DirectoryFixtures.liveNow),
        )
        list.head.requireAcceptable(null, DirectoryFixtures.liveNow)
        assertEquals(emptyList<DirectoryServer>(), list.servers)
    }

    @Test
    fun `a serial that is not higher is refused, the list kept itself is not`() {
        val kept = servers("servers.json").head
        refused { servers("servers-older.json").head.requireAcceptable(kept, now) }
        kept.requireAcceptable(servers("servers.json").head, now)
        val sameSerial = ListHead("other".encodeToByteArray(), kept.serial, kept.issuedAt, kept.expiresAt)
        refused { sameSerial.requireAcceptable(kept, now) }
    }

    @Test
    fun `a list from the future is refused, five minutes of clock difference are not`() {
        val head = servers("servers.json").head
        head.requireAcceptable(null, head.issuedAt.minus(Duration.ofMinutes(5)))
        refused { head.requireAcceptable(null, head.issuedAt.minus(Duration.ofMinutes(6))) }
    }

    @Test
    fun `a list serves for 90 days`() {
        val head = servers("servers.json").head
        assertFalse(head.tooOld(head.issuedAt.plus(Duration.ofDays(90))))
        assertTrue(head.tooOld(head.issuedAt.plus(Duration.ofDays(90)).plusSeconds(1)))
    }

    @Test
    fun `a revoked key vouches for nothing`() {
        assertEquals(setOf("test-list-a"), keys().trusted(now).keys)
        val revoked = keys("keys-revoked.json").trusted(now)
        assertEquals(emptySet<String>(), revoked.keys)
        refused { verifier.serverList(DirectoryFixtures.bytes("servers.json"), revoked) }
    }

    @Test
    fun `a key counts until its last day, and not at all when that day cannot be read`() {
        val signs = ListVerifier { _, _, _ -> true }
        fun trusted(notAfter: String): Set<String> {
            val key = """{"alg":"Ed25519","kid":"a","public_key":"${"A".repeat(43)}","status":"active"$notAfter}"""
            return signs.keySet(signed(keys = key), roots).trusted(now).keys
        }
        assertEquals(setOf("a"), trusted(""))
        assertEquals(setOf("a"), trusted(""","not_after":"2026-11-14T02:02:04Z""""))
        assertEquals(emptySet<String>(), trusted(""","not_after":"2026-11-14T02:02:03Z""""))
        assertEquals(emptySet<String>(), trusted(""","not_after":"soon""""))
        assertEquals(emptySet<String>(), trusted(""","not_after":7"""))
    }

    @Test
    fun `an envelope of another shape is refused before anything in it is read`() {
        refused { verifier.keySet("<html>".encodeToByteArray(), roots) }
        refused { verifier.keySet(envelope("e30", ""), roots) }
        refused { verifier.keySet(envelope("e30", List(9) { SIGNATURE }.joinToString()), roots) }
        refused { verifier.keySet(envelope("no base64url!", SIGNATURE), roots) }
        refused { verifier.keySet(ByteArray(ListVerifier.MAX_ENVELOPE_BYTES + 1) { ' '.code.toByte() }, roots) }
    }

    @Test
    fun `only the list asked for, in the version known, is accepted`() {
        val signs = ListVerifier { _, _, _ -> true }
        assertEquals(1, signs.keySet(signed(), roots).head.serial)
        refused { signs.serverList(signed(), roots) }
        refused { signs.keySet(signed(version = 2), roots) }
        refused { signs.keySet(signed(serial = 0), roots) }
        refused { signs.keySet(signed(issued = "yesterday"), roots) }
    }

    private fun signed(
        keys: String = "",
        version: Int = 1,
        serial: Int = 1,
        issued: String = "2026-11-14T02:02:04Z",
    ): ByteArray {
        val payload = """{"list":"keys","version":$version,"serial":$serial,"issued_at":"$issued",""" +
            """"expires_at":"2027-11-14T02:02:04Z","keys":[$keys],"later":{"unknown":[1]}}"""
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(payload.encodeToByteArray())
        return envelope(encoded, SIGNATURE)
    }

    private companion object {
        val SIGNATURE = """{"kid":"test-root","alg":"Ed25519","sig":"${"A".repeat(86)}"}"""
    }
}
