// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import java.time.Instant
import kotlinx.serialization.Serializable

/**
 * A server's description of itself: `/api/v2/instance`, with `/api/v1/instance/` folded into the same
 * shape so one persisted type can be fed by either.
 *
 * @property streamingUrl null when there is no streaming. Aloha Social before 0.26.251 says so with an empty
 *   `urls`; later ones announce it whether or not their stream daemon runs, which capability detection asks.
 * @property vapidKey `""` where the server offers no Web Push, as Aloha Social did up to 0.26.278.
 * @property userCount null where unknown, which a server that hides its counts sends as 0 (Aloha Social from
 *   0.26.288, where an administrator can hide them).
 * @property registrationsUrl the sign-up page v2 names as `registrations.url`; null where it names none, and
 *   always from v1. Aloha Social after 0.26.299 names its `/signup` while the sign-up is open.
 * @property apiVersions `{"mastodon": 3}` on a 4.3-compatible server, read instead of a version string
 *   that says nothing on a fork.
 * @property breakReminderMinutes Aloha Social's `configuration.wellbeing.break_reminder_minutes`: after how
 *   many minutes of continuous use the app suggests a break, 0 or less for never;
 *   [BreakReminderClock.DEFAULT_MINUTES] where the server names none, as Mastodon does.
 */
@Serializable
public data class InstanceDescription(
    val domain: String,
    val title: String = "",
    val version: String = "",
    val sourceUrl: String? = null,
    val shortDescription: String = "",
    val description: String = "",
    val thumbnail: String? = null,
    val languages: List<String> = emptyList(),
    val rules: List<InstanceRule> = emptyList(),
    val contactAccount: Account? = null,
    val contactEmail: String? = null,
    val registrationsEnabled: Boolean = false,
    val approvalRequired: Boolean = false,
    val registrationsUrl: String? = null,
    val userCount: Int? = null,
    val statusCount: Int? = null,
    val domainCount: Int? = null,
    val streamingUrl: String? = null,
    val vapidKey: String? = null,
    val translationEnabled: Boolean = false,
    val apiVersions: Map<String, Int> = emptyMap(),
    val limits: ServerLimits = ServerLimits.MastodonDefaults,
    val localFeed: Boolean = true,
    val federatedFeed: Boolean = true,
    val breakReminderMinutes: Int = BreakReminderClock.DEFAULT_MINUTES,
) {
    /** The Mastodon API generation this server implements, where it says. */
    val mastodonApiVersion: Int? get() = apiVersions["mastodon"]

    val hasStreaming: Boolean get() = streamingUrl != null

    /** An empty key is the server saying not to offer Web Push. */
    val hasWebPush: Boolean get() = !vapidKey.isNullOrEmpty()
}

@Serializable
public data class InstanceRule(val id: String, val text: String, val hint: String? = null)

/** A published page such as the privacy policy or the terms of service. */
@Serializable
public data class InstanceDocument(
    val content: String,
    @Serializable(with = InstantSerializer::class) val updatedAt: Instant? = null,
)
