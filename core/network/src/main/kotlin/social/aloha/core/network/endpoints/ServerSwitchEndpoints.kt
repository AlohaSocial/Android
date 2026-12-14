// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import kotlinx.serialization.Serializable
import social.aloha.core.model.DirectMessagesFrom
import social.aloha.core.model.NotificationDelivery
import social.aloha.core.model.SocialBackup
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Body
import social.aloha.core.network.Endpoint
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.QueryItem
import social.aloha.core.network.decoding.OptionalIntSerializer
import social.aloha.core.network.dto.NotificationDeliveryDto
import social.aloha.core.network.dto.SocialBackupDto
import social.aloha.core.network.dto.deliveryJson
import social.aloha.core.network.dto.toDomain
import social.aloha.core.network.request

@Serializable
internal data class HideSwitchDto(val hide: Boolean = false)

@Serializable
internal data class DirectMessagesDto(val from: String? = null)

@Serializable
internal data class EnabledSwitchDto(val enabled: Boolean = false)

@Serializable
internal data class BreakReminderDto(@Serializable(with = OptionalIntSerializer::class) val minutes: Int? = null)

/** The switches Aloha Social keeps for a reader on the server, each answering with its state. */
public object ServerSwitchEndpoints {
    private const val AI_CONTENT = "api/v1/social/ai_content"
    private const val DIRECT_MESSAGES = "api/v1/social/direct_messages"
    private const val FILES_COMMENTS = "api/v1/social/files_comments"
    private const val DELIVERY = "api/v1/social/notification_delivery"
    private const val BACKUP = "api/v1/social/backup"
    private const val BREAK_REMINDER = "api/v1/social/break_reminder"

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

    /** The backup the server writes of the reader's account into their own Files. */
    public fun backup(): ApiRequest<SocialBackup> =
        request(Endpoint(BACKUP), SocialBackupDto.serializer()) { it.toDomain() }

    /** Changes what is named, [enabled], [daily] or both; answers the whole backup state. */
    public fun setBackup(enabled: Boolean? = null, daily: Boolean? = null): ApiRequest<SocialBackup> = request(
        Endpoint(
            BACKUP,
            HttpMethod.PATCH,
            body = Body.Form(
                listOfNotNull(
                    enabled?.let { QueryItem("enabled", if (it) "1" else "0") },
                    daily?.let { QueryItem("frequency", if (it) "daily" else "weekly") },
                ),
            ),
        ),
        SocialBackupDto.serializer(),
    ) { it.toDomain() }

    /** Queues one backup now, whether or not backups are on; answers the state with it running. */
    public fun runBackup(): ApiRequest<SocialBackup> =
        request(Endpoint("$BACKUP/run", HttpMethod.POST), SocialBackupDto.serializer()) { it.toDomain() }

    /**
     * After how many minutes of continuous use the reader wants a break suggested, 0 for never; null for an
     * answer without a number. Aloha Social only: 404 elsewhere.
     */
    public fun breakReminder(): ApiRequest<Int?> =
        request(Endpoint(BREAK_REMINDER), BreakReminderDto.serializer()) { it.minutes }

    /** Keeps [minutes] as the reader's break reminder, `{"minutes": N}`; answers what the server kept. */
    public fun setBreakReminder(minutes: Int): ApiRequest<Int?> = request(
        Endpoint(BREAK_REMINDER, HttpMethod.PATCH, body = Body.Json("""{"minutes":$minutes}""")),
        BreakReminderDto.serializer(),
    ) { it.minutes }

    /** When the server raises the reader's Nextcloud notifications. */
    public fun notificationDelivery(): ApiRequest<NotificationDelivery> =
        request(Endpoint(DELIVERY), NotificationDeliveryDto.serializer()) { it.toDomain() }

    public fun setNotificationDelivery(delivery: NotificationDelivery): ApiRequest<NotificationDelivery> = request(
        Endpoint(DELIVERY, HttpMethod.PATCH, body = Body.Json(deliveryJson(delivery).toString())),
        NotificationDeliveryDto.serializer(),
    ) { it.toDomain() }
}
