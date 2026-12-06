// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import social.aloha.core.model.NotificationDelivery
import social.aloha.core.network.AlohaJson
import social.aloha.core.network.Body
import social.aloha.core.network.endpoints.ServerSwitchEndpoints

class NotificationDeliveryTest {
    private val request = ServerSwitchEndpoints.notificationDelivery()

    @Test
    fun `the server's shape reads into the delivery, empty quiet hours as none`() {
        val body = """{"mode": "digest", "times": ["07:30", "bad"], "passthrough": {"direct": false},
            "quiet": {"from": "", "to": ""}}"""
        val delivery = request.decoder.decode(AlohaJson, body).value
        assertEquals(true, delivery.digest)
        assertEquals(listOf(LocalTime.of(7, 30)), delivery.times)
        assertEquals(false, delivery.directNow)
        assertEquals(true, delivery.mentionsNow)
        assertNull(delivery.quiet)
    }

    @Test
    fun `a change names every part, so a value equal to the default is sent too`() {
        val delivery = NotificationDelivery(quiet = LocalTime.of(22, 0) to LocalTime.of(6, 45))
        val body = ServerSwitchEndpoints.setNotificationDelivery(delivery).endpoint.body as Body.Json
        assertEquals(
            """{"mode":"instant","times":["08:00","18:00"],"passthrough":{"direct":true,""" +
                """"mentions_from_followed":true},"quiet":{"from":"22:00","to":"06:45"}}""",
            body.text,
        )
        assertEquals(delivery, request.decoder.decode(AlohaJson, body.text).value)
    }
}
