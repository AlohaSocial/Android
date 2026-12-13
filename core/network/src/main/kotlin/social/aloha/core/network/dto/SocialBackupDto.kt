// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import social.aloha.core.model.SocialBackup
import social.aloha.core.network.decoding.LenientInstantSerializer

@Serializable
internal data class SocialBackupDto(
    val enabled: Boolean = false,
    val frequency: String? = null,
    val folder: String = "",
    val keep: Int = 0,
    @SerialName("last_backup_at")
    @Serializable(with = LenientInstantSerializer::class)
    val lastBackupAt: Instant? = null,
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("next_backup_at")
    @Serializable(with = LenientInstantSerializer::class)
    val nextBackupAt: Instant? = null,
    val running: Boolean = false,
)

internal fun SocialBackupDto.toDomain(): SocialBackup = SocialBackup(
    enabled = enabled,
    daily = frequency == "daily",
    folder = folder,
    keep = keep,
    lastBackupAt = lastBackupAt,
    lastError = lastError?.takeIf { it.isNotBlank() },
    nextBackupAt = nextBackupAt,
    running = running,
)
