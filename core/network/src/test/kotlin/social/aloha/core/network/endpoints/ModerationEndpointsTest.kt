// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import social.aloha.core.model.AdminAccountAction
import social.aloha.core.model.ReportCategory
import social.aloha.core.model.ServerRuleList
import social.aloha.core.network.Authentication
import social.aloha.core.network.Body
import social.aloha.core.network.Endpoint
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.endpoints.AdminRuleEndpoints.Severity

private fun Endpoint.formValue(name: String): String? = (body as? Body.Form)?.fields?.firstOrNull {
    it.name == name
}?.value

private fun Endpoint.queryValue(name: String): String? = query.firstOrNull { it.name == name }?.value

class ModerationEndpointsTest {
    @Test
    fun `each server list names its value as the server reads it`() {
        val block = AdminRuleEndpoints.add(ServerRuleList.DomainBlocks, "spam.example", Severity.Silence).endpoint
        assertEquals("api/v1/admin/domain_blocks", block.path)
        assertEquals("silence", block.formValue("severity"))
        val ip = AdminRuleEndpoints.add(ServerRuleList.IpBlocks, "192.0.2.0/24").endpoint
        assertEquals("192.0.2.0/24", ip.formValue("ip"))
        assertEquals("no_access", ip.formValue("severity"))
        val removed = AdminRuleEndpoints.remove(ServerRuleList.EmailDomainBlocks, "4").endpoint
        assertEquals(HttpMethod.DELETE, removed.method)
        assertEquals("api/v1/admin/email_domain_blocks/4", removed.path)
    }

    @Test
    fun `the reports queue defaults to unresolved and goes out on the bearer token`() {
        val endpoint = ModerationEndpoints.reports().endpoint
        assertEquals("api/v1/admin/reports", endpoint.path)
        assertEquals("false", endpoint.queryValue("resolved"))
        assertEquals(Authentication.Bearer, endpoint.authentication)
    }

    @Test
    fun `an account action carries the report it was taken from`() {
        val endpoint = AdminAccountEndpoints.act(
            "12",
            AdminAccountAction.Suspend,
            note = "spam",
            reportId = "7",
        ).endpoint
        assertEquals(HttpMethod.POST, endpoint.method)
        assertEquals("api/v1/admin/accounts/12/action", endpoint.path)
        assertEquals("suspend", endpoint.formValue("type"))
        assertEquals("spam", endpoint.formValue("text"))
        assertEquals("7", endpoint.formValue("report_id"))
    }

    @Test
    fun `an action with no note and no report sends neither`() {
        val endpoint = AdminAccountEndpoints.act("12", AdminAccountAction.Silence).endpoint
        assertEquals("silence", endpoint.formValue("type"))
        assertNull(endpoint.formValue("text"))
        assertNull(endpoint.formValue("report_id"))
    }

    @Test
    fun `any is the absence of a filter, not a filter of its own`() {
        val unfiltered = AdminAccountEndpoints.accounts().endpoint
        assertNull(unfiltered.queryValue("origin"))
        assertNull(unfiltered.queryValue("status"))
        val filtered = AdminAccountEndpoints.accounts(
            AdminAccountEndpoints.Origin.Remote,
            AdminAccountEndpoints.Standing.Suspended,
        )
        assertEquals("remote", filtered.endpoint.queryValue("origin"))
        assertEquals("suspended", filtered.endpoint.queryValue("status"))
    }

    @Test
    fun `a trend decision names its kind in the path`() {
        assertEquals(
            "api/v1/admin/trends/tags/nextcloud/reject",
            ModerationEndpoints.rejectTrend(ModerationEndpoints.TrendKind.Tags, "nextcloud").endpoint.path,
        )
        assertEquals(
            "api/v1/admin/trends/statuses/9/approve",
            ModerationEndpoints.approveTrend(ModerationEndpoints.TrendKind.Statuses, "9").endpoint.path,
        )
    }

    @Test
    fun `report and account actions post to their own paths`() {
        assertEquals("api/v1/admin/reports/7/assign_to_self", ModerationEndpoints.assignReportToSelf("7").endpoint.path)
        assertEquals(HttpMethod.POST, ModerationEndpoints.resolveReport("7").endpoint.method)
        assertEquals("api/v1/admin/accounts/3/unsensitive", AdminAccountEndpoints.unsensitive("3").endpoint.path)
    }

    @Test
    fun `a report is filed anew by PUT, and an account's posts are deleted by DELETE`() {
        val filed = ModerationEndpoints.recategoriseReport("7", ReportCategory.Violation).endpoint
        assertEquals(HttpMethod.PUT, filed.method)
        assertEquals("api/v1/admin/reports/7", filed.path)
        assertEquals("violation", filed.formValue("category"))
        val deleted = AdminAccountEndpoints.deleteContent("12").endpoint
        assertEquals(HttpMethod.DELETE, deleted.method)
        assertEquals("api/v1/admin/accounts/12", deleted.path)
    }

    @Test
    fun `the server's numbers are asked for by key over a window`() {
        val from = Instant.parse("2026-11-07T10:00:00Z")
        val to = Instant.parse("2026-12-07T10:00:00Z")
        val measures = AdminMetricsEndpoints.measures(from, to).endpoint
        assertEquals(HttpMethod.POST, measures.method)
        assertEquals("api/v1/admin/measures", measures.path)
        val fields = (measures.body as Body.Form).fields
        assertEquals(AdminMetricsEndpoints.MEASURES, fields.filter { it.name == "keys[]" }.map { it.value })
        assertEquals("2026-11-07T10:00:00Z", measures.formValue("start_at"))
        assertEquals("2026-12-07T10:00:00Z", measures.formValue("end_at"))
        assertEquals("10", AdminMetricsEndpoints.dimensions(from, to).endpoint.formValue("limit"))
        val retention = AdminMetricsEndpoints.retention(from, to).endpoint
        assertEquals("api/v1/admin/retention", retention.path)
        assertNull(retention.formValue("keys[]"))
    }

    @Test
    fun `the about-this-server routes need no viewer`() {
        assertEquals(Authentication.None, InstanceEndpoints.activity().endpoint.authentication)
        assertEquals(Authentication.None, InstanceEndpoints.domainBlocks().endpoint.authentication)
    }

    @Test
    fun `annual report routes are built per year`() {
        assertEquals("api/v1/annual_reports", AnnualReportEndpoints.all().endpoint.path)
        assertEquals("api/v1/annual_reports/2025", AnnualReportEndpoints.year(2025).endpoint.path)
        assertEquals("api/v1/annual_reports/2025/state", AnnualReportEndpoints.state(2025).endpoint.path)
        assertEquals(HttpMethod.POST, AnnualReportEndpoints.generate(2025).endpoint.method)
        assertEquals("api/v1/annual_reports/2025/read", AnnualReportEndpoints.markRead(2025).endpoint.path)
    }
}
