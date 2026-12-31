// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.directory

import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.EdECPublicKey
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Against the JDK's own Ed25519, which the tests' JVM has and the oldest Android versions do not. */
class Ed25519Test {
    private val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    /** The key's 32 raw bytes: the end of its X.509 form. */
    private val key = pair.public.encoded.let { it.copyOfRange(it.size - 32, it.size) }

    private fun sign(message: ByteArray) = Signature.getInstance("Ed25519").run {
        initSign(pair.private)
        update(message)
        sign()
    }

    @Test
    fun `the raw key is the one the JDK describes`() {
        val point = (pair.public as EdECPublicKey).point
        assertEquals(point.isXOdd, key.last() < 0)
    }

    @Test
    fun `a signature verifies over exactly its message, with exactly its key`() {
        val random = Random(1)
        repeat(100) { size ->
            val message = random.nextBytes(size)
            val signature = sign(message)
            assertTrue(Ed25519.verify(key, message, signature))
            assertFalse(Ed25519.verify(key, message + 0, signature))
            val at = random.nextInt(signature.size)
            val altered = signature.copyOf().also { it[at] = (it[at].toInt() xor (1 shl random.nextInt(8))).toByte() }
            assertFalse(Ed25519.verify(key, message, altered))
            val otherKey = key.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
            assertFalse(Ed25519.verify(otherKey, message, signature))
        }
    }

    @Test
    fun `RFC 8032's first test vector verifies`() {
        val public = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a".hexToByteArray()
        val signature = (
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46b" +
                "d25bf5f0595bbe24655141438e7a100b"
            ).hexToByteArray()
        assertTrue(Ed25519.verify(public, ByteArray(0), signature))
    }

    @Test
    fun `a scalar raised by the group order, and input of the wrong size, are refused`() {
        val message = "list".toByteArray()
        val signature = sign(message)
        val order = "edd3f55c1a631258d69cf7a2def9de1400000000000000000000000000000010".hexToByteArray()
        var carry = 0
        val raised = signature.copyOf()
        for (i in order.indices) {
            val sum = (signature[32 + i].toInt() and 0xff) + (order[i].toInt() and 0xff) + carry
            raised[32 + i] = sum.toByte()
            carry = sum shr 8
        }
        assertFalse(Ed25519.verify(key, message, raised))
        assertFalse(Ed25519.verify(key, message, signature.copyOf(63)))
        assertFalse(Ed25519.verify(key.copyOf(31), message, signature))
        assertArrayEquals(signature, sign(message))
    }
}
