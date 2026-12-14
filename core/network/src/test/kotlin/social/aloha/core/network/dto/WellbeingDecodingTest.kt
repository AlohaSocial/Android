// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import social.aloha.core.network.AlohaJson
import social.aloha.core.network.endpoints.InstanceEndpoints

/** Aloha Social's `configuration.wellbeing`, which carries the break reminder's limit. */
class WellbeingDecodingTest {
    private fun v2(body: String): Int =
        InstanceEndpoints.v2().decoder.decode(AlohaJson, body).value.breakReminderMinutes

    private fun v1(body: String): Int =
        InstanceEndpoints.v1().decoder.decode(AlohaJson, body).value.breakReminderMinutes

    private fun wellbeing(minutes: String) = """"configuration":{"wellbeing":{"break_reminder_minutes":$minutes}}"""

    @Test
    fun `the limit is read from v1 and v2 alike, and 0 is kept as off`() {
        assertEquals(45, v2("""{"domain":"cloud.test",${wellbeing("45")}}"""))
        assertEquals(45, v1("""{"uri":"cloud.test",${wellbeing("45")}}"""))
        assertEquals(0, v2("""{"domain":"cloud.test",${wellbeing("0")}}"""))
    }

    @Test
    fun `a server that names no limit, as Mastodon, gets 30 minutes`() {
        assertEquals(30, v2("""{"domain":"m.test","configuration":{"statuses":{"max_characters":500}}}"""))
        assertEquals(30, v2("""{"domain":"m.test"}"""))
        assertEquals(30, v1("""{"uri":"m.test"}"""))
    }

    @Test
    fun `an odd value or an odd block is no limit, and the default holds`() {
        assertEquals(30, v2("""{"domain":"cloud.test",${wellbeing("\"soon\"")}}"""))
        assertEquals(30, v2("""{"domain":"cloud.test","configuration":{"wellbeing":[]}}"""))
    }
}
