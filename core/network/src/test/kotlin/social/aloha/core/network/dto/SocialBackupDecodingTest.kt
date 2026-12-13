// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import social.aloha.core.network.AlohaJson
import social.aloha.core.network.Body
import social.aloha.core.network.endpoints.ServerSwitchEndpoints

class SocialBackupDecodingTest {
    @Test
    fun `the backup reads the server's state, and a change sends only what it names`() {
        val backup = ServerSwitchEndpoints.backup().decoder.decode(
            AlohaJson,
            """{"enabled": true, "frequency": "daily", "folder": "Aloha Social Backup", "keep": 4,
            "last_backup_at": "2026-12-13T08:00:00Z", "last_error": null, "next_backup_at": null, "running": true}""",
        ).value
        assertTrue(backup.enabled && backup.daily && backup.running)
        assertEquals(Instant.parse("2026-12-13T08:00:00Z"), backup.lastBackupAt)
        assertNull(backup.lastError)
        val change = ServerSwitchEndpoints.setBackup(daily = false).endpoint.body as Body.Form
        assertEquals(listOf("frequency" to "weekly"), change.fields.map { it.name to it.value })
    }
}
