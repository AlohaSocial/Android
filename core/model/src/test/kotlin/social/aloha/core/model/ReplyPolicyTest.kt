// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReplyPolicyTest {
    @Test
    fun `nothing said is no policy and everyone wins over the rest`() {
        assertNull(ReplyPolicy.parse(null))
        assertNull(ReplyPolicy.parse(" "))
        assertEquals(ReplyPolicy.Everyone, ReplyPolicy.parse("followers,everyone"))
    }

    @Test
    fun `audiences and lists come back as they went out, unknown parts dropped`() {
        val policy = ReplyPolicy.parse("mentioned, list:4,followers,friends")
        assertEquals(ReplyPolicy.Only(setOf(ReplyAudience.Followers, ReplyAudience.Mentioned), listOf("4")), policy)
        assertEquals("followers,mentioned,list:4", policy?.wire)
    }

    @Test
    fun `nobody is an empty choice both ways`() {
        assertEquals("nobody", ReplyPolicy.Only().wire)
        assertEquals(ReplyPolicy.Only(), ReplyPolicy.parse("nobody"))
    }
}
