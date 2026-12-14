// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import social.aloha.core.network.AlohaJson
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Body
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.endpoints.InstanceEndpoints
import social.aloha.core.network.endpoints.ServerSwitchEndpoints

private fun <T> ApiRequest<T>.value(body: String): T = decoder.decode(AlohaJson, body).value

/** Aloha Social's per-person break reminder: the preference, its route, and what a change sends. */
class BreakReminderPreferenceTest {
    @Test
    fun `the preference is read where the server keeps it, and 0 is kept as off`() {
        val preferences = InstanceEndpoints.preferences()
        assertEquals(45, preferences.value("""{"wellbeing:break_reminder_minutes":45}""").breakReminderMinutes)
        assertEquals(0, preferences.value("""{"wellbeing:break_reminder_minutes":0}""").breakReminderMinutes)
    }

    @Test
    fun `a server without the preference, as Mastodon, or an odd value says nothing`() {
        val preferences = InstanceEndpoints.preferences()
        assertNull(preferences.value("""{"posting:default:visibility":"public"}""").breakReminderMinutes)
        assertNull(preferences.value("""{"wellbeing:break_reminder_minutes":"soon"}""").breakReminderMinutes)
    }

    @Test
    fun `the route is read and a change is sent as JSON minutes`() {
        val read = ServerSwitchEndpoints.breakReminder()
        assertEquals("api/v1/social/break_reminder", read.endpoint.path)
        assertEquals(HttpMethod.GET, read.endpoint.method)
        assertEquals(30, read.value("""{"minutes":30}"""))
        assertNull(read.value("{}"))
        val change = ServerSwitchEndpoints.setBreakReminder(45)
        assertEquals("api/v1/social/break_reminder", change.endpoint.path)
        assertEquals(HttpMethod.PATCH, change.endpoint.method)
        assertEquals("""{"minutes":45}""", (change.endpoint.body as Body.Json).text)
        assertEquals(45, change.value("""{"minutes":45}"""))
    }
}
