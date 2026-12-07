// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import java.time.LocalTime

/**
 * When Aloha Social raises an account's Nextcloud notifications: at once, or held for a [digest] at each
 * of [times]; a direct message ([directNow]) and a mention by someone followed ([mentionsNow]) still ring
 * at once. Inside the [quiet] window, from its first to its second time, only those ring.
 */
public data class NotificationDelivery(
    val digest: Boolean = false,
    val times: List<LocalTime> = listOf(LocalTime.parse("08:00"), LocalTime.parse("18:00")),
    val directNow: Boolean = true,
    val mentionsNow: Boolean = true,
    val quiet: Pair<LocalTime, LocalTime>? = null,
) {
    public companion object {
        /** The most digest times the server keeps. */
        public const val MOST_TIMES: Int = 4

        /** The quiet hours a switch turns on with. */
        public val QUIET: Pair<LocalTime, LocalTime> = LocalTime.of(22, 0) to LocalTime.of(7, 0)
    }
}
