// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.directory

import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Base64
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** Checks Ed25519 signatures (RFC 8032). The app provides it, from the library it has. */
public fun interface Ed25519Verifier {
    /** Whether [signature], of 64 bytes, over exactly [message] belongs to [publicKey], of 32 raw bytes. */
    public fun verifies(signature: ByteArray, message: ByteArray, publicKey: ByteArray): Boolean
}

/** A list that does not verify; nothing of it is used. */
internal class ListRefusedException(message: String, cause: Exception? = null) : Exception(message, cause)

/** What every signed list says about itself; [payload] is the exact bytes that were signed. */
internal class ListHead(val payload: ByteArray, val serial: Long, val issuedAt: Instant, val expiresAt: Instant) {
    /** Refuses a list issued in the future, or, beside [kept], one that is not newer: a replay of an old one. */
    fun requireAcceptable(kept: ListHead?, now: Instant) {
        if (issuedAt > now + CLOCK_SKEW) refuse("issued in the future")
        // the list kept, signed again as in a key rotation, is still the list kept
        if (kept != null && serial <= kept.serial && !payload.contentEquals(kept.payload)) refuse("serial not higher")
    }

    /** Whether it is too old to suggest servers from. */
    fun tooOld(now: Instant): Boolean = issuedAt + USABLE < now

    private companion object {
        val CLOCK_SKEW: Duration = Duration.ofMinutes(5)
        val USABLE: Duration = Duration.ofDays(90)
    }
}

/** The list keys the directory's root key vouches for. */
internal class KeySet(val head: ListHead, private val keys: List<ListKey>) {
    /** The keys that count at [now], by their id; a set may have none left, once every key was revoked. */
    fun trusted(now: Instant): Map<String, ByteArray> =
        keys.filter { it.notAfter == null || it.notAfter >= now }.associate { it.kid to it.publicKey }
}

internal class ListKey(val kid: String, val publicKey: ByteArray, val notAfter: Instant?)

internal class ServerList(val head: ListHead, val servers: List<DirectoryServer>)

/**
 * Opens the lists of the Aloha Directory, as the directory's `docs/lists.md` asks of every client: the signature
 * is checked over the exact payload bytes before anything in them is read.
 */
internal class ListVerifier(private val ed25519: Ed25519Verifier) {
    /** `keys.json`, signed by one of [roots]. */
    fun keySet(envelope: ByteArray, roots: Map<String, ByteArray>): KeySet {
        val (head, payload) = open(envelope, roots, "keys")
        val keys = payload.keys ?: refuse("no keys")
        return KeySet(head, keys.filter { it.alg == ED25519 && it.status == "active" }.mapNotNull { it.toKey() })
    }

    /** `servers.json`, signed by one of [listKeys]; an entry of another shape is left out. */
    fun serverList(envelope: ByteArray, listKeys: Map<String, ByteArray>): ServerList {
        val (head, payload) = open(envelope, listKeys, "servers")
        val entries = payload.entries ?: refuse("no entries")
        return ServerList(head, entries.mapNotNull(::server).distinctBy { it.domain })
    }

    private fun open(envelope: ByteArray, trusted: Map<String, ByteArray>, list: String): Pair<ListHead, PayloadDto> {
        val signed = signedPayload(envelope, trusted)
        val payload = decode(PayloadDto.serializer(), signed)
        if (payload.list != list) refuse("another list")
        if (payload.version != 1) refuse("unknown version")
        if (payload.serial < 1) refuse("no serial")
        val issued = instant(payload.issuedAt) ?: refuse("unreadable date")
        val expires = instant(payload.expiresAt) ?: refuse("unreadable date")
        return ListHead(signed, payload.serial, issued, expires) to payload
    }

    private fun signedPayload(envelope: ByteArray, trusted: Map<String, ByteArray>): ByteArray {
        if (envelope.size > MAX_ENVELOPE_BYTES) refuse("too large")
        val signed = decode(EnvelopeDto.serializer(), envelope)
        if (signed.signatures.size !in 1..MAX_SIGNATURES) refuse("wrong number of signatures")
        val payload = base64Url(signed.payload) ?: refuse("payload not base64url")
        // a signature by an unknown or revoked key is passed over: another may still be valid
        if (signed.signatures.none { it.verifies(payload, trusted) }) refuse("no valid signature of a trusted key")
        return payload
    }

    private fun SignatureDto.verifies(payload: ByteArray, trusted: Map<String, ByteArray>): Boolean {
        val key = trusted[kid]?.takeIf { alg == ED25519 } ?: return false
        val signature = base64Url(sig)?.takeIf { it.size == SIGNATURE_BYTES } ?: return false
        return ed25519.verifies(signature, payload, key)
    }

    private fun KeyDto.toKey(): ListKey? {
        val until = when (notAfter) {
            null -> null

            // a date that cannot be read does not prove that the key still counts
            else -> (notAfter as? JsonPrimitive)?.let { instant(it.content) } ?: return null
        }
        return ListKey(kid, publicKey(publicKey), until)
    }

    private fun server(entry: JsonElement): DirectoryServer? = try {
        JSON.decodeFromJsonElement(EntryDto.serializer(), entry).toServer()
    } catch (_: IllegalArgumentException) {
        null
    }

    internal companion object {
        const val MAX_ENVELOPE_BYTES = 8_000_000
        private const val MAX_SIGNATURES = 8
        private const val SIGNATURE_BYTES = 64
        private const val KEY_BYTES = 32
        private const val ED25519 = "Ed25519"
        private val BASE64_URL = Regex("[A-Za-z0-9_-]*")
        private val JSON = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            coerceInputValues = true
        }

        /** A public key as it is pinned or listed: base64url of 32 raw bytes. */
        fun publicKey(encoded: String): ByteArray =
            base64Url(encoded)?.takeIf { it.size == KEY_BYTES } ?: refuse("not a public key")

        private fun base64Url(text: String): ByteArray? = try {
            text.takeIf(BASE64_URL::matches)?.let(Base64.getUrlDecoder()::decode)
        } catch (_: IllegalArgumentException) {
            null
        }

        private fun instant(text: String): Instant? = try {
            OffsetDateTime.parse(text).toInstant()
        } catch (_: DateTimeParseException) {
            null
        }

        private fun <T> decode(shape: DeserializationStrategy<T>, json: ByteArray): T = try {
            JSON.decodeFromString(shape, json.decodeToString())
        } catch (e: SerializationException) {
            throw ListRefusedException("not the JSON expected", e)
        }
    }
}

private fun refuse(why: String): Nothing = throw ListRefusedException(why)

@Serializable
private class EnvelopeDto(val payload: String, val signatures: List<SignatureDto>)

@Serializable
private class SignatureDto(val kid: String, val sig: String, val alg: String = "")

@Serializable
private class PayloadDto(
    val list: String,
    val version: Int,
    val serial: Long,
    @SerialName("issued_at") val issuedAt: String,
    @SerialName("expires_at") val expiresAt: String,
    val keys: List<KeyDto>? = null,
    val entries: List<JsonElement>? = null,
)

@Serializable
private class KeyDto(
    val kid: String,
    @SerialName("public_key") val publicKey: String,
    val alg: String = "",
    val status: String = "",
    @SerialName("not_after") val notAfter: JsonElement? = null,
)
