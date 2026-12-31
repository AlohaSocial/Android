// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.directory

import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A server the Aloha Directory lists. Its texts were written by whoever runs it: they are plain text of a
 * bounded length, its links are https, and its [domain] is a plain host name.
 *
 * @property languages language tags, as the server names them.
 * @property country where it is hosted, as an ISO 3166 code.
 * @property places how much room it has; null where the list does not say.
 */
public data class DirectoryServer(
    val domain: String,
    val name: String,
    val joining: Joining,
    val places: Places? = null,
    val bluesky: Boolean = false,
    val description: String = "",
    val languages: List<String> = emptyList(),
    val country: String? = null,
    val operator: String? = null,
    val termsUrl: String? = null,
    val privacyUrl: String? = null,
    val featured: Boolean = false,
    internal val score: Double = 1.0,
) {
    /** Whether somebody can create an account there now, as far as the list knows. */
    val joinable: Boolean get() = (joining == Joining.Open || joining == Joining.Approval) && places != Places.Full
}

/** How a server takes new accounts. */
public enum class Joining {
    Open,

    /** An administrator approves each new account. */
    Approval,
    Closed,

    /** The directory has not heard from the server for hours. */
    Unavailable,
}

/** How many more accounts a server has room for, as the directory rounds it. */
public enum class Places { Plenty, Some, Few, Full }

/**
 * The order the list is shown in: servers that can be joined first, then those that speak [language], then the
 * featured, then by the weight the directory gives them, then by name.
 */
public fun List<DirectoryServer>.ranked(language: String): List<DirectoryServer> = sortedWith(
    compareByDescending<DirectoryServer> { it.joinable }
        .thenByDescending { it.speaks(language) }
        .thenByDescending { it.featured }
        .thenByDescending { it.score }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        .thenBy { it.domain },
)

private fun DirectoryServer.speaks(language: String): Boolean {
    val wanted = Locale.forLanguageTag(language).language
    return languages.any { Locale.forLanguageTag(it).language == wanted }
}

/** An entry of `servers.json`; what it does not name here is ignored. */
@Serializable
internal class EntryDto(
    val domain: String,
    val signup: SignupDto,
    val name: String = "",
    val description: String = "",
    val languages: List<String> = emptyList(),
    val region: RegionDto = RegionDto(),
    val operator: OperatorDto = OperatorDto(),
    @SerialName("terms_url") val termsUrl: String = "",
    @SerialName("privacy_url") val privacyUrl: String = "",
    val atproto: AtprotoDto = AtprotoDto(),
    val state: String = "",
    val weight: Double = 1.0,
    val balance: Double = 1.0,
)

@Serializable
internal class SignupDto(val state: String = "", val mode: String = "", val capacity: String = "")

@Serializable
internal class RegionDto(val hosting: String = "")

@Serializable
internal class OperatorDto(val name: String = "")

/** Missing, or anything but `true`, means the server does not support Bluesky. */
@Serializable
internal class AtprotoDto(val enabled: Boolean = false)

/** The server this entry describes; null where its domain is no plain host name. */
internal fun EntryDto.toServer(): DirectoryServer? {
    val host = domain.lowercase(Locale.ROOT).takeIf(::isHostName) ?: return null
    return DirectoryServer(
        domain = host,
        name = plainText(name, NAME_LENGTH).ifEmpty { host },
        joining = signup.joining(),
        places = if (state == "full") Places.Full else signup.places(),
        bluesky = atproto.enabled,
        description = plainText(description, DESCRIPTION_LENGTH),
        languages = languages.filter(LANGUAGE_TAG::matches).take(MAX_LANGUAGES),
        country = region.hosting.takeIf(COUNTRY::matches),
        operator = plainText(operator.name, NAME_LENGTH).ifEmpty { null },
        termsUrl = secureUrl(termsUrl),
        privacyUrl = secureUrl(privacyUrl),
        featured = state == "featured",
        score = weight.coerceIn(MIN_WEIGHT, MAX_WEIGHT) * balance.coerceIn(MIN_BALANCE, 1.0),
    )
}

/** Without a mode the list knows, a person has to expect an approval: open is said only where the list says it. */
private fun SignupDto.joining(): Joining = when (state) {
    "open" -> if (mode == "open") Joining.Open else Joining.Approval
    "unavailable" -> Joining.Unavailable
    else -> Joining.Closed
}

private fun SignupDto.places(): Places? = when (capacity) {
    "plenty" -> Places.Plenty
    "some" -> Places.Some
    "few" -> Places.Few
    "full" -> Places.Full
    else -> null
}

/** A name of at least two labels whose last is no number: no address, no port, no path, no user. */
internal fun isHostName(text: String): Boolean = text.length <= MAX_HOST && HOST_NAME.matches(text)

/** [text] where it is an https link to a named host, without a user or a password in it. */
private fun secureUrl(text: String): String? = text.takeIf { it.length <= MAX_URL }?.toHttpUrlOrNull()
    ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() && isHostName(it.host) }
    ?.toString()

/** [text] on one line, without what could reorder the text around it, cut after [limit] characters. */
internal fun plainText(text: String, limit: Int): String {
    val line = text.replace(REORDERING, "").replace(BREAKS, " ").trim()
    if (line.codePointCount(0, line.length) <= limit) return line
    return line.substring(0, line.offsetByCodePoints(0, limit)).trimEnd() + "…"
}

private val HOST_NAME = Regex("""([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]([a-z0-9-]{0,61}[a-z0-9])?""")
private val LANGUAGE_TAG = Regex("""[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8}){0,4}""")
private val COUNTRY = Regex("[A-Z]{2}")
private val REORDERING = Regex("[\\u202A-\\u202E\\u2066-\\u2069]")
private val BREAKS = Regex("""[\p{Cc}\p{Z}]+""")
private const val NAME_LENGTH = 80
private const val DESCRIPTION_LENGTH = 400
private const val MAX_LANGUAGES = 12
private const val MAX_HOST = 253
private const val MAX_URL = 2048
private const val MIN_WEIGHT = 0.5
private const val MAX_WEIGHT = 2.0
private const val MIN_BALANCE = 0.25
