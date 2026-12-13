// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import java.time.Instant

/**
 * The backup Aloha Social writes of an account into the person's own Nextcloud Files: whether it is
 * [enabled], how often, the [folder] it goes to and how many it [keep]s; when the last one that worked
 * was written, why the last one failed in the server's own words ([lastError], null after one that
 * worked), when the next is due (null while off), and whether one is [running] now.
 */
public data class SocialBackup(
    val enabled: Boolean = false,
    val daily: Boolean = false,
    val folder: String = "",
    val keep: Int = 0,
    val lastBackupAt: Instant? = null,
    val lastError: String? = null,
    val nextBackupAt: Instant? = null,
    val running: Boolean = false,
)
