// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.endpoints

import java.time.Instant
import social.aloha.core.model.AdminCohort
import social.aloha.core.model.AdminDimension
import social.aloha.core.model.AdminMeasure
import social.aloha.core.network.ApiRequest
import social.aloha.core.network.Body
import social.aloha.core.network.Endpoint
import social.aloha.core.network.HttpMethod
import social.aloha.core.network.QueryItem
import social.aloha.core.network.dto.CohortDto
import social.aloha.core.network.dto.DimensionDto
import social.aloha.core.network.dto.MeasureDto
import social.aloha.core.network.dto.toDomain
import social.aloha.core.network.listRequest

/**
 * The server's numbers for its administrator, under `/api/v1/admin`: Mastodon's measures, dimensions and
 * retention. A window spans at most 370 days, which the server snaps to whole days; a key it cannot
 * answer is a 422 naming the ones it can.
 */
public object AdminMetricsEndpoints {
    /** The instance-wide measures the server answers without an instance or a hashtag. */
    public val MEASURES: List<String> =
        listOf("active_users", "new_users", "interactions", "opened_reports", "resolved_reports")

    /** The dimensions the server answers without a hashtag. */
    public val DIMENSIONS: List<String> = listOf("servers", "software_versions")

    /** A value a day for each of [keys] from [from] to [to], with the totals of the span before. */
    public fun measures(from: Instant, to: Instant, keys: List<String> = MEASURES): ApiRequest<List<AdminMeasure>> =
        listRequest(metrics("measures", keys, from, to), MeasureDto.serializer()) { it.toDomain() }

    /** The [limit] largest lines behind each of [keys] from [from] to [to]. */
    public fun dimensions(
        from: Instant,
        to: Instant,
        keys: List<String> = DIMENSIONS,
        limit: Int = DIMENSION_LIMIT,
    ): ApiRequest<List<AdminDimension>> = listRequest(
        metrics("dimensions", keys, from, to, listOf(QueryItem("limit", limit.toString()))),
        DimensionDto.serializer(),
    ) { it.toDomain() }

    /** For each month from [from] to [to], the share of the local accounts that joined then still posting. */
    public fun retention(from: Instant, to: Instant): ApiRequest<List<AdminCohort>> =
        listRequest(metrics("retention", emptyList(), from, to), CohortDto.serializer()) { it.toDomain() }

    private const val DIMENSION_LIMIT = 10
}

private fun metrics(
    path: String,
    keys: List<String>,
    from: Instant,
    to: Instant,
    extra: List<QueryItem> = emptyList(),
) = Endpoint(
    "api/v1/admin/$path",
    HttpMethod.POST,
    body = Body.Form(
        keys.map { QueryItem("keys[]", it) } +
            listOf(QueryItem("start_at", from.toString()), QueryItem("end_at", to.toString())) + extra,
    ),
)
