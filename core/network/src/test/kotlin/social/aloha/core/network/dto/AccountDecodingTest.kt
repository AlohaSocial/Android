// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import social.aloha.core.model.Account
import social.aloha.core.model.AccountRole
import social.aloha.core.network.AlohaJson
import social.aloha.core.network.endpoints.AccountEndpoints

class AccountDecodingTest {
    private fun account(json: String): Account = AccountEndpoints.verifyCredentials().decoder.decode(
        AlohaJson,
        """{"id": "2", "username": "alice", $json}""",
    ).value

    @Test
    fun `pronouns, a support link, the server's verification, a group and roles are read`() {
        val social = account(
            """"pronouns": "she/her", "support_link": "https://ko-fi.example/alice", "group": true,
                "verification": {"by": "cloud.example", "issuer": "", "created_at": "2026-11-01T10:00:00.000Z"},
                "roles": [{"id": 3, "name": "Admin", "color": "#ff0000"}, {"id": 4, "name": ""}]""",
        )
        assertEquals("she/her", social.pronouns)
        assertEquals("https://ko-fi.example/alice", social.supportLink)
        assertEquals("cloud.example", social.verification?.by)
        assertTrue(social.group)
        assertEquals(listOf(AccountRole("3", "Admin")), social.roles)
    }

    @Test
    fun `a plain http support link, a null verification and null roles come to nothing`() {
        val other = account(""""support_link": "http://plain.example", "verification": null, "roles": null""")
        assertNull(other.supportLink)
        assertNull(other.verification)
        assertEquals(emptyList<AccountRole>(), other.roles)
        assertFalse(other.group)
    }
}
