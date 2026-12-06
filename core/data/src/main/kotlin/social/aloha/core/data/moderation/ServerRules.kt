// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.moderation

import javax.inject.Inject
import social.aloha.core.data.Answer
import social.aloha.core.data.ClientFactory
import social.aloha.core.data.answer
import social.aloha.core.model.ServerRule
import social.aloha.core.model.ServerRuleList
import social.aloha.core.model.SignedInAccount
import social.aloha.core.network.endpoints.AdminRuleEndpoints
import social.aloha.core.network.endpoints.AdminRuleEndpoints.Severity

/** The servers and addresses an administrator shuts out or lets in. */
public class ServerRules @Inject constructor(private val clients: ClientFactory) {
    public suspend fun all(account: SignedInAccount, list: ServerRuleList): Answer<List<ServerRule>> =
        clients.answer(account, AdminRuleEndpoints.all(list))

    public suspend fun add(
        account: SignedInAccount,
        list: ServerRuleList,
        value: String,
        severity: Severity = Severity.Suspend,
    ): Answer<Unit> = clients.answer(account, AdminRuleEndpoints.add(list, value, severity))

    public suspend fun remove(account: SignedInAccount, list: ServerRuleList, id: String): Answer<Unit> =
        clients.answer(account, AdminRuleEndpoints.remove(list, id))
}
