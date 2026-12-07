// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import social.aloha.core.model.ServerRule
import social.aloha.core.model.ServerRuleList
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Body
import social.aloha.core.network.Endpoint
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.QueryItem
import social.aloha.core.network.dto.ServerRuleDto
import social.aloha.core.network.dto.toDomain
import social.aloha.core.network.listRequest
import social.aloha.core.network.unitRequest

/**
 * The servers and addresses an administrator shuts out or lets in, under `/api/v1/admin`. Like
 * [ModerationEndpoints] these take the bearer token with the admin scopes.
 */
public object AdminRuleEndpoints {
    /** How hard a domain block is: [Suspend] refuses everything, [Silence] keeps it out of public timelines. */
    public enum class Severity(internal val wire: String) { Suspend("suspend"), Silence("silence") }

    public fun all(list: ServerRuleList): ApiRequest<List<ServerRule>> =
        listRequest(Endpoint(list.path), ServerRuleDto.serializer()) { it.toDomain() }

    /** Adds [value] to [list]; [severity] counts for domain blocks alone. IP blocks shut the address out entirely. */
    public fun add(list: ServerRuleList, value: String, severity: Severity = Severity.Suspend): ApiRequest<Unit> {
        val fields = when (list) {
            ServerRuleList.DomainBlocks -> listOf(QueryItem("domain", value), QueryItem("severity", severity.wire))
            ServerRuleList.IpBlocks -> listOf(QueryItem("ip", value), QueryItem("severity", "no_access"))
            ServerRuleList.DomainAllows, ServerRuleList.EmailDomainBlocks -> listOf(QueryItem("domain", value))
        }
        return unitRequest(Endpoint(list.path, HttpMethod.POST, body = Body.Form(fields)))
    }

    public fun remove(list: ServerRuleList, id: String): ApiRequest<Unit> =
        unitRequest(Endpoint("${list.path}/$id", HttpMethod.DELETE))

    private val ServerRuleList.path: String
        get() = when (this) {
            ServerRuleList.DomainBlocks -> "api/v1/admin/domain_blocks"
            ServerRuleList.DomainAllows -> "api/v1/admin/domain_allows"
            ServerRuleList.IpBlocks -> "api/v1/admin/ip_blocks"
            ServerRuleList.EmailDomainBlocks -> "api/v1/admin/email_domain_blocks"
        }
}
