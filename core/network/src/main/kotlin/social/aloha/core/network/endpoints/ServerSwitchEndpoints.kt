// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import kotlinx.serialization.Serializable
import social.aloha.core.model.DirectMessagesFrom
import social.aloha.core.model.NotificationDelivery
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Body
import social.aloha.core.network.Endpoint
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.QueryItem
import social.aloha.core.network.dto.NotificationDeliveryDto
import social.aloha.core.network.dto.deliveryJson
import social.aloha.core.network.dto.toDomain
import social.aloha.core.network.request

@Serializable
internal data class HideSwitchDto(val hide: Boolean = false)

@Serializable
internal data class DirectMessagesDto(val from: String? = null)

@Serializable
internal data class EnabledSwitchDto(val enabled: Boolean = false)

/** The switches Aloha Social keeps for a reader on the server, each answering with its state. */
public object ServerSwitchEndpoints {
    private const val AI_CONTENT = "api/v1/social/ai_content"
    private const val DIRECT_MESSAGES = "api/v1/social/direct_messages"
    private const val FILES_COMMENTS = "api/v1/social/files_comments"
    private const val DELIVERY = "api/v1/social/notification_delivery"

    /** Whether the server leaves out every post that says it was made with AI. */
    public fun aiContentHidden(): ApiRequest<Boolean> =
        request(Endpoint(AI_CONTENT), HideSwitchDto.serializer()) { it.hide }

    public fun hideAiContent(hide: Boolean): ApiRequest<Boolean> = request(
        Endpoint(AI_CONTENT, HttpMethod.PATCH, body = Body.Form(listOf(QueryItem("hide", if (hide) "1" else "0")))),
        HideSwitchDto.serializer(),
    ) { it.hide }

    /** Who may send the reader direct messages; null for an answer this app does not know. */
    public fun directMessages(): ApiRequest<DirectMessagesFrom?> =
        request(Endpoint(DIRECT_MESSAGES), DirectMessagesDto.serializer()) { DirectMessagesFrom.of(it.from) }

    public fun allowDirectMessages(from: DirectMessagesFrom): ApiRequest<DirectMessagesFrom?> = request(
        Endpoint(DIRECT_MESSAGES, HttpMethod.PATCH, body = Body.Form(listOf(QueryItem("from", from.wire)))),
        DirectMessagesDto.serializer(),
    ) { DirectMessagesFrom.of(it.from) }

    /** Whether replies to the reader's posts made from Files show as comments on those files, and back. */
    public fun filesComments(): ApiRequest<Boolean> =
        request(Endpoint(FILES_COMMENTS), EnabledSwitchDto.serializer()) { it.enabled }

    public fun setFilesComments(enabled: Boolean): ApiRequest<Boolean> = request(
        Endpoint(
            FILES_COMMENTS,
            HttpMethod.PATCH,
            body = Body.Form(listOf(QueryItem("enabled", if (enabled) "1" else "0"))),
        ),
        EnabledSwitchDto.serializer(),
    ) { it.enabled }

    /** When the server raises the reader's Nextcloud notifications. */
    public fun notificationDelivery(): ApiRequest<NotificationDelivery> =
        request(Endpoint(DELIVERY), NotificationDeliveryDto.serializer()) { it.toDomain() }

    public fun setNotificationDelivery(delivery: NotificationDelivery): ApiRequest<NotificationDelivery> = request(
        Endpoint(DELIVERY, HttpMethod.PATCH, body = Body.Json(deliveryJson(delivery).toString())),
        NotificationDeliveryDto.serializer(),
    ) { it.toDomain() }
}
