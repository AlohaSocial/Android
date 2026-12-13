// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.server

import javax.inject.Inject
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.model.DirectMessagesFrom
import social.aloha.core.model.NotificationDelivery
import social.aloha.core.model.SignedInAccount
import social.aloha.core.model.SocialBackup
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

    /** Whether replies to the reader's posts made from Files show as comments on those files. */
    public suspend fun filesComments(reader: SignedInAccount): Answer<Boolean> =
        clients.answer(reader, ServerSwitchEndpoints.filesComments())

    /** Turns that on or off; answers with what the server holds now. */
    public suspend fun setFilesComments(reader: SignedInAccount, enabled: Boolean): Answer<Boolean> =
        clients.answer(reader, ServerSwitchEndpoints.setFilesComments(enabled))

    /** The backup the server writes of the reader's account into their Files; not found where it has none. */
    public suspend fun backup(reader: SignedInAccount): Answer<SocialBackup> =
        clients.answer(reader, ServerSwitchEndpoints.backup())

    /** Turns backups on or off, or daily or weekly; answers with what the server holds now. */
    public suspend fun setBackup(
        reader: SignedInAccount,
        enabled: Boolean? = null,
        daily: Boolean? = null,
    ): Answer<SocialBackup> = clients.answer(reader, ServerSwitchEndpoints.setBackup(enabled, daily))

    /** Starts one backup now; answers with the state, running. */
    public suspend fun runBackup(reader: SignedInAccount): Answer<SocialBackup> =
        clients.answer(reader, ServerSwitchEndpoints.runBackup())

    /** When the server raises the reader's Nextcloud notifications. */
    public suspend fun delivery(reader: SignedInAccount): Answer<NotificationDelivery> =
        clients.answer(reader, ServerSwitchEndpoints.notificationDelivery())

    /** Stores [delivery] whole; answers with what the server holds now. */
    public suspend fun setDelivery(
        reader: SignedInAccount,
        delivery: NotificationDelivery,
    ): Answer<NotificationDelivery> = clients.answer(reader, ServerSwitchEndpoints.setNotificationDelivery(delivery))
}
