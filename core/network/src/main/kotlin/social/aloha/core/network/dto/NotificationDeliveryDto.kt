// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import java.time.LocalTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import social.aloha.core.model.NotificationDelivery

@Serializable
internal data class NotificationDeliveryDto(
    val mode: String? = null,
    val times: List<String> = emptyList(),
    val passthrough: PassthroughDto? = null,
    val quiet: QuietDto? = null,
)

@Serializable
internal data class PassthroughDto(
    val direct: Boolean = true,
    @SerialName("mentions_from_followed") val mentionsFromFollowed: Boolean = true,
)

@Serializable
internal data class QuietDto(val from: String = "", val to: String = "")

private fun time(text: String): LocalTime? = runCatching { LocalTime.parse(text) }.getOrNull()

internal fun NotificationDeliveryDto.toDomain(): NotificationDelivery {
    val from = quiet?.from?.let(::time)
    val to = quiet?.to?.let(::time)
    return NotificationDelivery(
        digest = mode == "digest",
        times = times.mapNotNull(::time).ifEmpty { NotificationDelivery().times },
        directNow = passthrough?.direct ?: true,
        mentionsNow = passthrough?.mentionsFromFollowed ?: true,
        quiet = if (from != null && to != null) from to to else null,
    )
}

/** Every part of [delivery], named, so the server keeps none of what it held before. */
internal fun deliveryJson(delivery: NotificationDelivery): JsonObject = buildJsonObject {
    put("mode", if (delivery.digest) "digest" else "instant")
    putJsonArray("times") { delivery.times.forEach { add(it.toString()) } }
    putJsonObject("passthrough") {
        put("direct", delivery.directNow)
        put("mentions_from_followed", delivery.mentionsNow)
    }
    putJsonObject("quiet") {
        put("from", delivery.quiet?.first?.toString().orEmpty())
        put("to", delivery.quiet?.second?.toString().orEmpty())
    }
}
