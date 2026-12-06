// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.server

import javax.inject.Inject
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.model.DirectMessagesFrom
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.endpoints.ServerSwitchEndpoints

/** The settings Aloha Social keeps for an account on the server rather than in the app. */
public class ServerSwitches @Inject constructor(private val clients: ClientFactory) {
    /** Whether the server leaves out every post that says it was made with AI. */
    public suspend fun aiHidden(reader: SignedInAccount): Answer<Boolean> =
        clients.answer(reader, ServerSwitchEndpoints.aiContentHidden())

    /** Turns that on or off; answers with what the server holds now. */
    public suspend fun hideAi(reader: SignedInAccount, hide: Boolean): Answer<Boolean> =
        clients.answer(reader, ServerSwitchEndpoints.hideAiContent(hide))

    /** Who may send the reader direct messages. */
    public suspend fun directMessages(reader: SignedInAccount): Answer<DirectMessagesFrom?> =
        clients.answer(reader, ServerSwitchEndpoints.directMessages())

    /** Lets [from] send the reader direct messages; answers with what the server holds now. */
    public suspend fun allowDirectMessages(
        reader: SignedInAccount,
        from: DirectMessagesFrom,
    ): Answer<DirectMessagesFrom?> = clients.answer(reader, ServerSwitchEndpoints.allowDirectMessages(from))
}
