// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import java.time.Instant
import kotlin.math.pow
import kotlin.random.Random

/**
 * One server of the Aloha Directory's list. What the directory leaves out is empty or 0.
 *
 * @property hostingCountry where the server stands, as a country code; [operatorCountry] is where who runs it sits.
 * @property bluesky whether the server works with Bluesky; false too where the directory does not say.
 * @property share how large this server's share of the newcomers is to be, against the others'.
 */
public data class DirectoryServer(
    val domain: String,
    val name: String = domain,
    val summary: String = "",
    val description: String = "",
    val languages: List<String> = emptyList(),
    val hostingCountry: String = "",
    val operatorCountry: String = "",
    val operatorName: String = "",
    val operatorWebsite: String? = null,
    val moderators: Int = 0,
    val responseHours: Int = 0,
    val termsUrl: String? = null,
    val privacyUrl: String? = null,
    val rules: List<String> = emptyList(),
    val minimumAge: Int = 0,
    val storageMegabytes: Int = 0,
    val needsApproval: Boolean = false,
    val needsEmail: Boolean = false,
    val signUpOpen: Boolean = false,
    val places: Places = Places.Unknown,
    val featured: Boolean = false,
    val bluesky: Boolean = false,
    val share: Double = 1.0,
) {
    /** How many free accounts are left, in the directory's words. */
    public enum class Places { Plenty, Few, Full, Unknown }

    /** Whether a newcomer can get a free account there. */
    val isOpen: Boolean get() = signUpOpen && places != Places.Full

    /** Whether [language], a code like `de`, is one of its languages. */
    public fun speaks(language: String): Boolean =
        languages.any { it.substringBefore('-').equals(language, ignoreCase = true) }
}

/** The Aloha Directory's list, its signature already checked. */
public data class DirectoryList(val serial: Long, val issuedAt: Instant, val servers: List<DirectoryServer>) {
    /**
     * The servers with free accounts in the order to show them: those that speak [language] first, featured ones
     * before the rest, and by chance within that, so that newcomers spread over the servers. The chance follows
     * the directory's weights and favours servers in [country].
     */
    public fun offer(language: String, country: String, random: Random = Random.Default): List<DirectoryServer> =
        servers.filter { it.isOpen }
            .map { server ->
                val near = country.isNotEmpty() && server.hostingCountry.equals(country, ignoreCase = true)
                val weight = server.share * if (near) 2 else 1
                Triple(server, random.nextDouble().pow(1 / weight), !server.speaks(language))
            }
            .sortedWith(compareBy({ it.third }, { !it.first.featured }, { -it.second }))
            .map { it.first }
}
