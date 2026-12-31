// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.directory

import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Base64
import java.util.Locale
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import social.aloha.core.model.DirectoryList
import social.aloha.core.model.DirectoryServer
import social.aloha.core.network.AlohaJson

/** The keys that may sign a server list, by key id. */
internal class DirectoryKeys(val serial: Long, val keys: Map<String, ByteArray>)

/**
 * Reads the directory's signed files (`docs/lists.md` of the aloha-directory repository). What is trusted is the
 * signature, never where a file came from: a root key pinned in the app signs `keys.json`, and a key named there
 * signs `servers.json`. The signature covers the payload's exact bytes, so it is checked before they are read.
 */
internal object SignedList {
    /** The active keys of [file]; null when none of [roots] signed it. [kept] as for [header]. */
    fun keys(file: String, roots: Map<String, ByteArray>, now: Instant, kept: Boolean = false): DirectoryKeys? =
        reading {
            val payload = open(file, roots) ?: return null
            val header = header(payload, "keys", now, kept) ?: return null
            val active = decode(KeysPayload.serializer(), payload).keys.filter { key ->
                key.alg == ALGORITHM && key.status == "active" && key.countsAt(now)
            }
            DirectoryKeys(header.serial, active.associate { it.kid to bytes(it.publicKey) })
        }

    /** The servers of [file]; null when none of [keys] signed it. [kept] as for [header]. */
    fun servers(file: String, keys: Map<String, ByteArray>, now: Instant, kept: Boolean = false): DirectoryList? =
        reading {
            val payload = open(file, keys) ?: return null
            val header = header(payload, "servers", now, kept) ?: return null
            val entries = decode(ServersPayload.serializer(), payload).entries
            DirectoryList(header.serial, Instant.parse(header.issuedAt), entries.mapNotNull(::server))
        }

    /** One entry this version cannot read is left out, and hides none of the others. */
    private fun server(entry: JsonElement): DirectoryServer? = reading {
        AlohaJson.decodeFromJsonElement(ServerDto.serializer(), entry).toDomain()
    }

    fun bytes(base64Url: String): ByteArray = Base64.getUrlDecoder().decode(base64Url)

    private fun open(file: String, keys: Map<String, ByteArray>): ByteArray? {
        val envelope = AlohaJson.decodeFromString(Envelope.serializer(), file)
        val payload = bytes(envelope.payload)
        return payload.takeIf {
            envelope.signatures.any { signature ->
                val key = keys[signature.kid]
                signature.alg == ALGORITHM && key != null && Ed25519.verify(key, payload, bytes(signature.sig))
            }
        }
    }

    /**
     * Null for another list, or one from the future. The date of a [kept] file was judged when it was accepted: a
     * clock set back since does not drop it, and with it the serial that keeps older lists out.
     */
    private fun header(payload: ByteArray, list: String, now: Instant, kept: Boolean): Header? =
        decode(Header.serializer(), payload).takeIf {
            it.list == list && it.version == 1 && (kept || Instant.parse(it.issuedAt) <= now + CLOCK_SKEW)
        }

    private fun <T> decode(serializer: KSerializer<T>, payload: ByteArray): T =
        AlohaJson.decodeFromString(serializer, payload.decodeToString())

    /** Null for anything that is not in the shape the directory documents. */
    private inline fun <T> reading(read: () -> T?): T? = try {
        read()
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: DateTimeParseException) {
        null
    }

    /** Until its last day, if it has one. A date that cannot be read does not prove that the key still counts. */
    private fun KeysPayload.Key.countsAt(now: Instant): Boolean = try {
        notAfter == null || OffsetDateTime.parse(notAfter).toInstant() > now
    } catch (_: DateTimeParseException) {
        false
    }

    private const val ALGORITHM = "Ed25519"

    /** How far ahead of this device's clock a list may have been issued. */
    private val CLOCK_SKEW = Duration.ofMinutes(5)
}

@Serializable
private class Envelope(val payload: String, val signatures: List<Signature>) {
    @Serializable
    class Signature(val kid: String, val alg: String, val sig: String)
}

@Serializable
private class Header(
    val list: String,
    val version: Int,
    val serial: Long,
    @SerialName("issued_at") val issuedAt: String,
)

@Serializable
private class KeysPayload(val keys: List<Key>) {
    @Serializable
    class Key(
        val kid: String,
        val alg: String,
        @SerialName("public_key") val publicKey: String,
        val status: String,
        @SerialName("not_after") val notAfter: String? = null,
    )
}

@Serializable
private class ServersPayload(val entries: List<JsonElement>)

@Serializable
private class ServerDto(
    val domain: String,
    val name: String = "",
    val description: String = "",
    @SerialName("long_description") val longDescription: String = "",
    val languages: List<String> = emptyList(),
    val region: Region = Region(),
    val operator: Operator = Operator(),
    val moderation: Moderation = Moderation(),
    @SerialName("terms_url") val termsUrl: String? = null,
    @SerialName("privacy_url") val privacyUrl: String? = null,
    val rules: List<String> = emptyList(),
    @SerialName("min_age") val minAge: Int = 0,
    val signup: SignUp = SignUp(),
    val account: Space = Space(),
    val atproto: Atproto = Atproto(),
    val state: String = "",
    val weight: Double = 1.0,
    val balance: Double = 1.0,
) {
    @Serializable
    class Region(val hosting: String = "", @SerialName("operator_seat") val operatorSeat: String = "")

    @Serializable
    class Operator(val name: String = "", val website: String? = null)

    @Serializable
    class Moderation(val moderators: Int = 0, @SerialName("response_hours") val responseHours: Int = 0)

    @Serializable
    class SignUp(
        val mode: String = "",
        @SerialName("email_required") val emailRequired: Boolean = false,
        val state: String = "",
        val capacity: String = "",
    )

    @Serializable
    class Space(@SerialName("storage_mb") val storageMb: Int = 0)

    /** Without it, the server does not work with Bluesky. */
    @Serializable
    class Atproto(val enabled: Boolean = false)

    /** Null where the domain is not a plain host name: it becomes an address the app opens. */
    fun toDomain(): DirectoryServer? {
        val host = domain.lowercase(Locale.ROOT).takeIf { HOST_NAME.matches(it) } ?: return null
        return DirectoryServer(
            domain = host,
            name = name.trim().ifEmpty { host },
            summary = description.trim(),
            description = longDescription.trim(),
            languages = languages,
            hostingCountry = region.hosting,
            operatorCountry = region.operatorSeat,
            operatorName = operator.name.trim(),
            operatorWebsite = webPage(operator.website),
            moderators = moderation.moderators,
            responseHours = moderation.responseHours,
            termsUrl = webPage(termsUrl),
            privacyUrl = webPage(privacyUrl),
            rules = rules.map { it.trim() },
            minimumAge = minAge,
            storageMegabytes = account.storageMb,
            needsApproval = signup.mode == "approval",
            needsEmail = signup.emailRequired,
            signUpOpen = signup.state == "open",
            places = places(),
            featured = state == "featured",
            bluesky = atproto.enabled,
            share = positive(weight) * positive(balance),
        )
    }

    private fun places() = when {
        signup.capacity == "full" || state == "full" -> DirectoryServer.Places.Full
        signup.capacity == "plenty" -> DirectoryServer.Places.Plenty
        signup.capacity == "few" -> DirectoryServer.Places.Few
        else -> DirectoryServer.Places.Unknown
    }

    private fun positive(factor: Double) = if (factor > 0) factor else 1.0

    /** Only an https page: the directory's word is no reason to open anything else. */
    private fun webPage(url: String?): String? = url?.toHttpUrlOrNull()?.takeIf { it.isHttps }?.toString()

    companion object {
        /** The last label starts with a letter, which no IP address has. */
        val HOST_NAME = Regex("""([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+[a-z]([a-z0-9-]*[a-z0-9])?""")
    }
}
