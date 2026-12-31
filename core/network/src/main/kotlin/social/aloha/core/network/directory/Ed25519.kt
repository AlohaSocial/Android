// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.directory

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Checks Ed25519 signatures (RFC 8032). Android's own providers know the algorithm from API 33 on; this serves
 * every version the app runs on. It only verifies, so nothing in it is secret and no step has to take constant time.
 */
internal object Ed25519 {
    private const val KEY_BYTES = 32
    private const val SIGNATURE_BYTES = 64

    private val P = BigInteger.ONE.shiftLeft(255) - BigInteger.valueOf(19)
    private val ORDER = BigInteger.ONE.shiftLeft(252) + BigInteger("27742317777372353535851937790883648493")
    private val D = (BigInteger.valueOf(-121665) * BigInteger.valueOf(121666).modInverse(P)).mod(P)
    private val SQRT_OF_MINUS_ONE = BigInteger.valueOf(2).modPow((P - BigInteger.ONE).shiftRight(2), P)

    /** (P + 3) / 8: a candidate for a square root modulo P is the number to this power. */
    private val ROOT_EXPONENT = (P + BigInteger.valueOf(3)).shiftRight(3)

    /** A point in extended homogeneous coordinates: x = X/Z, y = Y/Z, xy = T/Z. */
    private class Point(val x: BigInteger, val y: BigInteger, val z: BigInteger, val t: BigInteger) {
        operator fun plus(other: Point): Point {
            val a = (y - x) * (other.y - other.x) % P
            val b = (y + x) * (other.y + other.x) % P
            val c = t * other.t % P * D.shiftLeft(1) % P
            val d = z * other.z.shiftLeft(1) % P
            val e = b - a
            val f = d - c
            val g = d + c
            val h = b + a
            return Point((e * f).mod(P), (g * h).mod(P), (f * g).mod(P), (e * h).mod(P))
        }

        operator fun times(scalar: BigInteger): Point {
            var sum = NEUTRAL
            for (bit in scalar.bitLength() - 1 downTo 0) {
                sum += sum
                if (scalar.testBit(bit)) sum += this
            }
            return sum
        }

        fun negated() = Point(P - x, y, z, P - t)

        fun encoded(): ByteArray {
            val inverse = z.modInverse(P)
            val affineX = (x * inverse).mod(P)
            return littleEndian((y * inverse).mod(P)).also {
                if (affineX.testBit(0)) it[KEY_BYTES - 1] = (it[KEY_BYTES - 1].toInt() or SIGN_BIT).toByte()
            }
        }
    }

    private const val SIGN_BIT = 0x80
    private val NEUTRAL = Point(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)
    private val BASE = checkNotNull(
        point((BigInteger.valueOf(4) * BigInteger.valueOf(5).modInverse(P)).mod(P), odd = false),
    )

    /** Whether [signature] is [publicKey]'s over exactly [message]. */
    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != KEY_BYTES || signature.size != SIGNATURE_BYTES) return false
        val commitment = signature.copyOfRange(0, KEY_BYTES)
        val s = number(signature.copyOfRange(KEY_BYTES, SIGNATURE_BYTES))
        val key = decoded(publicKey)
        if (key == null || s >= ORDER) return false
        val hash = MessageDigest.getInstance("SHA-512").run {
            update(commitment)
            update(publicKey)
            digest(message)
        }
        val expected = BASE * s + key.negated() * number(hash).mod(ORDER)
        return expected.encoded().contentEquals(commitment)
    }

    private fun decoded(bytes: ByteArray): Point? {
        val number = number(bytes)
        return point(number.clearBit(P.bitLength()), odd = number.testBit(P.bitLength()))
    }

    /** The point at [y] whose x is [odd]; null where the curve has none. */
    private fun point(y: BigInteger, odd: Boolean): Point? {
        if (y >= P) return null
        val square = y * y
        val target = (square - BigInteger.ONE) * (D * square + BigInteger.ONE).modInverse(P)
        val root = target.modPow(ROOT_EXPONENT, P)
        val x = listOf(root, (root * SQRT_OF_MINUS_ONE).mod(P)).firstOrNull { (it * it - target).mod(P).signum() == 0 }
        return when {
            x == null || (x.signum() == 0 && odd) -> null
            else -> (if (x.testBit(0) == odd) x else P - x).let { Point(it, y, BigInteger.ONE, (it * y).mod(P)) }
        }
    }

    private fun number(littleEndian: ByteArray) = BigInteger(1, littleEndian.reversedArray())

    private fun littleEndian(number: BigInteger): ByteArray =
        ByteArray(KEY_BYTES) { number.shiftRight(it * Byte.SIZE_BITS).toByte() }
}
