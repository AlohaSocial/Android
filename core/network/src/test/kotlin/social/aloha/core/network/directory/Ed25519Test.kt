// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.directory

import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.EdECPublicKey
import java.security.spec.X509EncodedKeySpec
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

    /** Section 7.1, but for the one whose message is a kilobyte long. */
    @Test
    fun `RFC 8032's test vectors verify, and nothing near them does`() {
        for ((key, message, signature) in RFC_8032) {
            assertTrue(Ed25519.verify(key, message, signature))
            assertFalse(Ed25519.verify(key, message + 0, signature))
            for (at in signature.indices) assertFalse(Ed25519.verify(key, message, signature.flipped(at)))
            for (at in key.indices) assertFalse(Ed25519.verify(key.flipped(at), message, signature))
        }
    }

    @Test
    fun `keys and signatures of any other length are refused`() {
        val (key, message, signature) = RFC_8032.first()
        for (size in listOf(0, 31, 33, 64)) assertFalse(Ed25519.verify(key.copyOf(size), message, signature))
        for (size in listOf(0, 32, 63, 65, 128)) assertFalse(Ed25519.verify(key, message, signature.copyOf(size)))
    }

    /** With the neutral point as the key, S = 0 is right for any message, and so would be any multiple of the order. */
    @Test
    fun `S counts only below the group order`() {
        val neutral = point("01")
        fun signature(s: ByteArray) = neutral + s
        assertTrue(Ed25519.verify(neutral, MESSAGE, signature(ByteArray(32))))
        val order = "edd3f55c1a631258d69cf7a2def9de1400000000000000000000000000000010".hexToByteArray()
        assertFalse(Ed25519.verify(neutral, MESSAGE, signature(order)))
        assertFalse(Ed25519.verify(neutral, MESSAGE, signature(ByteArray(32) { -1 })))
        // one below the order is a scalar, though the wrong one here
        val (key, message, signed) = RFC_8032.first()
        assertFalse(Ed25519.verify(key, message, signed.copyOf(32) + order.also { it[0]-- }))
    }

    @Test
    fun `a point written in any way but its own is refused, as key and as R`() {
        val zero = ByteArray(32)
        // y = p and p + 1 stand for 0 and 1; x = 0 has no odd counterpart
        val others =
            listOf(point("ed", "7f", "ff"), point("ee", "7f", "ff"), point("01", "80"), point("ec", "ff", "ff"))
        for (other in others) {
            for (r in SMALL_ORDER + listOf(other)) assertFalse(Ed25519.verify(other, MESSAGE, r + zero))
            for (key in SMALL_ORDER) assertFalse(Ed25519.verify(key, MESSAGE, other + zero))
        }
        // no point of the curve has y = 2
        assertFalse(Ed25519.verify(point("02"), MESSAGE, point("01") + zero))
    }

    /** What no honest signer makes: every small-order point as key and as R, over several messages. */
    @Test
    fun `odd input is judged as the JDK judges it`() {
        val points = SMALL_ORDER + key + sign(MESSAGE).copyOf(32) +
            listOf("ed", "ee", "ef").map { point(it, "7f", "ff") } +
            point("01", "80") + point("ec", "ff", "ff") + point("02") + ByteArray(32) { -1 }
        val scalars = listOf(ByteArray(32), sign(MESSAGE).copyOfRange(32, 64))
        val signatures = points.flatMap { r -> scalars.map { r + it } }
        val inputs = points.flatMap { a ->
            signatures.flatMap { listOf(Triple(a, MESSAGE, it), Triple(a, byteArrayOf(1), it)) }
        }
        val (verified, refused) = inputs.partition { (a, message, signature) -> Ed25519.verify(a, message, signature) }
        fun List<Triple<ByteArray, ByteArray, ByteArray>>.jdkVerified() =
            filter { (a, message, signature) -> jdkVerifies(a, message, signature) }
        assertTrue(verified.size > 1)
        assertEquals(verified, verified.jdkVerified())
        assertEquals(emptyList<Any>(), refused.jdkVerified())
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

    private fun ByteArray.flipped(at: Int) = copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }

    private fun jdkVerifies(key: ByteArray, message: ByteArray, signature: ByteArray): Boolean = try {
        Signature.getInstance("Ed25519").run {
            initVerify(KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(X509_PREFIX + key)))
            update(message)
            verify(signature)
        }
    } catch (_: GeneralSecurityException) {
        false
    }

    private companion object {
        val MESSAGE = "list".toByteArray()

        /** What an Ed25519 key's X.509 form starts with. */
        val X509_PREFIX = "302a300506032b6570032100".hexToByteArray()

        /** 32 bytes, little endian: [first], then [between] up to [last]. */
        fun point(first: String, last: String = "00", between: String = "00") =
            (first + between.repeat(30) + last).hexToByteArray()

        /** The eight points whose order divides the cofactor, each as it is written. */
        val SMALL_ORDER = listOf(
            point("01"),
            point("ec", "7f", "ff"),
            point("00"),
            point("00", "80"),
        ) + listOf(
            "26e8958fc2b227b045c3f489f2ef98f0d5dfac05d3c63339b13802886d53fc05",
            "26e8958fc2b227b045c3f489f2ef98f0d5dfac05d3c63339b13802886d53fc85",
            "c7176a703d4dd84fba3c0b760d10670f2a2053fa2c39ccc64ec7fd7792ac037a",
            "c7176a703d4dd84fba3c0b760d10670f2a2053fa2c39ccc64ec7fd7792ac03fa",
        ).map { it.hexToByteArray() }

        /** Public key, message and signature. */
        val RFC_8032 = listOf(
            Triple(
                "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
                "",
                "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155" +
                    "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
            ),
            Triple(
                "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c",
                "72",
                "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da" +
                    "085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00",
            ),
            Triple(
                "fc51cd8e6218a1a38da47ed00230f0580816ed13ba3303ac5deb911548908025",
                "af82",
                "6291d657deec24024827e69c3abe01a30ce548a284743a445e3680d7db5ac3ac" +
                    "18ff9b538d16f290ae67f760984dc6594a7c15e9716ed28dc027beceea1ec40a",
            ),
            Triple(
                "ec172b93ad5e563bf4932c70e1245034c35467ef2efd4d64ebf819683467e2bf",
                "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a" +
                    "2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f",
                "dc2a4459e7369633a52b1bf277839a00201009a3efbf3ecb69bea2186c26b589" +
                    "09351fc9ac90b3ecfdfbc7c66431e0303dca179c138ac17ad9bef1177331a704",
            ),
        ).map { (key, message, signature) ->
            Triple(key.hexToByteArray(), message.hexToByteArray(), signature.hexToByteArray())
        }
    }
}
