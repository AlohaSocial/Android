// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import kotlinx.serialization.Serializable
import social.aloha.core.model.DirectMessagesFrom
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Body
import social.aloha.core.network.Endpoint
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.QueryItem
import social.aloha.core.network.request

@Serializable
internal data class HideSwitchDto(val hide: Boolean = false)

@Serializable
internal data class DirectMessagesDto(val from: String? = null)

/** The switches Aloha Social keeps for a reader on the server, each answering with its state. */
public object ServerSwitchEndpoints {
    private const val AI_CONTENT = "api/v1/social/ai_content"
    private const val DIRECT_MESSAGES = "api/v1/social/direct_messages"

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
}
