// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.network.dto

import java.time.Instant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import social.aloha.core.model.AdminAccount
import social.aloha.core.model.AdminCohort
import social.aloha.core.model.AdminDimension
import social.aloha.core.model.AdminDimensionEntry
import social.aloha.core.model.AdminLink
import social.aloha.core.model.AdminMeasure
import social.aloha.core.model.AdminReport
import social.aloha.core.model.AdminTag
import social.aloha.core.model.InstanceActivityWeek
import social.aloha.core.model.ModeratorRole
import social.aloha.core.model.PublicDomainBlock
import social.aloha.core.model.ServerRule
import social.aloha.core.network.decoding.FlexibleIdSerializer
import social.aloha.core.network.decoding.LenientBoolSerializer
import social.aloha.core.network.decoding.LenientInstantSerializer
import social.aloha.core.network.decoding.LenientIntSerializer
import social.aloha.core.network.decoding.LenientTextSerializer
import social.aloha.core.network.decoding.LenientUrlSerializer
import social.aloha.core.network.decoding.LossyListSerializer
import social.aloha.core.network.decoding.OrNullSerializer

@Serializable
internal data class AdminAccountDto(
    @Serializable(with = FlexibleIdSerializer::class) val id: String,
    @Serializable(with = LenientTextSerializer::class) val username: String? = null,
    @Serializable(with = LenientTextSerializer::class) val domain: String? = null,
    @SerialName("created_at") @Serializable(with = LenientInstantSerializer::class) val createdAt: Instant? = null,
    @Serializable(with = LenientBoolSerializer::class) val confirmed: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val approved: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val disabled: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val silenced: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val suspended: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val sensitized: Boolean = false,
    @Serializable(with = AccountOrNull::class) val account: AccountDto? = null,
)

internal fun AdminAccountDto.toDomain(): AdminAccount = AdminAccount(
    id = id,
    username = username.orEmpty(),
    domain = domain?.takeIf { it.isNotEmpty() },
    createdAt = createdAt,
    confirmed = confirmed,
    approved = approved,
    disabled = disabled,
    silenced = silenced,
    suspended = suspended,
    sensitized = sensitized,
    account = account?.toDomain(),
)

@Serializable
internal data class AdminReportDto(
    @Serializable(with = FlexibleIdSerializer::class) val id: String,
    @SerialName("action_taken") @Serializable(with = LenientBoolSerializer::class) val actionTaken: Boolean = false,
    @SerialName("action_taken_at") @Serializable(with = LenientInstantSerializer::class)
    val actionTakenAt: Instant? = null,
    @Serializable(with = LenientTextSerializer::class) val category: String? = null,
    @Serializable(with = LenientTextSerializer::class) val comment: String? = null,
    @Serializable(with = LenientBoolSerializer::class) val forwarded: Boolean = false,
    @SerialName("created_at") @Serializable(with = LenientInstantSerializer::class) val createdAt: Instant? = null,
    @SerialName("updated_at") @Serializable(with = LenientInstantSerializer::class) val updatedAt: Instant? = null,
    @Serializable(with = AccountOrNull::class) val account: AccountDto? = null,
    @SerialName("target_account") @Serializable(with = AccountOrNull::class) val targetAccount: AccountDto? = null,
    @SerialName("assigned_account") @Serializable(with = AccountOrNull::class) val assignedAccount: AccountDto? = null,
    @SerialName("action_taken_by_account") @Serializable(with = AccountOrNull::class)
    val actionTakenByAccount: AccountDto? = null,
    @Serializable(with = LossyListSerializer::class) val statuses: List<StatusDto> = emptyList(),
)

internal fun AdminReportDto.toDomain(): AdminReport = AdminReport(
    id = id,
    actionTaken = actionTaken,
    actionTakenAt = actionTakenAt,
    category = category.orEmpty(),
    comment = comment.orEmpty(),
    forwarded = forwarded,
    createdAt = createdAt,
    updatedAt = updatedAt,
    account = account?.toDomain(),
    targetAccount = targetAccount?.toDomain(),
    assignedAccount = assignedAccount?.toDomain(),
    actionTakenByAccount = actionTakenByAccount?.toDomain(),
    statuses = statuses.map { it.toDomain() },
)

/** Every value of `/api/v1/instance/activity` arrives as a string. */
@Serializable
internal data class InstanceActivityWeekDto(
    @Serializable(with = LenientTextSerializer::class) val week: String? = null,
    @Serializable(with = LenientIntSerializer::class) val statuses: Int = 0,
    @Serializable(with = LenientIntSerializer::class) val logins: Int = 0,
    @Serializable(with = LenientIntSerializer::class) val registrations: Int = 0,
)

internal fun InstanceActivityWeekDto.toDomain(): InstanceActivityWeek = InstanceActivityWeek(
    week = week?.toDoubleOrNull()?.toLong() ?: 0,
    statuses = statuses,
    logins = logins,
    registrations = registrations,
)

@Serializable
internal data class PublicDomainBlockDto(
    @Serializable(with = LenientTextSerializer::class) val domain: String? = null,
    @Serializable(with = LenientTextSerializer::class) val digest: String? = null,
    @Serializable(with = LenientTextSerializer::class) val severity: String? = null,
    @Serializable(with = LenientTextSerializer::class) val comment: String? = null,
)

internal fun PublicDomainBlockDto.toDomain(): PublicDomainBlock = PublicDomainBlock(
    domain = domain.orEmpty(),
    digest = digest.orEmpty(),
    severity = severity ?: "suspend",
    comment = comment.orEmpty(),
)

/** Only the `role` of `verify_credentials`; everything else of the account is read elsewhere. */
@Serializable
internal data class RoleHolderDto(@Serializable(with = RoleOrNull::class) val role: RoleDto? = null)

@Serializable
internal data class RoleDto(@Serializable(with = LenientTextSerializer::class) val permissions: String? = null)

internal object RoleOrNull : KSerializer<RoleDto?> by OrNullSerializer(RoleDto.serializer())

internal fun RoleHolderDto.toDomain(): ModeratorRole = ModeratorRole(role?.permissions?.trim()?.toLongOrNull() ?: 0)

@Serializable
internal data class AdminTagDto(
    @Serializable(with = FlexibleIdSerializer::class) val id: String? = null,
    val name: String? = null,
    @Serializable(with = LossyListSerializer::class) val history: List<TagHistoryDto> = emptyList(),
    @SerialName("requires_review") @Serializable(with = LenientBoolSerializer::class)
    val requiresReview: Boolean = false,
    @Serializable(with = LenientBoolSerializer::class) val trendable: Boolean = true,
)

@Serializable
internal data class AdminLinkDto(
    @Serializable(with = FlexibleIdSerializer::class) val id: String? = null,
    @Serializable(with = LenientUrlSerializer::class) val url: String? = null,
    val title: String? = null,
    @SerialName("provider_name") val providerName: String? = null,
    @SerialName("requires_review") @Serializable(with = LenientBoolSerializer::class)
    val requiresReview: Boolean = false,
)

internal fun AdminLinkDto.toDomain(): AdminLink = AdminLink(
    id = id ?: url.orEmpty(),
    url = url.orEmpty(),
    title = title.orEmpty(),
    providerName = providerName.orEmpty(),
    requiresReview = requiresReview,
)

internal fun AdminTagDto.toDomain(): AdminTag {
    val tagName = name.orEmpty()
    val today = history.firstOrNull()
    return AdminTag(
        id = id ?: tagName,
        name = tagName,
        uses = today?.uses?.toIntOrNull() ?: 0,
        accounts = today?.accounts?.toIntOrNull() ?: 0,
        requiresReview = requiresReview,
        trendable = trendable,
    )
}

/** A domain block or allow, an IP block or an email-domain block: each names its value differently. */
@Serializable
internal data class ServerRuleDto(
    @Serializable(with = FlexibleIdSerializer::class) val id: String,
    @Serializable(with = LenientTextSerializer::class) val domain: String? = null,
    @Serializable(with = LenientTextSerializer::class) val ip: String? = null,
    @Serializable(with = LenientTextSerializer::class) val severity: String? = null,
    @Serializable(with = LenientTextSerializer::class) val comment: String? = null,
)

internal fun ServerRuleDto.toDomain(): ServerRule = ServerRule(
    id,
    (domain ?: ip).orEmpty(),
    comment?.takeIf { it.isNotBlank() } ?: severity?.takeUnless { it == NO_ACCESS }.orEmpty(),
)

private const val NO_ACCESS = "no_access"

/** A moderator's decision on a hashtag, as `/api/v1/admin/tags` lists them. */
@Serializable
internal data class TagDecisionDto(
    @Serializable(with = LenientTextSerializer::class) val ref: String? = null,
    @Serializable(with = LenientBoolSerializer::class) val approved: Boolean = true,
)

/** Every number of a measure arrives as a string. */
@Serializable
internal data class MeasureDto(
    @Serializable(with = LenientTextSerializer::class) val key: String? = null,
    @Serializable(with = LenientTextSerializer::class) val total: String? = null,
    @SerialName("previous_total") @Serializable(with = LenientTextSerializer::class)
    val previousTotal: String? = null,
    @Serializable(with = LossyListSerializer::class) val data: List<PointDto> = emptyList(),
)

@Serializable
internal data class PointDto(
    @Serializable(with = LenientInstantSerializer::class) val date: Instant? = null,
    @Serializable(with = LenientTextSerializer::class) val value: String? = null,
    @Serializable(with = LenientTextSerializer::class) val rate: String? = null,
)

internal fun MeasureDto.toDomain(): AdminMeasure = AdminMeasure(
    key = key.orEmpty(),
    total = total.count(),
    previousTotal = previousTotal.count(),
    daily = data.map { it.value.count() },
)

@Serializable
internal data class DimensionDto(
    @Serializable(with = LenientTextSerializer::class) val key: String? = null,
    @Serializable(with = LossyListSerializer::class) val data: List<DimensionEntryDto> = emptyList(),
)

@Serializable
internal data class DimensionEntryDto(
    @Serializable(with = LenientTextSerializer::class) val key: String? = null,
    @SerialName("human_key") @Serializable(with = LenientTextSerializer::class) val humanKey: String? = null,
    @Serializable(with = LenientTextSerializer::class) val value: String? = null,
)

internal fun DimensionDto.toDomain(): AdminDimension = AdminDimension(
    key = key.orEmpty(),
    entries = data.map { AdminDimensionEntry((it.humanKey ?: it.key).orEmpty(), it.value.orEmpty()) },
)

@Serializable
internal data class CohortDto(
    @Serializable(with = LenientInstantSerializer::class) val period: Instant? = null,
    @Serializable(with = LossyListSerializer::class) val data: List<PointDto> = emptyList(),
)

internal fun CohortDto.toDomain(): AdminCohort = AdminCohort(
    period = period ?: Instant.EPOCH,
    rates = data.map { it.rate?.toDoubleOrNull() ?: 0.0 },
)

private fun String?.count(): Long = this?.toDoubleOrNull()?.toLong() ?: 0
