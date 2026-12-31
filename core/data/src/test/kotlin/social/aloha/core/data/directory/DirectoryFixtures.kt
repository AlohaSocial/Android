// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.directory

import java.math.BigInteger
import java.security.KeyFactory
import java.security.Signature
import java.security.SignatureException
import java.security.spec.EdECPoint
import java.security.spec.EdECPublicKeySpec
import java.security.spec.NamedParameterSpec
import java.time.Instant

/** The lists of `fixtures/directory`: signed with a test root key, and the directory's own of 31 December 2026. */
internal object DirectoryFixtures {
    /** Minutes after the test lists were made. */
    val now: Instant = Instant.parse("2026-11-14T02:02:04Z")
    val liveNow: Instant = Instant.parse("2026-12-31T12:00:00Z")
    val testRoot = mapOf("test-root" to "gTl3Dqh9F19Wo1Rmw0x-zMuNipG07jeiXfYPW4_Js5Q")

    fun bytes(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/directory/$name")) { name }.use { it.readBytes() }
}

/** The JDK's Ed25519, so the lists are checked here by another implementation than the app's. */
internal val jdkEd25519 = Ed25519Verifier { signature, message, publicKey ->
    val number = publicKey.reversedArray()
    val odd = number[0] < 0
    number[0] = (number[0].toInt() and 0x7f).toByte()
    val spec = EdECPublicKeySpec(NamedParameterSpec.ED25519, EdECPoint(odd, BigInteger(1, number)))
    val key = KeyFactory.getInstance("Ed25519", "SunEC").generatePublic(spec)
    try {
        Signature.getInstance("Ed25519", "SunEC").run {
            initVerify(key)
            update(message)
            verify(signature)
        }
    } catch (_: SignatureException) {
        false
    }
}
